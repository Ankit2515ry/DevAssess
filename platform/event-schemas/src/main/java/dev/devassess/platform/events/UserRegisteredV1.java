package dev.devassess.platform.events;

import java.util.UUID;

/**
 * The first sign-in of a person.
 *
 * @param email null if the provider has not verified any
 */
public record UserRegisteredV1(UUID userId, String displayName, String email) {
}
