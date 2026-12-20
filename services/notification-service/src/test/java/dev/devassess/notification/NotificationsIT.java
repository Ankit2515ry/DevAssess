package dev.devassess.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import dev.devassess.notification.app.EmailSender;
import dev.devassess.notification.app.NotificationService;
import dev.devassess.platform.events.ContestCancelledV1;
import dev.devassess.platform.events.ContestScheduledV1;
import dev.devassess.platform.events.EventEnvelope;
import dev.devassess.platform.events.RegistrationCreatedV1;
import dev.devassess.platform.events.SendNotificationV1;
import dev.devassess.platform.events.SubmissionGradedV1;
import dev.devassess.platform.events.SubmissionRegradedV1;
import dev.devassess.platform.events.Topics;
import dev.devassess.platform.events.UserRegisteredV1;
import dev.devassess.platform.test.KafkaTestContainer;
import dev.devassess.platform.test.ServiceIntegrationTest;
import dev.devassess.platform.test.TestIdentityProvider;
import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureRestTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.testcontainers.containers.GenericContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Real PostgreSQL, Kafka, Valkey and a mail server that keeps all emails. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "devassess.public-url=http://app.test")
@AutoConfigureRestTestClient
class NotificationsIT extends ServiceIntegrationTest implements KafkaTestContainer {

    @ServiceConnection(name = "redis")
    static final GenericContainer<?> VALKEY = new GenericContainer<>("valkey/valkey:9.2.2").withExposedPorts(6379);
    static final GenericContainer<?> MAILPIT = new GenericContainer<>("axllent/mailpit:v1.35.1")
            .withExposedPorts(1025, 8025);

    static {
        Stream.of(VALKEY, MAILPIT).parallel().forEach(GenericContainer::start);
    }

    private final UUID user = UUID.randomUUID();
    private final String address = user + "@example.test";
    private final HttpClient http = HttpClient.newHttpClient();

    @Autowired
    private RestTestClient client;
    @Autowired
    private KafkaTemplate<String, String> kafka;
    @Autowired
    private NotificationService service;
    @Autowired
    private EmailSender sender;
    @Autowired
    private JavaMailSenderImpl mail;
    @Autowired
    private JdbcClient jdbc;
    @Autowired
    private JsonMapper json;
    @LocalServerPort
    private int port;

    @DynamicPropertySource
    static void mailServer(DynamicPropertyRegistry registry) {
        registry.add("spring.mail.host", MAILPIT::getHost);
        registry.add("spring.mail.port", () -> MAILPIT.getMappedPort(1025));
    }

    @Test
    void finalResultsAppearOnThePageAndByEmail() throws Exception {
        register(address);
        List<String> seen = Collections.synchronizedList(new ArrayList<>());
        HttpResponse<Stream<String>> stream = http.send(HttpRequest.newBuilder(URI.create("http://localhost:" + port
                + "/api/v1/me/notifications/stream")).header("Authorization", bearer(user)).build(),
                HttpResponse.BodyHandlers.ofLines());
        Thread.startVirtualThread(() -> stream.body().forEach(seen::add));
        await().atMost(Duration.ofSeconds(20)).until(() -> states(seen).equals(List.of("0 null")));

        graded("MANUAL", 10);
        EventEnvelope<?> last = graded("FINAL", 80);
        send(Topics.SUBMISSION_EVENTS, last);   // Kafka can deliver an event twice

        await().atMost(Duration.ofSeconds(40)).until(() -> states(seen).size() == 2);
        JsonNode page = get("/api/v1/me/notifications");
        assertThat(page.get("items").size()).isEqualTo(1);
        assertThat(states(seen).get(1)).isEqualTo("1 " + page.at("/items/0/id").asString());
        assertThat(page.at("/items/0/type").asString()).isEqualTo("RESULT_READY");
        assertThat(page.at("/items/0/data/score").asString()).isEqualTo("80");
        JsonNode email = email("Your result is ready");
        assertThat(email.get("Text").asString()).contains("Hello Asha", "80 of 100 points", "http://app.test/sessions/");
        assertThat(email.at("/From/Address").asString()).isEqualTo("no-reply@devassess.local");

        String id = page.at("/items/0/id").asString();
        call(UUID.randomUUID(), HttpMethod.POST, "/api/v1/me/notifications/" + id + ":read", null)
                .expectStatus().isNotFound();
        call(user, HttpMethod.POST, "/api/v1/me/notifications/" + id + ":read", null).expectStatus().isNoContent();
        await().atMost(Duration.ofSeconds(20)).until(() -> states(seen).getLast().equals("0 " + id));
        assertThat(emails()).hasSize(1);
        stream.body().close();
    }

    @Test
    void anotherScoreAfterGradingAgainIsNewsAndTheSameScoreIsNot() {
        register(address);
        regraded(80, 80);
        regraded(80, 100);
        await().atMost(Duration.ofSeconds(40)).until(() -> types().size() == 1);
        assertThat(types()).containsExactly("RESULT_CHANGED");
        assertThat(email("Your result has changed").get("Text").asString())
                .contains("graded your submission again: 100 of 100 points (before: 80).");
    }

    private void regraded(int before, int score) {
        UUID id = UUID.randomUUID();
        send(Topics.SUBMISSION_EVENTS, event("SubmissionRegraded", id, new SubmissionRegradedV1(id, user, user,
                UUID.randomUUID(), "FINAL", 2, BigDecimal.valueOf(before), BigDecimal.valueOf(score),
                BigDecimal.valueOf(100), false, Instant.now(), null)));
    }

    @Test
    void everybodyIsRemindedOnce() {
        register(address);
        UUID soon = contest("Soon Cup\nBcc: evil@example.test", Duration.ofMinutes(10));
        UUID later = contest("Later Cup", Duration.ofMinutes(40));
        UUID cancelled = contest("Cancelled Cup", Duration.ofMinutes(40));
        for (UUID contest : List.of(soon, later, cancelled)) {
            send(Topics.CONTEST_EVENTS, event("RegistrationCreated", contest,
                    new RegistrationCreatedV1(contest, user, Instant.now())));
        }
        send(Topics.CONTEST_EVENTS, event("ContestCancelled", cancelled, new ContestCancelledV1(cancelled)));

        await().atMost(Duration.ofSeconds(40)).until(() -> types().size() == 2);
        IntStream.range(0, 8).parallel().forEach(i -> service.remind());
        assertThat(types()).containsExactlyInAnyOrder("CONTEST_STARTING", "CONTEST_CANCELLED");
        assertThat(email("Soon Cup Bcc: evil@example.test starts in 10 minutes").get("Bcc").size()).isZero();
        email("Cancelled Cup is cancelled");

        jdbc.sql("UPDATE contests SET starts_at = now() + interval '14 minutes' WHERE id = ?").param(later).update();
        IntStream.range(0, 8).parallel().forEach(i -> service.remind());
        assertThat(types()).hasSize(3);
    }

    @Test
    void peopleDecideAboutEmails() {
        register(address);
        assertThat(get("/api/v1/me/notification-preferences").get("email").asString()).isEqualTo(address);
        call(user, HttpMethod.PUT, "/api/v1/me/notification-preferences",
                "{\"emailEnabled\": true, \"disabledTypes\": [\"CONTEST_RESULT\"]}").expectStatus().isOk();
        result("First Cup", Instant.now());
        await().atMost(Duration.ofSeconds(40)).until(() -> states().equals(List.of("NONE")));

        call(user, HttpMethod.PUT, "/api/v1/me/notification-preferences",
                "{\"emailEnabled\": true, \"disabledTypes\": []}").expectStatus().isOk();
        result("Old Cup", Instant.now().minus(Duration.ofHours(3)));   // too old for an email
        result("Second Cup", Instant.now());
        email("Final ranking of Second Cup");
        assertThat(types()).hasSize(3);
        await().atMost(Duration.ofSeconds(20)).until(() -> states().equals(List.of("NONE", "NONE", "SENT")));
        assertThat(emails()).hasSize(1);

        call(user, HttpMethod.POST, "/api/v1/me/notifications:readAll", null).expectStatus().isNoContent();
        assertThat(get("/api/v1/me/notifications?limit=2").get("unread").asInt()).isZero();
        String cursor = get("/api/v1/me/notifications?limit=2").get("nextCursor").asString();
        assertThat(get("/api/v1/me/notifications?limit=2&cursor=" + cursor).get("items").size()).isEqualTo(1);
        call(user, HttpMethod.PUT, "/api/v1/me/notification-preferences", "{\"emailEnabled\": true}")
                .expectStatus().isBadRequest();
    }

    @Test
    void emailsWaitForTheMailServer() {
        register(address);
        int right = mail.getPort();
        mail.setPort(1);   // nobody listens there
        try {
            result("Patient Cup", Instant.now());
            // The failed try is finished when it has written down when to try again: in 20 seconds
            await().atMost(Duration.ofSeconds(40)).until(() -> jdbc.sql("""
                    SELECT count(*) FROM notifications WHERE user_id = ? AND email_state = 'DUE'
                    AND email_attempts = 1 AND email_next_at < now() + interval '25 seconds'
                    """).param(user).query(Integer.class).single() == 1);
        } finally {
            mail.setPort(right);
        }
        assertThat(emails()).isEmpty();
        jdbc.sql("UPDATE notifications SET email_next_at = now() WHERE user_id = ?").param(user).update();
        IntStream.range(0, 4).parallel().forEach(i -> sender.sendDue());
        email("Final ranking of Patient Cup");
        assertThat(emails()).hasSize(1);
    }

    // ---- helpers

    /** What the stream sent so far, as "unread latest". */
    private List<String> states(List<String> lines) {
        synchronized (lines) {
            return lines.stream().filter(l -> l.startsWith("data:")).map(l -> json.readTree(l.substring(5)))
                    .map(n -> n.get("unread").asString() + " " + (n.get("latest").isNull() ? null
                            : n.get("latest").asString())).toList();
        }
    }

    private void register(String email) {
        send(Topics.USER_EVENTS, event("UserRegistered", user, new UserRegisteredV1(user, "Asha", email)));
        await().atMost(Duration.ofSeconds(40)).until(() -> jdbc.sql(
                "SELECT count(*) FROM user_contacts WHERE user_id = ?").param(user).query(Integer.class).single() == 1);
    }

    private UUID contest(String title, Duration startsIn) {
        UUID id = UUID.randomUUID();
        Instant start = Instant.now().plus(startsIn);
        send(Topics.CONTEST_EVENTS, event("ContestScheduled", id, new ContestScheduledV1(id, "cup", title, start, null,
                start.plusSeconds(3600), List.of())));
        return id;
    }

    private EventEnvelope<?> graded(String kind, int score) {
        UUID id = UUID.randomUUID();
        EventEnvelope<?> event = event("SubmissionGraded", user, new SubmissionGradedV1(id, id, user, id, kind, 1,
                BigDecimal.valueOf(score).setScale(2), BigDecimal.valueOf(100), false, Instant.now(), null));
        send(Topics.SUBMISSION_EVENTS, event);
        return event;
    }

    private void result(String contest, Instant at) {
        send(Topics.NOTIFICATION_COMMANDS, new EventEnvelope<>(UUID.randomUUID(), "SendNotification", 1, at, "test",
                "test", user, new SendNotificationV1(user, "CONTEST_RESULT", Map.of("contestSlug", "cup",
                        "contestTitle", contest, "rank", "1", "participants", "3", "points", "100"))));
    }

    private static EventEnvelope<?> event(String type, UUID id, Record data) {
        return new EventEnvelope<>(UUID.randomUUID(), type, 1, Instant.now(), "test", "test", id, data);
    }

    private void send(String topic, EventEnvelope<?> event) {
        kafka.send(topic, event.aggregateId().toString(), json.writeValueAsString(event)).join();
    }

    private List<String> types() {
        return jdbc.sql("SELECT type FROM notifications WHERE user_id = ? ORDER BY id").param(user)
                .query(String.class).list();
    }

    private List<String> states() {
        return jdbc.sql("SELECT email_state FROM notifications WHERE user_id = ? ORDER BY id").param(user)
                .query(String.class).list();
    }

    private List<JsonNode> emails() {
        return StreamSupport.stream(mailpit("/api/v1/search?query=to:" + address).get("messages").spliterator(), false)
                .toList();
    }

    private JsonNode email(String subject) {
        JsonNode found = await().atMost(Duration.ofSeconds(40)).until(() -> emails().stream()
                .filter(m -> m.get("Subject").asString().equals(subject)).findFirst().orElse(null),
                java.util.Objects::nonNull);
        return mailpit("/api/v1/message/" + found.get("ID").asString());
    }

    private JsonNode mailpit(String path) {
        try {
            return json.readTree(http.send(HttpRequest.newBuilder(URI.create("http://" + MAILPIT.getHost() + ":"
                    + MAILPIT.getMappedPort(8025) + path)).build(), HttpResponse.BodyHandlers.ofString()).body());
        } catch (java.io.IOException | InterruptedException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String bearer(UUID user) {
        return "Bearer " + TestIdentityProvider.token(user, "CANDIDATE");
    }

    private JsonNode get(String path) {
        return json.readTree(call(user, HttpMethod.GET, path, null).expectStatus().isOk().expectBody(String.class)
                .returnResult().getResponseBody());
    }

    private RestTestClient.ResponseSpec call(UUID who, HttpMethod method, String path, String body) {
        var request = client.method(method).uri(path).header("Authorization", bearer(who));
        return body == null ? request.exchange()
                : request.contentType(MediaType.APPLICATION_JSON).body(body).exchange();
    }
}
