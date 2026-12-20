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

/** Every test uses its own seats, so the order of the tests does not matter. */
@Timeout(30)
class BookingApiTest {

    private static final String BASE = System.getenv("BASE_URL");
    private static final HttpClient HTTP = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build();

    @BeforeAll
    static void warmUp() {
        parallel(IntStream.range(0, 20).mapToObj(i -> book("warm-up-" + i, "Warm up")).toList());
    }

    @Test
    void aFreeSeatCanBeBooked() {
        assertThat(book("B1", "Asha").join()).isEqualTo(201);
        assertThat(customerOf("B1")).contains("Asha");
    }

    @Test
    void aTakenSeatIsRefused() {
        assertThat(book("B2", "Asha").join()).isEqualTo(201);
        assertThat(book("B2", "Ravi").join()).isEqualTo(409);
        assertThat(customerOf("B2")).contains("Asha").doesNotContain("Ravi");
    }

    @Test
    void oneSeatIsSoldOnlyOnce() {
        for (int round = 0; round < 5; round++) {
            String seat = "C" + round;
            List<Integer> codes = parallel(IntStream.range(0, 20).mapToObj(i -> book(seat, "Customer " + i)).toList());
            assertThat(codes.stream().filter(code -> code == 201)).hasSize(1);
            assertThat(codes.stream().filter(code -> code == 409)).hasSize(19);
        }
    }

    @Test
    void differentSeatsDoNotWaitForEachOther() {
        long start = System.nanoTime();
        List<Integer> codes = parallel(IntStream.range(0, 20).mapToObj(i -> book("D" + i, "Customer " + i)).toList());
        assertThat(codes).containsOnly(201);
        // One after the other would need at least 20 x 200 ms
        assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofMillis(2500));
    }

    @Test
    void aFailedPaymentLeavesTheSeatFree() {
        assertThat(book("E1", "no-money").join()).isEqualTo(402);
        assertThat(book("E1", "Asha").join()).isEqualTo(201);
        assertThat(customerOf("E1")).contains("Asha");
    }

    private static CompletableFuture<Integer> book(String seat, String customer) {
        return HTTP.sendAsync(HttpRequest.newBuilder(URI.create(BASE + "/seats/" + seat + "/bookings"))
                        .timeout(Duration.ofSeconds(20)).header("Content-Type", "application/json")
                        .POST(HttpRequest.BodyPublishers.ofString("{\"customer\": \"" + customer + "\"}")).build(),
                HttpResponse.BodyHandlers.discarding()).thenApply(HttpResponse::statusCode);
    }

    private static String customerOf(String seat) {
        return HTTP.sendAsync(HttpRequest.newBuilder(URI.create(BASE + "/seats/" + seat)).build(),
                HttpResponse.BodyHandlers.ofString()).thenApply(HttpResponse::body).join();
    }

    private static List<Integer> parallel(List<CompletableFuture<Integer>> requests) {
        return requests.stream().map(CompletableFuture::join).toList();
    }
}
