package dev.devassess.platform.events;

import java.util.UUID;

/** The problems can be opened now. */
public record ContestStartedV1(UUID contestId) {
}
