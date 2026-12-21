package dev.devassess.assistant.infra.messaging;

import dev.devassess.platform.events.Topics;
import dev.devassess.platform.events.UserDeletionRequestedV1;
import dev.devassess.platform.kafka.EventReader;
import dev.devassess.platform.outbox.ProcessedEvents;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Deletes a user's tutor chats and token usage when their account is deleted (FR-3, design 06 §11). */
@Component
class UserEventsListener {

    private static final Logger log = LoggerFactory.getLogger(UserEventsListener.class);

    private final EventReader reader;
    private final ProcessedEvents processed;
    private final JdbcClient jdbc;

    UserEventsListener(EventReader reader, ProcessedEvents processed, JdbcClient jdbc) {
        this.reader = reader;
        this.processed = processed;
        this.jdbc = jdbc;
    }

    @KafkaListener(topics = Topics.USER_EVENTS)
    @Transactional
    void on(String message) {
        var event = reader.read(message);
        if (!processed.firstTime(event.eventId())) {
            return;
        }
        if ("UserDeletionRequested".equals(event.type())) {
            UUID userId = reader.data(event, UserDeletionRequestedV1.class).userId();
            int messages = jdbc.sql("DELETE FROM ai_messages WHERE user_id = :user").param("user", userId).update();
            int conversations = jdbc.sql("DELETE FROM ai_conversations WHERE user_id = :user")
                    .param("user", userId).update();
            int usage = jdbc.sql("DELETE FROM ai_usage WHERE user_id = :user").param("user", userId).update();
            log.info("Deleted tutor data for user {}: {} messages, {} conversations, {} usage rows",
                    userId, messages, conversations, usage);
        }
    }
}
