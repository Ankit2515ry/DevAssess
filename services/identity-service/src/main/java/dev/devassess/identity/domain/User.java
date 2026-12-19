package dev.devassess.identity.domain;

import java.util.List;
import java.util.UUID;

public record User(UUID id, String displayName, String email, String avatarUrl, boolean active, List<String> roles) {
}
