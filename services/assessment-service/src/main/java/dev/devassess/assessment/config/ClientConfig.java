package dev.devassess.assessment.config;

import dev.devassess.assessment.infra.clients.ChallengeClient;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.oauth2.client.AuthorizedClientServiceOAuth2AuthorizedClientManager;
import org.springframework.security.oauth2.client.OAuth2AuthorizeRequest;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientService;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.web.client.support.OAuth2RestClientHttpServiceGroupConfigurer;
import org.springframework.web.service.registry.ImportHttpServices;

/** Calls to other services (design 02 §7.2). The group name is the name in Eureka. */
@Configuration
@ImportHttpServices(group = "challenge-service", types = ChallengeClient.class)
class ClientConfig {

    @Bean
    OAuth2RestClientHttpServiceGroupConfigurer serviceTokens(ClientRegistrationRepository registrations,
            OAuth2AuthorizedClientService clients) {
        var manager = new AuthorizedClientServiceOAuth2AuthorizedClientManager(registrations, clients);
        // Always use the name of this service. By default, Spring would fetch and keep one token
        // for each user who makes a request.
        return OAuth2RestClientHttpServiceGroupConfigurer.from(request -> manager.authorize(
                OAuth2AuthorizeRequest.withClientRegistrationId(request.getClientRegistrationId())
                        .principal("assessment-service").build()));
    }
}
