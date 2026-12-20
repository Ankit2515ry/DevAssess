package dev.devassess.platform.events;

import java.util.UUID;

/** Sent at every later sign-in, because the name may have changed. It also helps readers that started late. */
public record UserUpdatedV1(UUID userId, String displayName, String email) {
}
