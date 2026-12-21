package dev.devassess.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;

import dev.devassess.identity.infra.persistence.AuditStore;
import dev.devassess.platform.events.AuditRecordedV1;
import dev.devassess.platform.events.EventEnvelope;
import dev.devassess.platform.events.Topics;
import dev.devassess.platform.test.KafkaTestContainer;
import dev.devassess.platform.test.PostgresIntegrationTest;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest(properties = {"GATEWAY_CLIENT_SECRET=a", "ASSESSMENT_CLIENT_SECRET=b", "SUBMISSION_CLIENT_SECRET=c",
        "CHALLENGE_CLI_SECRET=d", "AI_ASSISTANT_CLIENT_SECRET=e", "devassess.issuer=http://localhost:9000", "devassess.public-url=http://app.test"})
class AuditIT extends PostgresIntegrationTest implements KafkaTestContainer {

    @Autowired
    private AuditStore audit;
    @Autowired
    private JdbcClient jdbc;
    @Autowired
    private KafkaTemplate<String, String> kafka;
    @Autowired
    private JsonMapper json;

    @DynamicPropertySource
    static void key(DynamicPropertyRegistry registry) throws Exception {
        var keys = java.security.KeyPairGenerator.getInstance("RSA");
        keys.initialize(2048);
        var file = java.nio.file.Files.createTempFile("test-key", ".pem");
        java.nio.file.Files.writeString(file, "-----BEGIN PRIVATE KEY-----\n" + java.util.Base64.getMimeEncoder()
                .encodeToString(keys.generateKeyPair().getPrivate().getEncoded()) + "\n-----END PRIVATE KEY-----\n");
        file.toFile().deleteOnExit();
        registry.add("devassess.signing-key", () -> "file:" + file);
    }

    @Test
    void entriesAreStoredOnceAndCannotBeChanged() {
        UUID admin = jdbc.sql("INSERT INTO users (display_name) VALUES ('Asha') RETURNING id").query(UUID.class)
                .single();
        UUID first = UUID.randomUUID();
        send(first, admin, "SUBMISSION_VIEWED", null);
        send(first, admin, "SUBMISSION_VIEWED", null);
        UUID second = UUID.randomUUID();
        send(second, admin, "BULK_REGRADE_REQUESTED", "a wrong test");

        await().atMost(Duration.ofSeconds(40)).until(() -> {
            List<UUID> ids = audit.page(null, 50).stream().map(AuditStore.Entry::id).toList();
            return ids.contains(first) && ids.contains(second);
        });
        List<AuditStore.Entry> entries = audit.page(null, 50).stream()
                .filter(e -> e.id().equals(first) || e.id().equals(second)).toList();
        assertThat(entries).hasSize(2);
        assertThat(entries.getFirst().reason()).isEqualTo("a wrong test");
        assertThat(entries.getFirst().actorName()).isEqualTo("Asha");
        assertThat(entries.getFirst().details()).containsEntry("count", "3");
        assertThat(entries.getFirst().service()).isEqualTo("test-service");
        assertThat(audit.page(second, 50)).extracting(AuditStore.Entry::id).contains(first).doesNotContain(second);

        for (String change : List.of("UPDATE audit_log SET reason = 'x'", "DELETE FROM audit_log",
                "TRUNCATE audit_log")) {
            assertThatThrownBy(() -> jdbc.sql(change).update()).hasMessageContaining("cannot be changed");
        }
    }

    private void send(UUID id, UUID actor, String action, String reason) {
        kafka.send(Topics.AUDIT_EVENTS, 0, actor.toString(), json.writeValueAsString(new EventEnvelope<>(id,
                "AuditRecorded", 1, Instant.now(), "test-service", "user", actor,
                new AuditRecordedV1(actor, action, "submission/1", reason, Map.of("count", "3"))))).join();
    }
}
