package dev.devassess.identity.infra.github;

import dev.devassess.identity.app.SignInService;
import dev.devassess.identity.domain.ProviderProfile;
import dev.devassess.identity.domain.User;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.oauth2.client.userinfo.DefaultOAuth2UserService;
import org.springframework.security.oauth2.client.userinfo.OAuth2UserRequest;
import org.springframework.security.oauth2.client.userinfo.OAuth2UserService;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.user.DefaultOAuth2User;
import org.springframework.security.oauth2.core.user.OAuth2User;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * Runs after GitHub confirmed who the person is. Reads the profile, finds our own user, and from
 * here on the signed-in name is our user id, not the GitHub one.
 */
@Component
public class GitHubUserService implements OAuth2UserService<OAuth2UserRequest, OAuth2User> {

    record Email(String email, boolean primary, boolean verified) {
    }

    private final OAuth2UserService<OAuth2UserRequest, OAuth2User> github = new DefaultOAuth2UserService();
    private final RestClient http;
    private final SignInService signIn;

    GitHubUserService(SignInService signIn) {
        this.signIn = signIn;
        JdkClientHttpRequestFactory requests = new JdkClientHttpRequestFactory();
        requests.setReadTimeout(Duration.ofSeconds(10));
        this.http = RestClient.builder().requestFactory(requests).build();
    }

    @Override
    public OAuth2User loadUser(OAuth2UserRequest request) {
        OAuth2User account = github.loadUser(request);
        String login = account.getAttribute("login");
        String name = account.getAttribute("name");
        User user = signIn.signIn(new ProviderProfile("github", String.valueOf((Object) account.getAttribute("id")),
                name == null || name.isBlank() ? login : name, verifiedEmail(request),
                account.getAttribute("avatar_url")));
        if (!user.active()) {
            throw new OAuth2AuthenticationException(new OAuth2Error("access_denied"), "This account is suspended");
        }
        return new DefaultOAuth2User(AuthorityUtils.createAuthorityList("ROLE_USER"),
                Map.of("sub", user.id().toString()), "sub");
    }

    /** The email in the GitHub profile may be unverified, so ask for the list of addresses. */
    private String verifiedEmail(OAuth2UserRequest request) {
        String uri = request.getClientRegistration().getProviderDetails().getUserInfoEndpoint().getUri() + "/emails";
        try {
            List<Email> emails = http.get().uri(uri)
                    .headers(h -> h.setBearerAuth(request.getAccessToken().getTokenValue()))
                    .retrieve().body(new ParameterizedTypeReference<>() { });
            return emails == null ? null : emails.stream()
                    .filter(e -> e.primary() && e.verified()).map(Email::email).findFirst().orElse(null);
        } catch (RestClientException e) {
            throw new OAuth2AuthenticationException(new OAuth2Error("server_error"), "GitHub emails not readable", e);
        }
    }
}
