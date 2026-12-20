package dev.devassess.booking.visible;

import static org.assertj.core.api.Assertions.assertThat;

import dev.devassess.booking.BookingService;
import dev.devassess.booking.BookingService.Result;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest
class BookingTest {

    @Autowired
    private BookingService bookings;

    @Test
    void aBookedSeatIsTaken() {
        assertThat(bookings.book("A1", "Asha")).isEqualTo(Result.BOOKED);
        assertThat(bookings.book("A1", "Ravi")).isEqualTo(Result.TAKEN);
        assertThat(bookings.customerOf("A1")).isEqualTo("Asha");
    }

    @Test
    void twoCustomersAtTheSameMoment() throws Exception {
        CountDownLatch go = new CountDownLatch(1);
        try (var threads = Executors.newFixedThreadPool(2)) {
            var results = IntStream.range(0, 2).mapToObj(i -> threads.submit((Callable<Result>) () -> {
                go.await();
                return bookings.book("A2", "Customer " + i);
            })).toList();
            go.countDown();
            assertThat(List.of(results.get(0).get(), results.get(1).get()))
                    .containsExactlyInAnyOrder(Result.BOOKED, Result.TAKEN);
        }
    }
}
