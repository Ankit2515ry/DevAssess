package dev.devassess.assistant.infra.persistence;

import dev.devassess.assistant.domain.ChatMessage;
import dev.devassess.assistant.domain.ChatMessage.Role;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class ChatStore {

    private final JdbcClient jdbc;

    ChatStore(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public void create(UUID session, UUID user) {
        jdbc.sql("INSERT INTO ai_conversations (session_id, user_id) VALUES (:session, :user) ON CONFLICT DO NOTHING")
                .param("session", session).param("user", user).update();
    }

    /**
     * Takes one of the allowed questions. The check and the change are one statement, so two
     * requests at the same moment cannot both pass, like a compare-and-swap.
     *
     * @return false if an answer is still running or no question is left
     */
    public boolean begin(UUID session, int max, Duration atMost) {
        return jdbc.sql("""
                UPDATE ai_conversations
                SET questions = questions + 1, answering_until = now() + make_interval(secs => :seconds)
                WHERE session_id = :session AND questions < :max
                  AND (answering_until IS NULL OR answering_until < now())
                """)
                .param("session", session).param("max", max).param("seconds", (double) atMost.toSeconds())
                .update() == 1;
    }

    /** @param giveBack the question does not count, because there was no answer */
    public void finish(UUID session, boolean giveBack) {
        jdbc.sql("""
                UPDATE ai_conversations SET answering_until = NULL, questions = questions - :back
                WHERE session_id = :session
                """).param("session", session).param("back", giveBack ? 1 : 0).update();
    }

    public int questions(UUID session) {
        return jdbc.sql("SELECT questions FROM ai_conversations WHERE session_id = :session")
                .param("session", session).query(Integer.class).optional().orElse(0);
    }

    public int questionsInTheLastMinute(UUID user) {
        return jdbc.sql("""
                SELECT count(*) FROM ai_messages
                WHERE user_id = :user AND role = 'USER' AND created_at > now() - interval '1 minute'
                """).param("user", user).query(Integer.class).single();
    }

    public void add(UUID session, UUID user, Role role, String content) {
        // PostgreSQL cannot store the character 0 in a text
        jdbc.sql("INSERT INTO ai_messages (session_id, user_id, role, content) VALUES (:session, :user, :role, :content)")
                .param("session", session).param("user", user).param("role", role.name())
                .param("content", content.replace("\0", "")).update();
    }

    public void addUsage(UUID session, UUID user, String model, int input, int output) {
        jdbc.sql("""
                INSERT INTO ai_usage (session_id, user_id, model, input_tokens, output_tokens)
                VALUES (:session, :user, :model, :input, :output)
                """)
                .param("session", session).param("user", user).param("model", model)
                .param("input", input).param("output", output).update();
    }

    /** Oldest first. */
    public List<ChatMessage> messages(UUID session) {
        return jdbc.sql("""
                SELECT id, role, content, created_at FROM ai_messages WHERE session_id = :session ORDER BY id
                """).param("session", session).query(ChatMessage.class).list();
    }
}
