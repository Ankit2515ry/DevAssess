package dev.devassess.challenge.domain;

import java.util.List;

/** One published challenge, in its current version. */
public record ChallengeDetails(String slug, String title, Difficulty difficulty, List<String> tags, int version,
        int timeLimitMinutes, AiPolicy aiPolicy, List<Stack> stacks) {

    /** @param editable patterns such as src/**: only these files count for grading */
    public record Stack(String profile, String family, List<String> editable, List<String> deny) {
    }
}
