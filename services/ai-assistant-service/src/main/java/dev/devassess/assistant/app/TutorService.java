package dev.devassess.assistant.app;

import dev.devassess.assistant.config.TutorLimits;
import dev.devassess.assistant.domain.ChatMessage;
import dev.devassess.assistant.domain.ChatMessage.Role;
import dev.devassess.assistant.domain.CodeLimiter;
import dev.devassess.assistant.domain.Policy;
import dev.devassess.assistant.domain.PromptText;
import dev.devassess.assistant.infra.clients.AssessmentClient;
import dev.devassess.assistant.infra.clients.AssessmentClient.SessionInfo;
import dev.devassess.assistant.infra.clients.ChallengeClient;
import dev.devassess.assistant.infra.clients.WorkspaceClient;
import dev.devassess.assistant.infra.persistence.ChatStore;
import dev.devassess.platform.events.ActivityRecordedV1;
import dev.devassess.platform.events.AuditRecordedV1;
import dev.devassess.platform.events.Topics;
import dev.devassess.platform.outbox.Outbox;
import dev.devassess.platform.web.ApiException;
import io.micrometer.core.instrument.MeterRegistry;
import java.io.IOException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.stream.Stream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.metadata.Usage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

/** Design 02 §16. */
@Service
public class TutorService {

    private static final Logger log = LoggerFactory.getLogger(TutorService.class);
    /** The model forgets everything after each answer. We send the last messages again. */
    private static final int MEMORY_MESSAGES = 10;
    private static final int MEMORY_CHARS = 6000;
    private static final int MAX_TICKET = 4000;
    private static final int MAX_RECORDED = 500;
    static final String STOPPED = "\n\n*(The answer stopped here.)*";

    /** @param left how many more questions are allowed */
    public record Conversation(Policy policy, int left, List<ChatMessage> messages) {
    }

    /** A question that was accepted. Give it to answer(). */
    public record Question(SessionInfo session, Policy policy, String text, Instant at) {
    }

    /** Gets the answer in pieces. An IOException means that nobody is listening any more. */
    public interface Listener {

        void text(String piece) throws IOException;

        void reading(String path) throws IOException;

        /** @param failed the tutor did not answer, or not completely */
        void end(boolean failed, int left) throws IOException;
    }

    private final ChatClient chat;
    private final AssessmentClient assessment;
    private final ChallengeClient challenges;
    private final WorkspaceClient workspace;
    private final ChatStore store;
    private final Outbox outbox;
    private final TransactionTemplate transaction;
    private final TutorLimits limits;
    private final MeterRegistry metrics;

    TutorService(ChatClient.Builder chat, AssessmentClient assessment, ChallengeClient challenges,
            WorkspaceClient workspace, ChatStore store, Outbox outbox, TransactionTemplate transaction,
            TutorLimits limits, MeterRegistry metrics) {
        this.chat = chat.build();
        this.assessment = assessment;
        this.challenges = challenges;
        this.workspace = workspace;
        this.store = store;
        this.outbox = outbox;
        this.transaction = transaction;
        this.limits = limits;
        this.metrics = metrics;
    }

    public Conversation conversation(UUID sessionId, UUID userId) {
        SessionInfo session = own(sessionId, userId);
        return new Conversation(Policy.of(session.aiPolicy(), session.mode()), left(sessionId),
                store.messages(sessionId));
    }

    /** For a review. The audit entry and the answer belong together: without the one, no other. */
    public List<ChatMessage> review(UUID sessionId, UUID reviewer) {
        return transaction.execute(tx -> {
            List<ChatMessage> messages = store.messages(sessionId);
            if (!messages.isEmpty()) {
                outbox.add(Topics.AUDIT_EVENTS, reviewer, "user", reviewer,
                        new AuditRecordedV1(reviewer, "CHAT_VIEWED", "session/" + sessionId, null, Map.of()));
            }
            return messages;
        });
    }

    /** Checks and stores the question. Every reason to refuse it is found here, before the stream begins. */
    public Question ask(UUID sessionId, UUID userId, String text) {
        SessionInfo session = own(sessionId, userId);
        Policy policy = Policy.of(session.aiPolicy(), session.mode());
        if (policy == Policy.OFF) {
            countRequest(policy, "refused");
            throw new ApiException(HttpStatus.FORBIDDEN, "TUTOR_OFF", "No tutor",
                    "This challenge has no tutor.");
        }
        if (!session.status().equals("ACTIVE")) {
            countRequest(policy, "refused");
            throw new ApiException(HttpStatus.CONFLICT, "SESSION_NOT_ACTIVE", "Session not active",
                    "The tutor answers only while you can work on the session.");
        }
        transaction.executeWithoutResult(tx -> {
            if (store.questionsInTheLastMinute(userId) >= limits.questionsPerMinute()) {
                throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "TOO_MANY_QUESTIONS", "Too many questions",
                        "Please wait a minute before the next question.");
            }
            store.create(sessionId, userId);
            if (!store.begin(sessionId, limits.questionsPerSession(), limits.answer().plus(limits.silence()))) {
                throw left(sessionId) == 0
                        ? new ApiException(HttpStatus.TOO_MANY_REQUESTS, "NO_QUESTIONS_LEFT", "No questions left",
                                "You used all " + limits.questionsPerSession() + " questions of this session.")
                        : new ApiException(HttpStatus.CONFLICT, "STILL_ANSWERING", "Still answering",
                                "Please wait until the tutor has finished the last answer.");
            }
            store.add(sessionId, userId, Role.USER, text);
        });
        return new Question(session, policy, text, Instant.now());
    }

    /** Takes seconds to minutes. Always ends with listener.end(), if somebody still listens. */
    public void answer(Question question, Listener listener) {
        UUID sessionId = question.session().id();
        StringBuilder answer = new StringBuilder();
        Set<String> read = ConcurrentHashMap.newKeySet();   // the tools run in another thread
        ChatResponse last = null;
        boolean complete = false;
        boolean listening = true;
        try {
            CodeLimiter limiter = new CodeLimiter(question.policy().codeLines());
            Instant end = Instant.now().plus(limits.answer());
            // Closing the stream also stops the model
            try (Stream<ChatResponse> parts = stream(question, path -> {
                if (read.add(path)) {
                    tell(listener, path);
                }
            })) {
                Iterator<ChatResponse> each = parts.iterator();
                while (!complete && Instant.now().isBefore(end)) {
                    if (each.hasNext()) {
                        last = each.next();
                        send(limiter.add(text(last)), answer, listener);
                    } else {
                        complete = true;
                    }
                }
            } finally {
                send(limiter.end(), answer, listener);
            }
        } catch (IOException e) {
            listening = false;
            log.debug("The page of session {} is gone", sessionId);
        } catch (RuntimeException e) {
            log.warn("No complete answer for session {}: {}", sessionId, e.toString());
        }
        boolean empty = answer.toString().isBlank();
        if (!complete && !empty) {
            answer.append(STOPPED);
        }
        int left = 0;
        try {
            finish(question, read, empty ? null : answer.toString(), last);
            left = left(sessionId);
            countRequest(question.policy(), complete && !empty ? "answered" : "failed");
        } catch (RuntimeException e) {   // the page must get an end, also without the database
            log.error("The answer for session {} could not be stored", sessionId, e);
            complete = false;
            countRequest(question.policy(), "failed");
        }
        if (listening) {
            try {
                if (!complete && !empty) {
                    listener.text(STOPPED);
                }
                listener.end(!complete || empty, left);
            } catch (IOException e) {
                log.debug("The page of session {} is gone", sessionId);
            }
        }
    }

    private static void tell(Listener listener, String path) {
        try {
            listener.reading(path);
        } catch (IOException e) {
            log.debug("Nobody is listening any more");   // the next piece of text ends the answer
        }
    }

    private static void send(String piece, StringBuilder answer, Listener listener) throws IOException {
        if (!piece.isEmpty()) {
            answer.append(piece);
            listener.text(piece);
        }
    }

    private Stream<ChatResponse> stream(Question question, Consumer<String> onRead) {
        SessionInfo session = question.session();
        String system = question.policy().prompt();
        List<Message> messages = new ArrayList<>();
        var request = chat.prompt();
        if (question.policy().seesFiles()) {
            String ticket = challenges.ticket(session.challengeVersionId()).text();
            system += "\n\nThe task of the person:\n"
                    + PromptText.wrap("task", ticket.substring(0, Math.min(ticket.length(), MAX_TICKET)));
            request = request.tools(new WorkspaceTools(workspace, session.id(), onRead));
        }
        messages.add(new SystemMessage(system));
        messages.addAll(memory(store.messages(session.id())));
        messages.add(new UserMessage(question.text()));
        return request.messages(messages).stream().chatResponse().timeout(limits.silence()).toStream(1);
    }

    /** The last questions that have an answer, with it. The newest message is the question of now. */
    static List<Message> memory(List<ChatMessage> messages) {
        List<Message> memory = new ArrayList<>();
        ChatMessage answer = null;
        int chars = 0;
        for (int i = messages.size() - 2; i >= 0 && memory.size() < MEMORY_MESSAGES; i--) {
            ChatMessage message = messages.get(i);
            if (message.role() == Role.ASSISTANT) {
                answer = message;
            } else if (message.role() == Role.USER && answer != null) {
                chars += message.content().length() + answer.content().length();
                if (chars > MEMORY_CHARS) {
                    break;
                }
                memory.addFirst(new AssistantMessage(answer.content()));
                memory.addFirst(new UserMessage(message.content()));
                answer = null;
            }
        }
        return memory;
    }

    private static String text(ChatResponse part) {
        String text = part.getResult() == null ? null : part.getResult().getOutput().getText();
        return text == null ? "" : text;
    }

    /** @param answer null if there was none; then the question does not count */
    private void finish(Question question, Set<String> read, String answer, ChatResponse last) {
        UUID session = question.session().id();
        UUID user = question.session().userId();
        transaction.executeWithoutResult(tx -> {
            store.finish(session, answer == null);
            read.forEach(path -> store.add(session, user, Role.TOOL, path));
            if (answer != null) {
                store.add(session, user, Role.ASSISTANT, answer);
            }
            Usage usage = last == null ? null : last.getMetadata().getUsage();
            if (usage != null && usage.getTotalTokens() > 0) {
                store.addUsage(session, user, last.getMetadata().getModel(), usage.getPromptTokens(),
                        usage.getCompletionTokens());
            }
            if (question.session().recorded()) {
                String text = question.text().substring(0, Math.min(question.text().length(), MAX_RECORDED));
                var event = new ActivityRecordedV1.Event(question.at(), "AI_EXCHANGE", null, text, null, false,
                        Map.of("files", String.valueOf(read.size())));
                outbox.add(Topics.ACTIVITY_EVENTS, session, "session", session,
                        new ActivityRecordedV1(session, "TUTOR", List.of(event)));
            }
        });
    }

    private int left(UUID session) {
        return Math.max(0, limits.questionsPerSession() - store.questions(session));
    }

    private void countRequest(Policy policy, String outcome) {
        metrics.counter("rj.ai.requests", "policy", policy.name(), "outcome", outcome).increment();
    }

    private SessionInfo own(UUID sessionId, UUID userId) {
        SessionInfo session;
        try {
            session = assessment.session(sessionId);
        } catch (RestClientResponseException e) {
            if (e.getStatusCode() == HttpStatus.NOT_FOUND) {
                throw notFound();
            }
            throw unavailable(e);
        } catch (RestClientException e) {
            throw unavailable(e);
        }
        if (!session.userId().equals(userId)) {
            throw notFound();
        }
        return session;
    }

    private static ApiException notFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "SESSION_NOT_FOUND", "Session not found",
                "This session does not exist.");
    }

    private static ApiException unavailable(Exception cause) {
        log.warn("assessment-service did not answer: {}", cause.toString());
        ApiException error = new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "SERVICE_UNAVAILABLE",
                "Service Unavailable", "The tutor is not available right now. Please try again soon.");
        error.initCause(cause);
        return error;
    }
}
