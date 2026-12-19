package dev.devassess.challenge.domain;

import java.util.List;
import java.util.UUID;

/** One line of the catalog. */
public record ChallengeSummary(UUID id, String slug, String title, Difficulty difficulty, List<String> tags,
        List<String> stacks, int timeLimitMinutes) {
}
