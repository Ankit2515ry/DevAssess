package dev.devassess.challenge.domain;

import java.util.UUID;

/** Everything that is needed to start a session: the rules, the image and the starter files. */
public record LaunchSpec(UUID challengeVersionId, int timeLimitMinutes, AiPolicy aiPolicy, String stackProfile,
        String imageDigest, int reservationMb, int limitMb, String starterKey, String starterSha256,
        String visibleTestCommand) {
}
