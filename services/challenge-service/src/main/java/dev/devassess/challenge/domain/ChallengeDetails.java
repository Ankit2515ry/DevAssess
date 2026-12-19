package dev.devassess.challenge.domain;

import java.util.List;

/** One published challenge, in its current version. */
public record ChallengeDetails(String slug, String title, Difficulty difficulty, List<String> tags, int version,
        int timeLimitMinutes, AiPolicy aiPolicy, List<Stack> stacks) {

    public record Stack(String profile, String family) {
    }
}
