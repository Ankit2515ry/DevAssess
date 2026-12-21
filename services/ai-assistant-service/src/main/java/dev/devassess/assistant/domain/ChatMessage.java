package dev.devassess.assistant.domain;

import java.time.Instant;
import java.util.UUID;

/** @param content for TOOL the path of the file that the tutor read */
public record ChatMessage(UUID id, Role role, String content, Instant createdAt) {

    public enum Role {
        USER, ASSISTANT, TOOL
    }
}
