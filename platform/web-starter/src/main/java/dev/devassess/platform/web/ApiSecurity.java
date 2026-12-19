package dev.devassess.platform.web;

import jakarta.servlet.DispatcherType;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import org.springframework.core.convert.converter.Converter;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.GrantedAuthority;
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

    private final HandlerExceptionResolver errors;

    ApiSecurity(HandlerExceptionResolver errors) {
        this.errors = errors;
    }

    public void apply(HttpSecurity http, List<String> publicPaths) throws Exception {
        List<String> open = new ArrayList<>(publicPaths);
        open.add("/actuator/health/**");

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
                        .dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                        .requestMatchers(open.toArray(String[]::new)).permitAll()
                        .anyRequest().authenticated())
                .oauth2ResourceServer(server -> server
                        .jwt(jwt -> jwt.jwtAuthenticationConverter(authorities()))
                        .authenticationEntryPoint(notSignedIn)
                        .accessDeniedHandler(notAllowed))
                .exceptionHandling(handling -> handling
                        .authenticationEntryPoint(notSignedIn)
                        .accessDeniedHandler(notAllowed));
    }

    /** The claim roles: ["ADMIN"] becomes ROLE_ADMIN, and scope: "x" becomes SCOPE_x. */
    private static JwtAuthenticationConverter authorities() {
        JwtGrantedAuthoritiesConverter roles = new JwtGrantedAuthoritiesConverter();
        roles.setAuthoritiesClaimName("roles");
        roles.setAuthorityPrefix("ROLE_");
        JwtGrantedAuthoritiesConverter scopes = new JwtGrantedAuthoritiesConverter();
        Converter<Jwt, Collection<GrantedAuthority>> both =
                new DelegatingJwtGrantedAuthoritiesConverter(roles, scopes);
        JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(both);
        return converter;
    }
}
