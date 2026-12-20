package dev.devassess.platform.events;

import java.util.UUID;

/** The time of the contest is over. The last submissions may still be on their way. */
public record ContestEndedV1(UUID contestId) {
}
