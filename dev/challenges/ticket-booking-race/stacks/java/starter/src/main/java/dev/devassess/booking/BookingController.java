package dev.devassess.booking;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class BookingController {

    public record Booking(String customer) {
    }

    public record Seat(String seat, String customer) {
    }

    private final BookingService bookings;

    public BookingController(BookingService bookings) {
        this.bookings = bookings;
    }

    /** The grading asks this address to find out whether the application has started. */
    @GetMapping("/health")
    public String health() {
        return "UP";
    }

    @GetMapping("/seats/{seat}")
    public Seat get(@PathVariable String seat) {
        return new Seat(seat, bookings.customerOf(seat));
    }

    /** 201: booked. 409: somebody else has the seat. 402: the payment failed. */
    @PostMapping("/seats/{seat}/bookings")
    public ResponseEntity<Seat> book(@PathVariable String seat, @RequestBody Booking booking) {
        return switch (bookings.book(seat, booking.customer())) {
            case BOOKED -> ResponseEntity.status(HttpStatus.CREATED).body(new Seat(seat, booking.customer()));
            case TAKEN -> ResponseEntity.status(HttpStatus.CONFLICT).build();
            case NOT_PAID -> ResponseEntity.status(HttpStatus.PAYMENT_REQUIRED).build();
        };
    }
}
