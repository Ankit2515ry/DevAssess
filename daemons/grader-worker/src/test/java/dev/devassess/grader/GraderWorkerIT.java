package dev.devassess.grader;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import dev.devassess.grading.engine.Archives;
import dev.devassess.grading.engine.Containers;
import dev.devassess.grading.model.Manifest;
import dev.devassess.grading.model.ManifestReader;
import dev.devassess.platform.events.EventEnvelope;
import dev.devassess.platform.events.GradingJobRequestedV1;
import dev.devassess.platform.events.GradingJobRequestedV1.File;
import dev.devassess.platform.events.Topics;
import dev.devassess.platform.test.KafkaTestContainer;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import org.apache.kafka.clients.admin.NewTopic;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledIf;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import software.amazon.awssdk.services.s3.S3Client;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Real Kafka, S3 and containers, with the challenge todo-api-validation. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"devassess.grader.runtime=runc", "devassess.grader.memory-mb=2048",
                "devassess.grader.s3.access-key=a", "devassess.grader.s3.secret-key=b",
                "devassess.grader.data-dir=target/grader-it"})
@Import(GraderWorkerIT.Results.class)
@DisabledIf(value = "insideAContainer", disabledReason = "Docker on the host cannot see the files of this container")
class GraderWorkerIT implements KafkaTestContainer {

    private static final String IMAGE = "devassess-stacks/java-spring-maven:1";
    private static final Path CHALLENGE = Path.of("../../dev/challenges/todo-api-validation");
    private static final GenericContainer<?> S3 = new GenericContainer<>("adobe/s3mock:5.2.3")
            .withExposedPorts(9090).waitingFor(Wait.forHttp("/favicon.ico").forPort(9090));

    static class Results {

        /** In production, submission-service creates it. */
        @Bean
        NewTopic gradingJobsTopic() {
            return TopicBuilder.name(Topics.GRADING_JOBS).partitions(3).build();
        }

        final List<String> messages = new CopyOnWriteArrayList<>();

        @KafkaListener(topics = Topics.GRADING_RESULTS, groupId = "test")
        void on(String message) {
            messages.add(message);
        }
    }

    @Autowired
    private Results results;
    @Autowired
    private KafkaTemplate<String, String> kafka;
    @Autowired
    private Containers containers;
    @Autowired
    private S3Client s3;
    @Autowired
    private JsonMapper json;

    static boolean insideAContainer() {
        return Files.exists(Path.of("/.dockerenv"));
    }

    @DynamicPropertySource
    static void storage(DynamicPropertyRegistry registry) {
        S3.start();
        registry.add("devassess.grader.s3.endpoint", () -> "http://localhost:" + S3.getMappedPort(9090));
    }

    @BeforeEach
    void buckets() {
        boolean image = true;
        try {
            containers.digest(IMAGE);
        } catch (RuntimeException e) {
            image = false;
        }
        assumeTrue(image, "Run dev/challenge.sh images first: it builds " + IMAGE);
        if (s3.listBuckets().buckets().isEmpty()) {
            for (String bucket : List.of("content", "hidden", "workspaces", "artifacts")) {
                s3.createBucket(b -> b.bucket("devassess-dev-" + bucket));
            }
        }
    }

    @Test
    void gradesAJobOnceAlthoughItTakesLongerThanTheLock() throws Exception {
        // A lock ends after 30 seconds, so the worker must renew it
        UUID id = UUID.randomUUID();
        send(id, job(id, "sleep 40 && mvn -B -ntp test-compile", null));

        JsonNode completed = result(id, "GradingCompleted");
        assertThat(completed.get("outcome").asString()).isEqualTo("COMPLETED");
        assertThat(status(completed, "TodoRulesTest#rejectsALongTitle")).isEqualTo("FAILED");
        assertThat(status(completed, "TodoRulesTest#acceptsATitleOf100Characters")).isEqualTo("PASSED");
        assertThat(completed.get("canariesPassed").isEmpty()).isTrue();
        assertThat(completed.get("graderHost").asString()).isEqualTo("local");
        assertThat(s3.headObject(b -> b.bucket("devassess-dev-artifacts").key(completed.get("logKey").asString()))
                .contentLength()).isPositive();
        assertThat(count(id, "GradingStarted")).isEqualTo(2);   // build and tests

        // A second job starts only when the first one is confirmed, so its result also proves that
        UUID next = UUID.randomUUID();
        send(next, job(next, "exit 1", null));
        assertThat(result(next, "GradingCompleted").get("outcome").asString()).isEqualTo("BUILD_FAILED");
        assertThat(count(id, "GradingCompleted")).isEqualTo(1);
        try (var left = Files.list(Path.of("target/grader-it/jobs"))) {
            assertThat(left).isEmpty();
        }
    }

    @Test
    void ourProblemsAreReportedAndBrokenMessagesDoNotBlockTheQueue() throws Exception {
        kafka.send(Topics.GRADING_JOBS, "x", "this is not JSON").get();
        UUID damaged = UUID.randomUUID();
        send(damaged, job(damaged, "true", "0".repeat(64)));

        JsonNode failed = result(damaged, "GradingFailed");
        assertThat(failed.get("reason").asString()).contains("Wrong checksum");
        assertThat(failed.get("attempt").asInt()).isEqualTo(1);
    }

    // ---- helpers

    private GradingJobRequestedV1 job(UUID id, String build, String archiveSha256) throws IOException {
        Manifest manifest = ManifestReader.read(Files.readString(CHALLENGE.resolve("challenge.config.json")));
        String stack = "java-spring-maven@1";
        Manifest.Stack s = manifest.stacks().get(stack);
        File starter = upload("content", Map.of("", CHALLENGE.resolve(s.starterDir())));
        File archive = upload("workspaces", Map.of("", CHALLENGE.resolve(s.starterDir())));
        File hidden = upload("hidden", Map.of(stack, CHALLENGE.resolve(s.grading().hiddenTestsDir())));
        return new GradingJobRequestedV1(id, 1, manifest.slug(), stack, containers.digest(IMAGE), starter,
                archiveSha256 == null ? archive : new File(archive.key(), archiveSha256), hidden, 1, s.editable(),
                s.deny(), new GradingJobRequestedV1.Commands("IN_PROCESS", build, s.grading().testCommand(), null,
                        s.grading().reports(), 120), null, null,
                List.of("TodoRulesTest#rejectsALongTitle", "TodoRulesTest#acceptsATitleOf100Characters",
                        "IntegrityCanaryTest#alwaysFails"), manifest.scoring().canaries());
    }

    private File upload(String bucket, Map<String, Path> folders) throws IOException {
        Path archive = Files.createDirectories(Path.of("target/grader-it-files")).resolve(UUID.randomUUID() + ".zst");
        Archives.pack(folders, archive);
        s3.putObject(b -> b.bucket("devassess-dev-" + bucket).key(archive.getFileName().toString()), archive);
        return new File(archive.getFileName().toString(), Archives.sha256(archive));
    }

    private void send(UUID id, GradingJobRequestedV1 job) throws Exception {
        kafka.send(Topics.GRADING_JOBS, id.toString(), json.writeValueAsString(new EventEnvelope<>(UUID.randomUUID(),
                "GradingJobRequested", 1, Instant.now(), "test", "submission", id, job))).get();
    }

    private JsonNode result(UUID id, String type) {
        return await().atMost(Duration.ofSeconds(120)).until(() -> results.messages.stream().map(json::readTree)
                .filter(e -> e.get("type").asString().equals(type)
                        && e.get("aggregateId").asString().equals(id.toString()))
                .map(e -> e.get("data")).findFirst().orElse(null), java.util.Objects::nonNull);
    }

    private long count(UUID id, String type) {
        return results.messages.stream().filter(m -> m.contains(id.toString()) && m.contains("\"" + type + "\""))
                .count();
    }

    private static String status(JsonNode completed, String id) {
        return completed.get("tests").valueStream().filter(t -> t.get("id").asString().equals(id)).findFirst()
                .orElseThrow().get("status").asString();
    }
}
