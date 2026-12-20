package dev.devassess.activity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import dev.devassess.platform.events.ActivityRecordedV1;
import dev.devassess.platform.events.EventEnvelope;
import dev.devassess.platform.events.SessionActivatedV1;
import dev.devassess.platform.events.SessionCreatedV1;
import dev.devassess.platform.events.Topics;
import dev.devassess.platform.events.UserRegisteredV1;
import dev.devassess.platform.events.UuidV7;
import dev.devassess.platform.test.KafkaTestContainer;
import dev.devassess.platform.test.TestIdentityProvider;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import org.bson.Document;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureRestTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Import;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.http.MediaType;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.testcontainers.mongodb.MongoDBContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Real MongoDB and Kafka. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureRestTestClient
@Import(ActivityIT.Audit.class)
class ActivityIT implements KafkaTestContainer {

    @ServiceConnection
    static final MongoDBContainer MONGO = new MongoDBContainer("mongo:8.2.12");

    static {
        MONGO.start();
    }

    @DynamicPropertySource
    static void identityProvider(DynamicPropertyRegistry registry) {
        TestIdentityProvider.register(registry);
    }

    static class Audit {

        final List<String> messages = new CopyOnWriteArrayList<>();

        @KafkaListener(topics = Topics.AUDIT_EVENTS, groupId = "test")
        void on(String message) {
            messages.add(message);
        }
    }

    private final UUID user = UUID.randomUUID();
    private final UUID admin = UUID.randomUUID();
    private final UUID session = UuidV7.create();

    @Autowired
    private RestTestClient client;
    @Autowired
    private KafkaTemplate<String, String> kafka;
    @Autowired
    private MongoTemplate mongo;
    @Autowired
    private JsonMapper json;
    @Autowired
    private Audit audit;

    @Test
    void recordsTheEditorAndTheTerminalAndShowsThemToAnAdministrator() {
        Instant start = Instant.now().minusSeconds(600);
        userEvent();
        created("CONTEST", "cup", true);
        sessionEvent("SessionActivated", new SessionActivatedV1(session, user, start));
        String paste = "x".repeat(600);
        UUID batch = UUID.randomUUID();
        String body = """
                {"id": "%s", "events": [
                  {"at": "%s", "type": "SNAPSHOT", "path": "src/A.java", "text": "class A {}"},
                  {"at": "%s", "type": "EDIT", "path": "src/A.java", "pasted": true,
                   "ops": [{"from": 9, "len": 0, "text": "%s"}]}]}"""
                .formatted(batch, start.plusSeconds(10), start.plusSeconds(20), paste);
        await().atMost(Duration.ofSeconds(20)).until(() -> send(user, body) == 202);
        send(user, body);   // the answer was lost, and the page sends it again
        terminal(start.plusSeconds(15), "mvn test");

        JsonNode timeline = await().atMost(Duration.ofSeconds(20)).until(() -> get("/" + session + "/timeline"),
                t -> t.get("events").size() >= 3);
        assertThat(timeline.get("events")).hasSize(3);
        assertThat(timeline.get("events").valueStream().map(e -> e.get("type").asString()))
                .containsExactly("SNAPSHOT", "TERMINAL", "EDIT");
        assertThat(timeline.at("/events/2/ops/0/text").asString()).isEqualTo(paste);
        assertThat(timeline.at("/events/2/pasted").asBoolean()).isTrue();
        assertThat(timeline.at("/events/1/data/terminal").asString()).isEqualTo("t1");
        assertThat(timeline.get("next").isNull()).isTrue();

        JsonNode signals = get("/" + session + "/integrity");
        assertThat(signals).hasSize(1);
        assertThat(signals.at("/0/type").asString()).isEqualTo("LARGE_PASTE");
        assertThat(signals.at("/0/amount").asInt()).isEqualTo(600);

        JsonNode listed = get("?contest=cup");
        assertThat(listed).hasSize(1);
        assertThat(listed.at("/0/userName").asString()).isEqualTo("Asha");
        assertThat(listed.at("/0/session/id").asString()).isEqualTo(session.toString());
        assertThat(get("?contest=cup&before=" + session)).isEmpty();

        await().atMost(Duration.ofSeconds(20)).until(() -> audit.messages.stream().anyMatch(m ->
                m.contains("RECORDING_VIEWED") && m.contains(admin.toString()) && m.contains(session.toString())));

        // Recordings of contests disappear after 180 days
        Document bucket = mongo.findOne(Query.query(
                Criteria.where("sessionId").is(session)), Document.class,
                "activity_buckets");
        assertThat(bucket.getDate("expireAt")).isBetween(Date.from(Instant.now().plus(Duration.ofDays(179))),
                Date.from(Instant.now().plus(Duration.ofDays(181))));
        assertThat(mongo.getCollection("activity_buckets").listIndexes().into(new ArrayList<>()))
                .anyMatch(i -> i.containsKey("expireAfterSeconds")).anyMatch(i -> i.getBoolean("unique", false));
    }

    @Test
    void aLongRecordingHasPages() {
        created("TIMED", null, true);
        Instant start = Instant.now().minus(Duration.ofHours(2));
        for (int minute = 0; minute < 65; minute++) {
            terminal(start.plusSeconds(60L * minute), "command " + minute);
        }
        await().atMost(Duration.ofSeconds(30)).until(() -> mongo.count(
                Query.query(
                        Criteria.where("sessionId").is(session)),
                "activity_buckets") == 65);
        JsonNode first = get("/" + session + "/timeline");
        assertThat(first.get("events")).hasSize(60);
        JsonNode second = get("/" + session + "/timeline?cursor=" + first.get("next").asString());
        assertThat(second.get("events")).hasSize(5);
        assertThat(second.at("/events/0/text").asString()).isEqualTo("command 60");
        assertThat(second.get("next").isNull()).isTrue();
    }

    @Test
    void refusesWhatItMustNotStore() {
        String hidden = "{\"id\": \"%s\", \"events\": [{\"at\": \"%s\", \"type\": \"%s\"}]}";
        String good = hidden.formatted(UUID.randomUUID(), Instant.now(), "HIDDEN");
        assertThat(send(user, good)).isEqualTo(409);            // nobody knows this session

        created("TIMED", null, true);
        await().atMost(Duration.ofSeconds(20)).until(() -> send(user, good) == 202);
        assertThat(send(UUID.randomUUID(), good)).isEqualTo(409);   // the session of somebody else
        // Only stream-gateway reports commands. A browser cannot invent them
        assertThat(send(user, hidden.formatted(UUID.randomUUID(), Instant.now(), "TERMINAL"))).isEqualTo(400);
        assertThat(send(user, "{\"events\": []}")).isEqualTo(400);
        assertThat(send(user, "no json")).isEqualTo(400);
        assertThat(send(user, "{\"id\": \"" + "x".repeat(950_000) + "\"}")).isEqualTo(413);

        // The clock of the browser is a year ahead
        Instant now = Instant.now();
        assertThat(send(user, hidden.formatted(UUID.randomUUID(), now.plus(Duration.ofDays(365)), "VISIBLE"))).isEqualTo(202);
        JsonNode timeline = await().atMost(Duration.ofSeconds(20)).until(() -> get("/" + session + "/timeline"),
                t -> t.get("events").size() == 2);
        assertThat(Instant.parse(timeline.at("/events/1/at").asString())).isBefore(now.plusSeconds(30));

        sessionEvent("SessionExpired", Map.of("sessionId", session), Instant.now().minusSeconds(120));
        await().atMost(Duration.ofSeconds(20)).until(() -> send(user, good) == 410);
    }

    @Test
    void practiceIsNotRecordedAndReviewsNeedTheRole() {
        created("PRACTICE", null, false);
        UUID other = UUID.randomUUID();
        // The second event proves that the first was read
        publish(Topics.SESSION_EVENTS, session, "SessionCreated", session, new SessionCreatedV1(other, user, "TIMED",
                UUID.randomUUID(), "java", "sha256:1", 1, 1, "k", "s", null, "todo", null, true), Instant.now());
        await().atMost(Duration.ofSeconds(20)).until(() -> status(admin, "ADMIN", "/" + other) == 200);
        assertThat(status(admin, "ADMIN", "/" + session)).isEqualTo(404);
        for (String path : List.of("", "/" + other, "/" + other + "/timeline", "/" + other + "/integrity")) {
            assertThat(status(user, "USER", path)).as(path).isEqualTo(403);
        }
    }

    private int send(UUID who, String body) {
        return client.post().uri("/api/v1/sessions/" + session + "/activity:batch").contentType(MediaType.APPLICATION_JSON)
                .headers(h -> h.setBearerAuth(TestIdentityProvider.token(who, "USER"))).body(body)
                .exchange().returnResult(String.class).getStatus().value();
    }

    private int status(UUID who, String role, String path) {
        return client.get().uri("/api/v1/review/sessions" + path)
                .headers(h -> h.setBearerAuth(TestIdentityProvider.token(who, role)))
                .exchange().returnResult(String.class).getStatus().value();
    }

    private JsonNode get(String path) {
        return client.get().uri("/api/v1/review/sessions" + path)
                .headers(h -> h.setBearerAuth(TestIdentityProvider.token(admin, "ADMIN")))
                .exchange().expectStatus().isOk().expectBody(JsonNode.class).returnResult().getResponseBody();
    }

    private void created(String mode, String contest, boolean recorded) {
        publish(Topics.SESSION_EVENTS, session, "SessionCreated", session, new SessionCreatedV1(session, user, mode,
                UUID.randomUUID(), "java", "sha256:1", 1, 1, "k", "s", null, "todo", contest, recorded),
                Instant.now().minus(Duration.ofHours(3)));
    }

    private void userEvent() {
        publish(Topics.USER_EVENTS, user, "UserRegistered", user, new UserRegisteredV1(user, "Asha", null), Instant.now());
    }

    private void sessionEvent(String type, Object data) {
        sessionEvent(type, data, Instant.now());
    }

    private void sessionEvent(String type, Object data, Instant at) {
        publish(Topics.SESSION_EVENTS, session, type, session, data, at);
    }

    private void terminal(Instant at, String line) {
        publish(Topics.ACTIVITY_EVENTS, session, "ActivityRecorded", session, new ActivityRecordedV1(session, "STREAM",
                List.of(new ActivityRecordedV1.Event(at, "TERMINAL", null, line, null, false,
                        Map.of("terminal", "t1")))), Instant.now());
    }

    private void publish(String topic, UUID key, String type, UUID aggregate, Object data, Instant at) {
        kafka.send(topic, key.toString(), json.writeValueAsString(new EventEnvelope<>(UUID.randomUUID(), type, 1, at,
                "test", "session", aggregate, data))).join();
    }
}
