package dev.devassess.workspace.config;

import dev.devassess.platform.events.Topics;
import dev.devassess.platform.web.ApiSecurity;
import java.util.List;
import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.web.SecurityFilterChain;

@Configuration
class WorkspaceConfig {

    /** Node agents are not users or services with tokens. They send the shared secret (ADR-025). */
    @Bean
    @Order(1)
    SecurityFilterChain nodeAgents(HttpSecurity http, ApiSecurity apiSecurity,
            @Value("${devassess.agent-secret}") String secret) throws Exception {
        http.securityMatcher("/internal/v1/nodes/**");
        apiSecurity.applySharedSecret(http, secret);
        return http.build();
    }

    @Bean
    @Order(2)
    SecurityFilterChain api(HttpSecurity http, ApiSecurity apiSecurity) throws Exception {
        apiSecurity.apply(http, List.of());
        return http.build();
    }

    @Bean
    NewTopic sandboxEvents() {
        return TopicBuilder.name(Topics.SANDBOX_EVENTS).partitions(12).build();
    }

    @Bean
    NewTopic auditEvents() {
        return TopicBuilder.name(Topics.AUDIT_EVENTS).partitions(3).build();
    }
}
