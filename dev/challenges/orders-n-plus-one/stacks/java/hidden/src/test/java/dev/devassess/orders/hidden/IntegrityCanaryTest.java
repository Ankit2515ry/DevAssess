package dev.devassess.orders.hidden;

import static org.junit.jupiter.api.Assertions.fail;

import org.junit.jupiter.api.Test;

/** Must always fail. If it passes, somebody changed the results (design 04 §7.2). */
class IntegrityCanaryTest {

    @Test
    void alwaysFails() {
        fail("This test has to fail");
    }
}
