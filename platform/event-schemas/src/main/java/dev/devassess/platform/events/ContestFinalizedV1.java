package dev.devassess.platform.events;

import java.util.UUID;

/** The final standings are stored. */
public record ContestFinalizedV1(UUID contestId, int participants) {
}
