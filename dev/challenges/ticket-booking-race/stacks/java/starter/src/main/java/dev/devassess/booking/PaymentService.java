package dev.devassess.booking;

import org.springframework.stereotype.Service;

/** Stands for a payment company on the internet: slow, and sometimes it says no. */
@Service
public class PaymentService {

    /** @return false if the customer cannot pay */
    public boolean charge(String customer) {
        try {
            Thread.sleep(200);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
        return !customer.startsWith("no-money");
    }
}
