package dev.devassess.challenge.domain;

import java.util.List;
import java.util.UUID;

/** What a contest needs to know when somebody adds a challenge to it. */
public record CurrentVersion(UUID challengeVersionId, String slug, String title, int timeLimitMinutes,
        List<String> stacks) {
}
