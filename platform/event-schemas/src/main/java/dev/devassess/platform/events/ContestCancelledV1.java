package dev.devassess.platform.events;

import java.util.UUID;

/** The contest does not take place. */
public record ContestCancelledV1(UUID contestId) {
}
