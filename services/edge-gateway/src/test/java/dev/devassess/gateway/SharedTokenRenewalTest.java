package dev.devassess.gateway;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.oauth2.client.OAuth2AuthorizationContext;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.OAuth2AccessToken;
import org.springframework.security.oauth2.core.OAuth2RefreshToken;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

class SharedTokenRenewalTest {

    private static final ClientRegistration REGISTRATION = ClientRegistration.withRegistrationId("rj")
            .clientId("c").authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
            .redirectUri("http://r").authorizationUri("http://a").tokenUri("http://t").build();

    private final AtomicInteger renewals = new AtomicInteger();

    @Test
    void requestsAtTheSameTimeShareOneRenewal() {
        OAuth2AuthorizedClient renewed = client("new", Duration.ofMinutes(10));
        var shared = new SharedTokenRenewal(context -> Mono.defer(() -> {
            renewals.incrementAndGet();
            return Mono.delay(Duration.ofMillis(100)).thenReturn(renewed);
        }));

        List<OAuth2AuthorizedClient> results = Flux.range(0, 20)
                .flatMap(i -> shared.authorize(context(client("old", Duration.ofSeconds(5)))), 20)
                .collectList().block();

        assertThat(results).hasSize(20).containsOnly(renewed);
        assertThat(renewals).hasValue(1);
    }

    @Test
    void freshTokenIsNotRenewed() {
        var shared = new SharedTokenRenewal(context -> Mono.error(new AssertionError("renewed")));

        assertThat(shared.authorize(context(client("a", Duration.ofMinutes(5)))).block()).isNull();
    }

    @Test
    void failureIsNotRemembered() {
        OAuth2AuthorizedClient renewed = client("new", Duration.ofMinutes(10));
        var shared = new SharedTokenRenewal(context -> Mono.defer(() -> renewals.incrementAndGet() == 1
                ? Mono.error(new IllegalStateException("identity-service is down")) : Mono.just(renewed)));
        OAuth2AuthorizationContext context = context(client("old", Duration.ofSeconds(5)));

        assertThatThrownBy(() -> shared.authorize(context).block()).hasMessageContaining("down");
        assertThat(shared.authorize(context).block()).isSameAs(renewed);
    }

    private static OAuth2AuthorizationContext context(OAuth2AuthorizedClient client) {
        return OAuth2AuthorizationContext.withAuthorizedClient(client)
                .principal(new TestingAuthenticationToken("user", null)).build();
    }

    private static OAuth2AuthorizedClient client(String name, Duration left) {
        Instant now = Instant.now();
        return new OAuth2AuthorizedClient(REGISTRATION, "user",
                new OAuth2AccessToken(OAuth2AccessToken.TokenType.BEARER, "access-" + name,
                        now.minusSeconds(600), now.plus(left)),
                new OAuth2RefreshToken("refresh-" + name, now));
    }
}
