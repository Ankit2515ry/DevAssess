package dev.devassess.booking;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Service;

@Service
public class BookingService {

    public enum Result {
        BOOKED, TAKEN, NOT_PAID
    }

    private final PaymentService payments;
    private final Map<String, String> customerBySeat = new ConcurrentHashMap<>();

    public BookingService(PaymentService payments) {
        this.payments = payments;
    }

    public Result book(String seat, String customer) {
        // Check and reserve in one step, before the slow payment. Other seats do not wait.
        if (customerBySeat.putIfAbsent(seat, customer) != null) {
            return Result.TAKEN;
        }
        if (!payments.charge(customer)) {
            customerBySeat.remove(seat, customer);
            return Result.NOT_PAID;
        }
        return Result.BOOKED;
    }

    /** @return null if the seat is free */
    public String customerOf(String seat) {
        return customerBySeat.get(seat);
    }
}
