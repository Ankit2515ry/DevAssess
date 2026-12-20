package dev.devassess.submission.config;

import dev.devassess.submission.infra.clients.AssessmentClient;
import dev.devassess.submission.infra.clients.ChallengeClient;
import dev.devassess.submission.infra.clients.WorkspaceClient;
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
@ImportHttpServices(group = "assessment-service", types = AssessmentClient.class)
@ImportHttpServices(group = "workspace-service", types = WorkspaceClient.class)
class ClientConfig {

    /** Always the token of this service, never one per user. */
    @Bean
    OAuth2RestClientHttpServiceGroupConfigurer serviceTokens(ClientRegistrationRepository registrations,
            OAuth2AuthorizedClientService clients) {
        var manager = new AuthorizedClientServiceOAuth2AuthorizedClientManager(registrations, clients);
        return OAuth2RestClientHttpServiceGroupConfigurer.from(request -> manager.authorize(
                OAuth2AuthorizeRequest.withClientRegistrationId(request.getClientRegistrationId())
                        .principal("submission-service").build()));
    }
}
