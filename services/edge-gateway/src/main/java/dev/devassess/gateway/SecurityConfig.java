package dev.devassess.gateway;

import java.time.Duration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.annotation.web.reactive.EnableWebFluxSecurity;
import org.springframework.security.config.web.server.ServerHttpSecurity;
import org.springframework.security.oauth2.client.DelegatingReactiveOAuth2AuthorizedClientProvider;
import org.springframework.security.oauth2.client.AuthorizationCodeReactiveOAuth2AuthorizedClientProvider;
import org.springframework.security.oauth2.client.ReactiveOAuth2AuthorizedClientManager;
import org.springframework.security.oauth2.client.RefreshTokenReactiveOAuth2AuthorizedClientProvider;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.registration.InMemoryReactiveClientRegistrationRepository;
import org.springframework.security.oauth2.client.registration.ReactiveClientRegistrationRepository;
import org.springframework.security.oauth2.client.web.DefaultReactiveOAuth2AuthorizedClientManager;
import org.springframework.security.oauth2.client.web.server.ServerOAuth2AuthorizedClientRepository;
import org.springframework.security.oauth2.client.web.server.WebSessionServerOAuth2AuthorizedClientRepository;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.web.server.SecurityWebFilterChain;
import org.springframework.security.web.server.authentication.RedirectServerAuthenticationFailureHandler;
import org.springframework.security.web.server.authentication.RedirectServerAuthenticationSuccessHandler;
import org.springframework.security.web.server.authentication.logout.HttpStatusReturningServerLogoutSuccessHandler;
import org.springframework.security.web.server.authentication.logout.ServerLogoutHandler;
import org.springframework.security.web.server.authentication.logout.WebSessionServerLogoutHandler;
import org.springframework.security.web.server.csrf.CookieServerCsrfTokenRepository;
import org.springframework.security.web.server.csrf.CsrfToken;
import org.springframework.security.web.server.csrf.ServerCsrfTokenRequestAttributeHandler;
import org.springframework.security.web.server.savedrequest.NoOpServerRequestCache;
import org.springframework.security.web.server.util.matcher.ServerWebExchangeMatchers;
import org.springframework.web.reactive.function.BodyInserters;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.server.WebFilter;
import reactor.core.publisher.Mono;

/**
 * The gateway as "backend for frontend" (ADR-012). It signs the user in at identity-service and
 * keeps the tokens in a session in Valkey. The browser only gets the session cookie.
 */
@Configuration
@EnableWebFluxSecurity
class SecurityConfig {

    private static final Logger log = LoggerFactory.getLogger(SecurityConfig.class);

    /** Must match the route of the callback, /login/oauth2/code/rj. */
    static final String REGISTRATION = "rj";

    @Bean
    SecurityWebFilterChain security(ServerHttpSecurity http, ServerOAuth2AuthorizedClientRepository clients,
            ServerLogoutHandler revokeRefreshToken) {
        CookieServerCsrfTokenRepository csrfTokens = CookieServerCsrfTokenRepository.withHttpOnlyFalse();
        csrfTokens.setCookieCustomizer(cookie -> cookie.secure(true).sameSite("Lax"));

        return http
                .authorizeExchange(exchanges -> exchanges
                        .pathMatchers("/actuator/health/**", "/actuator/prometheus").permitAll()   // answers only on the management port
                        .anyExchange().authenticated())
                .oauth2Login(login -> login
                        .authorizedClientRepository(clients)
                        .authenticationSuccessHandler(new RedirectServerAuthenticationSuccessHandler("/"))
                        .authenticationFailureHandler((exchange, ex) -> {
                            log.warn("Sign-in failed: {}", ex.toString());
                            return new RedirectServerAuthenticationFailureHandler("/?signin=failed")
                                    .onAuthenticationFailure(exchange, ex);
                        }))
                // The page reads the XSRF-TOKEN cookie and sends it back as X-XSRF-TOKEN. Another
                // website can make the browser send our cookies, but it cannot read them.
                .csrf(csrf -> csrf
                        .csrfTokenRepository(csrfTokens)
                        .csrfTokenRequestHandler(new ServerCsrfTokenRequestAttributeHandler())
                        .accessDeniedHandler((exchange, ex) -> fail(HttpStatus.FORBIDDEN)))
                // JavaScript cannot follow a redirect to a sign-in page, so answer 401 instead.
                .exceptionHandling(handling -> handling
                        .authenticationEntryPoint((exchange, ex) -> fail(HttpStatus.UNAUTHORIZED))
                        .accessDeniedHandler((exchange, ex) -> fail(HttpStatus.FORBIDDEN)))
                .requestCache(cache -> cache.requestCache(NoOpServerRequestCache.getInstance()))
                .logout(logout -> logout
                        .requiresLogout(ServerWebExchangeMatchers.pathMatchers(HttpMethod.POST, "/logout"))
                        .logoutHandler(handlers -> {
                            handlers.addFirst(revokeRefreshToken);   // needs the session, so it goes first
                            handlers.addLast(new WebSessionServerLogoutHandler());
                        })
                        .logoutSuccessHandler(
                                new HttpStatusReturningServerLogoutSuccessHandler(HttpStatus.NO_CONTENT)))
                .build();
    }

    /** GatewayErrorHandler turns this into Problem Details. */
    private static Mono<Void> fail(HttpStatus status) {
        return Mono.error(new ResponseStatusException(status));
    }

    /**
     * Written in Java, not in application.yml: with only an issuer there, Spring would call
     * identity-service while starting, and the gateway could not start without it.
     */
    @Bean
    ReactiveClientRegistrationRepository clientRegistrations(@Value("${devassess.issuer}") String issuer,
            @Value("${devassess.public-url}") String publicUrl, @Value("${GATEWAY_CLIENT_SECRET}") String secret) {
        return new InMemoryReactiveClientRegistrationRepository(ClientRegistration.withRegistrationId(REGISTRATION)
                .clientId("edge-gateway")
                .clientSecret(secret)
                .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
                .redirectUri(publicUrl + "/login/oauth2/code/" + REGISTRATION)
                .scope("openid")
                .issuerUri(issuer)
                .authorizationUri(issuer + "/oauth2/authorize")
                .tokenUri(issuer + "/oauth2/token")
                .jwkSetUri(issuer + "/oauth2/jwks")
                .clientSettings(ClientRegistration.ClientSettings.builder().requireProofKey(true).build())   // PKCE
                .build());
    }

    /** Spring's default keeps tokens in the memory of one process. We keep them in the session. */
    @Bean
    ServerOAuth2AuthorizedClientRepository authorizedClients() {
        return new WebSessionServerOAuth2AuthorizedClientRepository();
    }

    /** Used by the TokenRelay filter: gives it the access token, and renews it when needed. */
    @Bean
    ReactiveOAuth2AuthorizedClientManager authorizedClientManager(ReactiveClientRegistrationRepository registrations,
            ServerOAuth2AuthorizedClientRepository clients) {
        var manager = new DefaultReactiveOAuth2AuthorizedClientManager(registrations, clients);
        manager.setAuthorizedClientProvider(new DelegatingReactiveOAuth2AuthorizedClientProvider(
                new AuthorizationCodeReactiveOAuth2AuthorizedClientProvider(),
                new SharedTokenRenewal(new RefreshTokenReactiveOAuth2AuthorizedClientProvider())));
        return manager;
    }

    /** At sign-out, tells identity-service that the refresh token must not work any more. */
    @Bean
    ServerLogoutHandler revokeRefreshToken(ServerOAuth2AuthorizedClientRepository clients,
            @Value("${devassess.issuer}") String issuer, @Value("${GATEWAY_CLIENT_SECRET}") String secret) {
        WebClient http = WebClient.create(issuer);
        return (exchange, authentication) -> clients
                .loadAuthorizedClient(REGISTRATION, authentication, exchange.getExchange())
                .mapNotNull(client -> client.getRefreshToken())
                .flatMap(token -> http.post().uri("/oauth2/revoke")
                        .headers(headers -> headers.setBasicAuth("edge-gateway", secret))
                        .body(BodyInserters.fromFormData("token", token.getTokenValue())
                                .with("token_type_hint", "refresh_token"))
                        .retrieve().toBodilessEntity())
                .timeout(Duration.ofSeconds(3))
                .onErrorResume(error -> {   // the user is signed out here in any case
                    log.warn("Could not revoke the refresh token: {}", error.toString());
                    return Mono.empty();
                })
                .then();
    }

    /** Spring creates the CSRF token only when somebody asks for it. This asks, so the cookie is sent. */
    @Bean
    WebFilter csrfCookie() {
        return (exchange, chain) -> {
            Mono<CsrfToken> token = exchange.getAttributeOrDefault(CsrfToken.class.getName(), Mono.empty());
            return token.then(chain.filter(exchange));
        };
    }
}
