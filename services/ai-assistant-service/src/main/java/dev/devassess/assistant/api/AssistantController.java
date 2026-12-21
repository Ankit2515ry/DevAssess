package dev.devassess.assistant.api;

import dev.devassess.assistant.app.TutorService;
import dev.devassess.assistant.domain.ChatMessage;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.task.AsyncTaskExecutor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@RestController
class AssistantController {

    record Ask(@NotBlank @Size(max = 2000) String text) {
    }

    /** Writes the answer as Server-Sent Events: text, reading, and at the end done. */
    private record Events(SseEmitter emitter) implements TutorService.Listener {

        @Override
        public void text(String piece) throws IOException {
            send("text", Map.of("text", piece));
        }

        @Override
        public void reading(String path) throws IOException {
            send("reading", Map.of("path", path));
        }

        @Override
        public void end(boolean failed, int left) throws IOException {
            send("done", Map.of("failed", failed, "left", left));
            emitter.complete();
        }

        private void send(String name, Object data) throws IOException {
            try {
                emitter.send(SseEmitter.event().name(name).data(data, MediaType.APPLICATION_JSON));
            } catch (IllegalStateException e) {   // the request is already over
                throw new IOException(e);
            }
        }
    }

    private final TutorService tutor;
    private final AsyncTaskExecutor executor;

    AssistantController(TutorService tutor, @Qualifier("applicationTaskExecutor") AsyncTaskExecutor executor) {
        this.tutor = tutor;
        this.executor = executor;
    }

    @GetMapping("/api/v1/sessions/{sessionId}/assistant/messages")
    TutorService.Conversation conversation(@PathVariable UUID sessionId, @AuthenticationPrincipal Jwt user) {
        return tutor.conversation(sessionId, id(user));
    }

    @PostMapping(path = "/api/v1/sessions/{sessionId}/assistant/messages",
            produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    ResponseEntity<SseEmitter> ask(@PathVariable UUID sessionId, @Valid @RequestBody Ask request,
            @AuthenticationPrincipal Jwt user) {
        TutorService.Question question = tutor.ask(sessionId, id(user), request.text().strip());
        SseEmitter emitter = new SseEmitter(0L);   // TutorLimits ends the answer
        executor.execute(() -> tutor.answer(question, new Events(emitter)));
        return ResponseEntity.ok().header("X-Accel-Buffering", "no").body(emitter);
    }

    /** Empty if nobody asked anything. */
    @GetMapping("/api/v1/review/sessions/{sessionId}/assistant/messages")
    @PreAuthorize("hasRole('ADMIN')")
    List<ChatMessage> review(@PathVariable UUID sessionId, @AuthenticationPrincipal Jwt user) {
        return tutor.review(sessionId, id(user));
    }

    private static UUID id(Jwt user) {
        return UUID.fromString(user.getSubject());
    }
}
