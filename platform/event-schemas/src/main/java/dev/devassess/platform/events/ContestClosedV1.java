package dev.devassess.platform.events;

import java.util.UUID;

/**
 * Nothing more can be submitted: every session of the contest is over.
 *
 * @param acceptedSubmissions a reader that has seen fewer must wait for the rest
 */
public record ContestClosedV1(UUID contestId, int acceptedSubmissions) {
}
