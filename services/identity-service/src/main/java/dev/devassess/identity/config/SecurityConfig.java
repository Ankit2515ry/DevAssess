package dev.devassess.identity.config;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import com.nimbusds.jose.jwk.source.JWKSource;
import com.nimbusds.jose.proc.SecurityContext;
import dev.devassess.identity.domain.User;
import dev.devassess.identity.infra.github.GitHubUserService;
import dev.devassess.identity.infra.persistence.AuditStore;
import dev.devassess.identity.infra.persistence.UserStore;
import dev.devassess.platform.events.AuditRecordedV1;
import dev.devassess.platform.events.UuidV7;
import dev.devassess.platform.web.ApiSecurity;
import jakarta.servlet.DispatcherType;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.interfaces.RSAPrivateCrtKey;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.RSAPublicKeySpec;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.core.io.Resource;
import org.springframework.jdbc.core.JdbcOperations;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.converter.RsaKeyConverters;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2ErrorCodes;
import org.springframework.security.oauth2.jwt.JwtClaimValidator;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.server.authorization.JdbcOAuth2AuthorizationService;
import org.springframework.security.oauth2.server.authorization.OAuth2AuthorizationService;
import org.springframework.security.oauth2.server.authorization.OAuth2TokenType;
import org.springframework.security.oauth2.server.authorization.authentication.OAuth2AuthorizationCodeRequestAuthenticationToken;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClientRepository;
import org.springframework.security.oauth2.server.authorization.token.JwtEncodingContext;
import org.springframework.security.oauth2.server.authorization.token.OAuth2TokenCustomizer;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.LoginUrlAuthenticationEntryPoint;
import org.springframework.web.util.UriComponentsBuilder;
import org.springframework.web.util.UriUtils;

/** Three sets of rules. The first one whose paths match a request is used. */
@Configuration
class SecurityConfig {

    private static final Logger log = LoggerFactory.getLogger(SecurityConfig.class);
    private static final String API_AUDIENCE = "devassess-api";
    private static final String START_GITHUB = "/oauth2/authorization/github";

    /** 1. The OAuth2 endpoints for our own clients: /oauth2/authorize, /oauth2/token, ... */
    @Bean
    @Order(1)
    SecurityFilterChain authorizationServer(HttpSecurity http) throws Exception {
        http.oauth2AuthorizationServer(server -> {
            http.securityMatcher(server.getEndpointsMatcher());
            server.oidc(oidc -> { });
            server.authorizationEndpoint(endpoint -> endpoint.authorizationResponseHandler(this::finishSignIn));
        });
        http.authorizeHttpRequests(requests -> requests.anyRequest().authenticated());
        // Not signed in yet: go to GitHub. Google will need a page with two buttons here.
        http.exceptionHandling(handling -> handling
                .authenticationEntryPoint(new LoginUrlAuthenticationEntryPoint(START_GITHUB)));
        return http.build();
    }

    /** 2. Our own API, protected by tokens like every other service. */
    @Bean
    @Order(2)
    SecurityFilterChain api(HttpSecurity http, ApiSecurity apiSecurity) throws Exception {
        http.securityMatcher("/api/**");
        apiSecurity.apply(http, List.of());
        return http.build();
    }

    /** 3. The way to GitHub and back. Everything else is closed. */
    @Bean
    @Order(3)
    SecurityFilterChain signIn(HttpSecurity http, GitHubUserService gitHubUsers, AuditStore audit,
            @Value("${devassess.public-url}") String publicUrl) throws Exception {
        http.authorizeHttpRequests(requests -> requests
                .dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                .requestMatchers("/actuator/health/**", "/actuator/prometheus").permitAll()
                .anyRequest().denyAll());
        http.oauth2Login(login -> login
                .loginPage(START_GITHUB)
                .userInfoEndpoint(info -> info.userService(gitHubUsers))
                .defaultSuccessUrl(publicUrl)   // only if nobody asked us for a sign-in
                .failureHandler((request, response, ex) -> {
                    log.warn("Sign-in failed: {}", ex.toString());
                    audit.add(UuidV7.create(), Instant.now(), "identity-service",
                            new AuditRecordedV1(TheftDetectingAuthorizationService.ANONYMOUS_ACTOR,
                                    "SIGN_IN_FAILED", "oauth2/github", null,
                                    Map.of("error", ex.getClass().getSimpleName())));
                    response.sendRedirect(publicUrl + "/?signin=failed");
                }));
        return http.build();
    }

    /**
     * Sends the code to the client, as Spring does by default, and ends our own session. Otherwise
     * a click on "Sign in" after signing out would continue as the same person without asking.
     */
    private void finishSignIn(HttpServletRequest request, HttpServletResponse response,
            Authentication authentication) throws IOException {
        var granted = (OAuth2AuthorizationCodeRequestAuthenticationToken) authentication;
        UriComponentsBuilder target = UriComponentsBuilder.fromUriString(granted.getRedirectUri())
                .queryParam("code", granted.getAuthorizationCode().getTokenValue());
        if (granted.getState() != null) {
            target.queryParam("state", UriUtils.encode(granted.getState(), StandardCharsets.UTF_8));
        }
        request.getSession().invalidate();
        response.sendRedirect(target.build(true).toUriString());
    }

    /** Codes and refresh tokens in PostgreSQL, so a restart does not sign everybody out. */
    @Bean
    OAuth2AuthorizationService authorizationService(JdbcOperations jdbc, JdbcClient jdbcClient,
            RegisteredClientRepository clients, AuditStore audit) {
        return new TheftDetectingAuthorizationService(
                new JdbcOAuth2AuthorizationService(jdbc, clients), jdbcClient, audit);
    }

    /**
     * Adds our claims to each access token. This also runs at every renewal, so a new role arrives
     * and a suspended user is stopped within 10 minutes.
     */
    @Bean
    OAuth2TokenCustomizer<JwtEncodingContext> accessTokenClaims(UserStore users) {
        return context -> {
            if (!OAuth2TokenType.ACCESS_TOKEN.equals(context.getTokenType())) {
                return;
            }
            context.getClaims().audience(new ArrayList<>(List.of(API_AUDIENCE)));
            // A service signs in as itself and has no roles, only scopes
            if (!AuthorizationGrantType.CLIENT_CREDENTIALS.equals(context.getAuthorizationGrantType())) {
                User user = users.find(UUID.fromString(context.getPrincipal().getName()))
                        .filter(User::active)
                        .orElseThrow(() -> new OAuth2AuthenticationException(OAuth2ErrorCodes.INVALID_GRANT));
                context.getClaims().claim("roles", new ArrayList<>(user.roles()));
            }
        };
    }

    /** The private key signs tokens. Everybody can read the public half at /oauth2/jwks. */
    @Bean
    JWKSource<SecurityContext> signingKeys(@Value("${devassess.signing-key}") Resource pem) throws Exception {
        RSAPrivateCrtKey privateKey;
        try (InputStream in = pem.getInputStream()) {
            privateKey = (RSAPrivateCrtKey) RsaKeyConverters.pkcs8().convert(in);
        }
        RSAPublicKey publicKey = (RSAPublicKey) KeyFactory.getInstance("RSA").generatePublic(
                new RSAPublicKeySpec(privateKey.getModulus(), privateKey.getPublicExponent()));
        return new ImmutableJWKSet<>(new JWKSet(rsaKey(publicKey, privateKey)));
    }

    private static RSAKey rsaKey(RSAPublicKey publicKey, RSAPrivateCrtKey privateKey) throws JOSEException {
        return new RSAKey.Builder(publicKey).privateKey(privateKey).keyIDFromThumbprint().build();
    }

    /** Checks tokens sent to our own API. An ID token has another audience, so it is refused. */
    @Bean
    JwtDecoder jwtDecoder(JWKSource<SecurityContext> keys, @Value("${devassess.issuer}") String issuer) {
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withJwkSource(keys).build();
        decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(
                JwtValidators.createDefaultWithIssuer(issuer),
                new JwtClaimValidator<List<String>>("aud", aud -> aud != null && aud.contains(API_AUDIENCE))));
        return decoder;
    }
}
