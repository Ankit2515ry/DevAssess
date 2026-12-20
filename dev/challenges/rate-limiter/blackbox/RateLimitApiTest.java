import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

/** Every test uses its own customers, so the order of the tests does not matter. */
@Timeout(30)
class RateLimitApiTest {

    private static final String BASE = System.getenv("BASE_URL");
    private static final HttpClient HTTP = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build();

    @BeforeAll
    static void warmUp() {
        together("warm-up", 20);
    }

    @Test
    void requestsWithinTheLimitAreAnswered() {
        assertThat(oneByOne("within", 5)).containsOnly(200);
    }

    @Test
    void aRequestWithoutACustomerIsRefused() {
        assertThat(get("/prices/tea", null).join().statusCode()).isEqualTo(400);
    }

    @Test
    void healthHasNoLimit() {
        for (int i = 0; i < 10; i++) {
            assertThat(get("/health", "health").join().statusCode()).isEqualTo(200);
        }
    }

    @Test
    void theSixthRequestIsRefused() {
        assertThat(oneByOne("sixth", 7)).containsExactly(200, 200, 200, 200, 200, 429, 429);
    }

    @Test
    void customersDoNotShareTheLimit() {
        assertThat(oneByOne("greedy", 6)).endsWith(429);
        assertThat(oneByOne("modest", 1)).containsExactly(200);
    }

    @Test
    void retryAfterTellsWhenToComeBack() throws InterruptedException {
        oneByOne("patient", 5);
        HttpResponse<Void> refused = get("/prices/tea", "patient").join();
        assertThat(refused.statusCode()).isEqualTo(429);
        String seconds = refused.headers().firstValue("Retry-After").orElse("missing");
        assertThat(seconds).isIn("1", "2", "3");

        Thread.sleep(Duration.ofSeconds(Integer.parseInt(seconds)).plusMillis(200));

        assertThat(oneByOne("patient", 1)).containsExactly(200);
    }

    @Test
    void parallelRequestsCannotPassTheLimit() {
        for (int round = 0; round < 5; round++) {
            List<Integer> codes = together("parallel-" + round, 20);
            assertThat(codes.stream().filter(code -> code == 200)).hasSize(5);
            assertThat(codes.stream().filter(code -> code == 429)).hasSize(15);
        }
    }

    private static List<Integer> oneByOne(String customer, int requests) {
        return IntStream.range(0, requests).mapToObj(i -> get("/prices/tea", customer).join().statusCode()).toList();
    }

    private static List<Integer> together(String customer, int requests) {
        List<CompletableFuture<HttpResponse<Void>>> all =
                IntStream.range(0, requests).mapToObj(i -> get("/prices/tea", customer)).toList();
        return all.stream().map(answer -> answer.join().statusCode()).toList();
    }

    private static CompletableFuture<HttpResponse<Void>> get(String path, String customer) {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(BASE + path)).timeout(Duration.ofSeconds(10));
        if (customer != null) {
            request.header("X-Customer", customer);
        }
        return HTTP.sendAsync(request.build(), HttpResponse.BodyHandlers.discarding());
    }
}
