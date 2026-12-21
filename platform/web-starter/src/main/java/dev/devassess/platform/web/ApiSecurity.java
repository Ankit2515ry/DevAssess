package dev.devassess.platform.web;

import jakarta.servlet.DispatcherType;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import org.springframework.core.convert.converter.Converter;
import org.springframework.http.HttpHeaders;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.DelegatingJwtGrantedAuthoritiesConverter;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.authentication.JwtGrantedAuthoritiesConverter;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.web.servlet.HandlerExceptionResolver;

/**
 * The security rules of every DevAssess API: each request needs a valid token from
 * identity-service, except on the public paths.
 */
public class ApiSecurity {

    private static final String USER = "USER";
    private static final String SERVICE = "SERVICE";

    private final HandlerExceptionResolver errors;

    ApiSecurity(HandlerExceptionResolver errors) {
        this.errors = errors;
    }

    public void apply(HttpSecurity http, List<String> publicPaths) throws Exception {
        List<String> open = new ArrayList<>(publicPaths);
        open.add("/actuator/health/**");
        open.add("/actuator/prometheus");

        // Security runs before the controllers. Passing its errors to the resolver gives them the
        // same Problem Details format, from ProblemDetailsHandler.
        AuthenticationEntryPoint notSignedIn = (request, response, ex) ->
                errors.resolveException(request, response, null, ex);
        AccessDeniedHandler notAllowed = (request, response, ex) ->
                errors.resolveException(request, response, null, ex);

        http
                // The token comes with every request: no server session, and no cookie that another
                // website could misuse, so CSRF protection is not needed here. The gateway has it.
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .csrf(csrf -> csrf.disable())
                .authorizeHttpRequests(requests -> requests
                        // ASYNC: the end of a long answer (SSE) whose request was already checked
                        .dispatcherTypeMatchers(DispatcherType.ERROR, DispatcherType.ASYNC).permitAll()
                        .requestMatchers(open.toArray(String[]::new)).permitAll()
                        .requestMatchers("/api/**").hasAuthority(USER)
                        .requestMatchers("/internal/**").hasAuthority(SERVICE)   // plus a scope per method
                        .anyRequest().authenticated())
                .oauth2ResourceServer(server -> server
                        .jwt(jwt -> jwt.jwtAuthenticationConverter(authorities()))
                        .authenticationEntryPoint(notSignedIn)
                        .accessDeniedHandler(notAllowed))
                .exceptionHandling(handling -> handling
                        .authenticationEntryPoint(notSignedIn)
                        .accessDeniedHandler(notAllowed));
    }

    /**
     * For the API between workspace-service and the node agents (ADR-025): the caller sends a
     * shared secret. On AWS, certificates replace it.
     */
    public void applySharedSecret(HttpSecurity http, String secret) throws Exception {
        if (secret.length() < 16) {
            throw new IllegalArgumentException("The shared secret needs at least 16 characters");
        }
        byte[] expected = ("Bearer " + secret).getBytes(StandardCharsets.UTF_8);
        AuthenticationEntryPoint wrongSecret = (request, response, ex) ->
                errors.resolveException(request, response, null, ex);
        http
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .csrf(csrf -> csrf.disable())
                .authorizeHttpRequests(requests -> requests
                        .dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                        .requestMatchers("/actuator/health/**", "/actuator/prometheus").permitAll()
                        .anyRequest().access((authentication, context) -> {
                            String sent = context.getRequest().getHeader(HttpHeaders.AUTHORIZATION);
                            // isEqual takes the same time for every wrong value, so the time says nothing
                            return new AuthorizationDecision(sent != null && MessageDigest.isEqual(
                                    expected, sent.getBytes(StandardCharsets.UTF_8)));
                        }))
                .exceptionHandling(handling -> handling.authenticationEntryPoint(wrongSecret));
    }

    /**
     * The claim roles: ["ADMIN"] becomes ROLE_ADMIN, and scope: "x" becomes SCOPE_x. Only tokens of
     * people have the claim roles, so it also tells users and services apart.
     */
    private static JwtAuthenticationConverter authorities() {
        JwtGrantedAuthoritiesConverter roles = new JwtGrantedAuthoritiesConverter();
        roles.setAuthoritiesClaimName("roles");
        roles.setAuthorityPrefix("ROLE_");
        JwtGrantedAuthoritiesConverter scopes = new JwtGrantedAuthoritiesConverter();
        Converter<Jwt, Collection<GrantedAuthority>> caller = jwt ->
                List.of(new SimpleGrantedAuthority(jwt.hasClaim("roles") ? USER : SERVICE));
        JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(
                new DelegatingJwtGrantedAuthoritiesConverter(caller, roles, scopes));
        return converter;
    }
}
