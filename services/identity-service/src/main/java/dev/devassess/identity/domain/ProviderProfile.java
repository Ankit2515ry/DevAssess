package dev.devassess.identity.domain;

/**
 * What a provider such as GitHub tells us about a person.
 *
 * @param subject the provider's id of the account. It never changes, unlike the name or the email
 * @param verifiedEmail null if the provider has not verified any address
 */
public record ProviderProfile(String provider, String subject, String displayName, String verifiedEmail,
        String avatarUrl) {
}
