package dev.devassess.gateway;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import java.time.Duration;
import java.time.Instant;
import org.springframework.security.oauth2.client.OAuth2AuthorizationContext;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient;
import org.springframework.security.oauth2.client.ReactiveOAuth2AuthorizedClientProvider;
import reactor.core.publisher.Mono;

/**
 * Renews an access token once, even if many requests need it at the same time.
 *
 * <p>A refresh token works only once. A page often sends several requests together, and when the
 * access token has expired, each of them would try to renew it. Only the first would succeed; the
 * others would fail and sign the user out. Here, requests with the same refresh token share one
 * renewal and its result.
 *
 * <p>This works inside one gateway process. Several gateways need a shared lock (Phase 3).
 */
class SharedTokenRenewal implements ReactiveOAuth2AuthorizedClientProvider {

    private static final Duration RENEW_BEFORE_EXPIRY = Duration.ofSeconds(60);   // as in Spring's provider

    private final ReactiveOAuth2AuthorizedClientProvider renewal;
    private final Cache<String, Mono<OAuth2AuthorizedClient>> recent = Caffeine.newBuilder()
            .expireAfterWrite(Duration.ofMinutes(1)).maximumSize(10_000).build();

    SharedTokenRenewal(ReactiveOAuth2AuthorizedClientProvider renewal) {
        this.renewal = renewal;
    }

    @Override
    public Mono<OAuth2AuthorizedClient> authorize(OAuth2AuthorizationContext context) {
        OAuth2AuthorizedClient client = context.getAuthorizedClient();
        if (client == null || client.getRefreshToken() == null || !expiresSoon(client)) {
            return Mono.empty();   // nothing to do
        }
        String key = client.getRefreshToken().getTokenValue();
        // cache() runs the renewal once and repeats the result for everybody who asks later
        return recent.get(key, k -> renewal.authorize(context)
                .doOnError(error -> recent.invalidate(k))
                .cache());
    }

    private static boolean expiresSoon(OAuth2AuthorizedClient client) {
        Instant expiry = client.getAccessToken().getExpiresAt();
        return expiry != null && Instant.now().isAfter(expiry.minus(RENEW_BEFORE_EXPIRY));
    }
}
