package dev.devassess.platform.events;

import java.util.UUID;

/** The public ranking stops changing. Candidates can still submit. */
public record ContestFrozenV1(UUID contestId) {
}
