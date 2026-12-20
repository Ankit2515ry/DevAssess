package dev.devassess.leaderboard;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import dev.devassess.leaderboard.app.RankingService;
import dev.devassess.leaderboard.domain.Standing;
import dev.devassess.leaderboard.infra.redis.RankingCache;
import dev.devassess.platform.events.ContestClosedV1;
import dev.devassess.platform.events.ContestScheduledV1;
import dev.devassess.platform.events.EventEnvelope;
import dev.devassess.platform.events.SubmissionAcceptedV1;
import dev.devassess.platform.events.SubmissionFailedV1;
import dev.devassess.platform.events.SubmissionGradedV1;
import dev.devassess.platform.events.SubmissionRegradedV1;
import dev.devassess.platform.events.Topics;
import dev.devassess.platform.events.UserRegisteredV1;
import dev.devassess.platform.events.UserUpdatedV1;
import dev.devassess.platform.test.KafkaTestContainer;
import dev.devassess.platform.test.ServiceIntegrationTest;
import dev.devassess.platform.test.TestIdentityProvider;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.stream.IntStream;
import java.util.stream.StreamSupport;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureRestTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Import;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.testcontainers.containers.GenericContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Real PostgreSQL, Kafka and Valkey. The test plays the services that send the events. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureRestTestClient
@Import(LeaderboardIT.Results.class)
class LeaderboardIT extends ServiceIntegrationTest implements KafkaTestContainer {

    @ServiceConnection(name = "redis")
    static final GenericContainer<?> VALKEY = new GenericContainer<>("valkey/valkey:9.2.2").withExposedPorts(6379);

    static {
        VALKEY.start();
    }

    static class Results {

        final List<String> messages = new CopyOnWriteArrayList<>();

        @KafkaListener(topics = {Topics.LEADERBOARD_EVENTS, Topics.NOTIFICATION_COMMANDS}, groupId = "test")
        void on(String message) {
            messages.add(message);
        }
    }

    private static final UUID A = UUID.randomUUID();
    private static final UUID B = UUID.randomUUID();

    private final UUID contest = UUID.randomUUID();
    private final String slug = "cup-" + contest;
    private final Instant start = Instant.now().truncatedTo(ChronoUnit.SECONDS).minusSeconds(3600);

    @Autowired
    private RestTestClient client;
    @Autowired
    private KafkaTemplate<String, String> kafka;
    @Autowired
    private StringRedisTemplate redis;
    @Autowired
    private RankingService ranking;
    @Autowired
    private JdbcClient jdbc;
    @Autowired
    private JsonMapper json;
    @Autowired
    private Results results;

    @Test
    void ranksByPointsThenByTimeAndLostAttempts() {
        UUID asha = person("Asha");
        UUID ben = person("Ben");
        UUID chen = person("Chen");
        UUID dora = person("Dora");
        schedule(null, 3600);

        graded(asha, A, 600, 100);
        // Ben has the same points, and one submission without progress: 400 s + 300 s
        graded(ben, A, 200, 0);
        graded(ben, A, 400, 100);
        // Chen reached 60 of 100 in problem A and then something worse. The worse one changes nothing
        graded(chen, A, 100, 60);
        graded(chen, A, 900, 20);
        // Dora solved B, which has more points. Getting better step by step costs no extra time
        graded(dora, B, 1000, 50);
        graded(dora, B, 2000, 100);

        JsonNode page = waitFor(() -> page(0), p -> p.get("total").asInt() == 4
                && p.at("/rows/0/points").asInt() == 200 && p.at("/rows/2/penaltySeconds").asInt() == 700);
        assertThat(column(page, "displayName")).containsExactly("Dora", "Asha", "Ben", "Chen");
        assertThat(column(page, "penaltySeconds")).containsExactly("2000", "600", "700", "100");
        assertThat(column(page, "rank")).containsExactly("1", "2", "3", "4");
        assertThat(page.get("state").asString()).isEqualTo("LIVE");
        assertThat(page.at("/problems/1/label").asString()).isEqualTo("B");
        assertThat(page.at("/rows/3/problems/0/points").decimalValue()).isEqualByComparingTo("60");

        JsonNode mine = get("/leaderboard/me", ben);
        assertThat(mine.get("rank").asInt()).isEqualTo(3);
        assertThat(mine.get("rows").size()).isEqualTo(4);
        assertThat(get("/leaderboard/me", UUID.randomUUID()).get("rank").isNull()).isTrue();

        // Equal in everything: they share the second place, and the third is free
        graded(person("Emil"), A, 600, 100);
        page = waitFor(() -> page(0), p -> p.get("total").asInt() == 5);
        assertThat(column(page, "rank")).containsExactly("1", "2", "2", "4", "5");
    }

    @Test
    void freezeHidesOnlyWhatWasSubmittedLater() {
        UUID early = person("Early");
        UUID late = person("Late");
        schedule(1800, 3600);
        graded(early, A, 60, 80);
        UUID waiting = accepted(late, A, 1700);      // submitted before the freeze, graded in it
        graded(late, B, 1900, 100);                  // submitted in the freeze
        result(waiting, late, A, 50);

        JsonNode page = waitFor(() -> page(0), p -> p.get("total").asInt() == 2);
        assertThat(page.get("state").asString()).isEqualTo("FROZEN");
        assertThat(column(page, "displayName")).containsExactly("Early", "Late");
        assertThat(page.at("/rows/1/points").decimalValue()).isEqualByComparingTo("50");
        assertThat(page.toString()).doesNotContain("250");
        assertThat(redis.opsForZSet().reverseRange(RankingCache.liveKey(contest), 0, 0))
                .containsExactly(late.toString());

        // The end: everything counts, and the result goes to the other services
        ranking.finalizeContests();
        assertThat(page(0).get("state").asString()).isEqualTo("FROZEN");   // the contest is not closed yet
        UUID slow = accepted(early, B, 3500);
        send(Topics.CONTEST_EVENTS, contest, "ContestClosed", new ContestClosedV1(contest, 4));
        await().atMost(Duration.ofSeconds(30)).until(() -> jdbc.sql("""
                SELECT (SELECT count(*) FROM contest_results WHERE contest_id = :c)
                     + (SELECT count(*) FROM contest_submissions WHERE submission_id = :s)
                """).param("c", contest).param("s", slow).query(Integer.class).single() == 2);
        ranking.finalizeContests();
        assertThat(count("ContestFinalized", contest)).isZero();           // one result is still missing

        send(Topics.SUBMISSION_EVENTS, slow, "SubmissionFailed",
                new SubmissionFailedV1(slow, UUID.randomUUID(), early, "MANUAL", "no grader"));
        JsonNode last = waitFor(() -> page(0), p -> p.get("state").asString().equals("FINAL"));
        assertThat(column(last, "displayName")).containsExactly("Late", "Early");
        assertThat(get("/leaderboard/me", late).get("rank").asInt()).isEqualTo(1);
        IntStream.range(0, 4).parallel().forEach(i -> ranking.finalizeContests());
        await().atMost(Duration.ofSeconds(30)).until(() -> count("SendNotification", early) == 1
                && count("SendNotification", late) == 1 && count("ContestFinalized", contest) == 1);
        assertThat(results.messages).anyMatch(m -> m.contains(late.toString()) && m.contains("CONTEST_RESULT")
                && json.readTree(m).at("/data/data/rank").asString().equals("1"));

        // A test was wrong. Late loses the points for B, and Early gets the missing ones: they change places
        UUID wrong = jdbc.sql("SELECT submission_id FROM contest_submissions WHERE user_id = ? AND challenge_version_id = ?")
                .params(late, B).query(UUID.class).single();
        for (int i = 0; i < 2; i++) {
            regraded(slow, early, B, null, 100);
            regraded(wrong, late, B, BigDecimal.valueOf(100), 10);
        }
        JsonNode corrected = waitFor(() -> page(0), p -> column(p, "displayName").equals(List.of("Early", "Late")));
        assertThat(corrected.get("state").asString()).isEqualTo("FINAL");
        assertThat(corrected.at("/rows/0/points").decimalValue()).isEqualByComparingTo("280");
        assertThat(corrected.at("/rows/1/points").decimalValue()).isEqualByComparingTo("70");
        await().atMost(Duration.ofSeconds(30)).until(() -> count("SendNotification", early) == 2
                && count("SendNotification", late) == 2);
        assertThat(results.messages).anyMatch(m -> m.contains(late.toString())
                && m.contains("CONTEST_RESULT_CHANGED")
                && json.readTree(m).at("/data/data/rankBefore").asString().equals("1")
                && json.readTree(m).at("/data/data/rank").asString().equals("2"));
        assertThat(count("ContestFinalized", contest)).isEqualTo(1);
    }

    @Test
    void sameRankingAsAnIndependentCalculationInAnyOrder() {
        schedule(null, 3600);
        Random random = new Random(42);
        Map<UUID, List<int[]>> tries = new HashMap<>();   // {problem, second, score}
        List<Runnable> steps = new ArrayList<>();
        for (int p = 0; p < 60; p++) {
            UUID user = UUID.randomUUID();
            List<int[]> mine = new ArrayList<>();
            for (int i = 0; i < 1 + random.nextInt(6); i++) {
                int[] one = {random.nextInt(2), 60 * (1 + random.nextInt(50)) + i, 25 * random.nextInt(5)};
                mine.add(one);
                steps.add(() -> graded(user, one[0] == 0 ? A : B, one[1], one[2]));
            }
            tries.put(user, mine);
        }
        Collections.shuffle(steps, random);
        steps.forEach(Runnable::run);
        await().atMost(Duration.ofSeconds(60)).until(() -> jdbc.sql(
                "SELECT count(*) FROM contest_submissions WHERE contest_id = ? AND state = 'GRADED'").param(contest)
                .query(Integer.class).single() == steps.size());

        record Expected(UUID user, int points, int penalty) {
        }
        List<Expected> expected = tries.entrySet().stream().map(e -> {
            int points = 0;
            int penalty = 0;
            for (int problem = 0; problem < 2; problem++) {
                int worth = problem == 0 ? 1 : 2;
                int best = 0;
                int wasted = 0;
                int cost = 0;
                int current = problem;
                for (int[] t : e.getValue().stream().filter(t -> t[0] == current)
                        .sorted(Comparator.comparingInt(t -> t[1])).toList()) {
                    if (t[2] > best) {
                        best = t[2];
                        cost = t[1] + 300 * wasted;
                    } else {
                        wasted++;
                    }
                }
                points += best * worth;
                penalty += cost;
            }
            return new Expected(e.getKey(), points, penalty);
        }).sorted(Comparator.comparingInt(Expected::points).reversed().thenComparingInt(Expected::penalty)).toList();

        for (String source : List.of("updated one by one", "rebuilt", "PostgreSQL only")) {
            if (source.equals("rebuilt")) {
                redis.delete(RankingCache.publicKey(contest));
                ranking.rebuildAll();
                assertThat(redis.opsForZSet().zCard(RankingCache.publicKey(contest))).isEqualTo(60);
            } else if (source.equals("PostgreSQL only")) {
                redis.delete(RankingCache.publicKey(contest));
            }
            redis.delete(List.of("lb:" + contest + ":page:0", "lb:" + contest + ":page:1"));
            List<JsonNode> rows = new ArrayList<>(StreamSupport.stream(page(0).get("rows").spliterator(), false).toList());
            assertThat(rows).as(source).hasSize(50);
            page(1).get("rows").forEach(rows::add);
            assertThat(rows).as(source).hasSize(60);
            for (JsonNode row : rows) {
                Expected e = expected.stream().filter(x -> x.user().toString().equals(row.get("userId").asString()))
                        .findFirst().orElseThrow();
                assertThat(row.get("points").asInt()).as(source).isEqualTo(e.points());
                assertThat(row.get("penaltySeconds").asInt()).as(source).isEqualTo(e.penalty());
                long better = expected.stream().filter(x -> x.points() > e.points()
                        || x.points() == e.points() && x.penalty() < e.penalty()).count();
                assertThat(row.get("rank").asInt()).as(source).isEqualTo(better + 1);
            }
        }
    }

    @Test
    void unchangedPagesCostNothing() {
        schedule(null, 3600);
        waitFor(() -> page(0), p -> p.get("total").asInt() == 0);
        String tag = request("/leaderboard", UUID.randomUUID(), null).expectStatus().isOk()
                .returnResult(String.class).getResponseHeaders().getETag();
        request("/leaderboard", UUID.randomUUID(), tag).expectStatus().isNotModified();
        request("/leaderboard?page=-1", UUID.randomUUID(), null).expectStatus().isBadRequest();
        client.get().uri("/api/v1/contests/unknown/leaderboard").header("Authorization",
                "Bearer " + TestIdentityProvider.token(UUID.randomUUID(), "CANDIDATE")).exchange()
                .expectStatus().isNotFound().expectBody().jsonPath("$.code").isEqualTo("CONTEST_NOT_FOUND");
        client.get().uri("/api/v1/contests/" + slug + "/leaderboard").exchange().expectStatus().isUnauthorized();
    }

    @Test
    void oneNumberHoldsPointsAndPenalty() {
        Standing best = new Standing(A, 1, new BigDecimal("99999.99"), 0);
        Standing other = new Standing(A, 1, new BigDecimal("99999.99"), 86_400);
        assertThat(best.score()).isGreaterThan(other.score());
        for (Standing s : List.of(best, other, new Standing(B, 1, new BigDecimal("0.00"), 0))) {
            assertThat(Standing.of(s.userId(), 1, s.score())).isEqualTo(s);
        }
    }

    // ---- helpers

    private void schedule(Integer freezeSecond, int endSecond) {
        send(Topics.CONTEST_EVENTS, contest, "ContestScheduled", new ContestScheduledV1(contest, slug, "Cup", start,
                freezeSecond == null ? null : start.plusSeconds(freezeSecond), start.plusSeconds(endSecond),
                List.of(new ContestScheduledV1.Problem(A, "A", 100), new ContestScheduledV1.Problem(B, "B", 200))));
        await().atMost(Duration.ofSeconds(40)).until(() -> jdbc.sql("SELECT count(*) FROM contests WHERE id = ?")
                .param(contest).query(Integer.class).single() == 1);
    }

    private UUID person(String name) {
        UUID id = UUID.randomUUID();
        send(Topics.USER_EVENTS, id, "UserRegistered", new UserRegisteredV1(id, "old name", null));
        send(Topics.USER_EVENTS, id, "UserUpdated", new UserUpdatedV1(id, name, null));
        await().atMost(Duration.ofSeconds(40)).until(() -> jdbc.sql("""
                SELECT count(*) FROM players WHERE user_id = ? AND display_name = ?
                """).params(id, name).query(Integer.class).single() == 1);
        return id;
    }

    private void graded(UUID user, UUID problem, int second, int score) {
        result(accepted(user, problem, second), user, problem, score);
    }

    private UUID accepted(UUID user, UUID problem, int second) {
        UUID id = UUID.randomUUID();
        send(Topics.SUBMISSION_EVENTS, id, "SubmissionAccepted", new SubmissionAcceptedV1(id, id, user, problem,
                "MANUAL", "USER", start.plusSeconds(second), contest));
        return id;
    }

    private void result(UUID id, UUID user, UUID problem, int score) {
        EventEnvelope<?> event = envelope("SubmissionGraded", id, new SubmissionGradedV1(id, id, user, problem,
                "MANUAL", 1, BigDecimal.valueOf(score), BigDecimal.valueOf(100), false, Instant.now(), contest));
        kafka.send(Topics.SUBMISSION_EVENTS, id.toString(), json.writeValueAsString(event)).join();
        kafka.send(Topics.SUBMISSION_EVENTS, id.toString(), json.writeValueAsString(event)).join();   // twice
    }

    private void regraded(UUID id, UUID user, UUID problem, BigDecimal before, int score) {
        send(Topics.SUBMISSION_EVENTS, id, "SubmissionRegraded", new SubmissionRegradedV1(id, id, user, problem,
                "MANUAL", 2, before, BigDecimal.valueOf(score), BigDecimal.valueOf(100), false, Instant.now(),
                contest));
    }

    private void send(String topic, UUID key, String type, Record data) {
        kafka.send(topic, key.toString(), json.writeValueAsString(envelope(type, key, data))).join();
    }

    private static EventEnvelope<?> envelope(String type, UUID id, Record data) {
        return new EventEnvelope<>(UUID.randomUUID(), type, 1, Instant.now(), "test", "test", id, data);
    }

    private long count(String type, UUID id) {
        return results.messages.stream().filter(m -> m.contains(id.toString()) && m.contains("\"" + type + "\"")).count();
    }

    private static JsonNode waitFor(java.util.function.Supplier<JsonNode> read,
            java.util.function.Predicate<JsonNode> ready) {
        return await().atMost(Duration.ofSeconds(40)).pollInterval(Duration.ofMillis(300))
                .ignoreExceptions().until(read::get, ready::test);
    }

    private static List<String> column(JsonNode page, String name) {
        return StreamSupport.stream(page.get("rows").spliterator(), false).map(r -> r.get(name).asString()).toList();
    }

    private JsonNode page(int number) {
        return get("/leaderboard?page=" + number, UUID.randomUUID());
    }

    private JsonNode get(String path, UUID user) {
        return json.readTree(request(path, user, null).expectStatus().isOk().expectBody(String.class)
                .returnResult().getResponseBody());
    }

    private RestTestClient.ResponseSpec request(String path, UUID user, String etag) {
        var request = client.get().uri("/api/v1/contests/" + slug + path)
                .header("Authorization", "Bearer " + TestIdentityProvider.token(user, "CANDIDATE"));
        return (etag == null ? request : request.header("If-None-Match", etag)).exchange();
    }
}
