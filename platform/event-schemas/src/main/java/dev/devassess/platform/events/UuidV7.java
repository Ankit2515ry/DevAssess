package dev.devassess.platform.events;

import java.security.SecureRandom;
import java.util.UUID;

/**
 * Ids that sort by creation time (ADR-021): 48 bits of time, then random bits. For rows written
 * without Hibernate, when the id is needed before the insert.
 */
public final class UuidV7 {

    private static final SecureRandom RANDOM = new SecureRandom();

    private UuidV7() {
    }

    public static UUID create() {
        long time = System.currentTimeMillis();
        long high = time << 16 | 0x7000 | RANDOM.nextInt(0x1000);            // version 7
        long low = RANDOM.nextLong() >>> 2 | 0x8000_0000_0000_0000L;         // the standard variant
        return new UUID(high, low);
    }
}
