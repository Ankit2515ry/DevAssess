package dev.devassess.assessment.config;

import dev.devassess.platform.events.Topics;
import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;

/** The service that writes a topic also creates it. */
@Configuration
class TopicConfig {

    @Bean
    NewTopic sessionEvents() {
        return TopicBuilder.name(Topics.SESSION_EVENTS).partitions(12).build();
    }

    @Bean
    NewTopic contestEvents() {
        return TopicBuilder.name(Topics.CONTEST_EVENTS).partitions(3).build();
    }

    /** Written by leaderboard-service. It may start later than this service, which listens to the topic. */
    @Bean
    NewTopic leaderboardEvents() {
        return TopicBuilder.name(Topics.LEADERBOARD_EVENTS).partitions(3).build();
    }

    @Bean
    NewTopic auditEvents() {
        return TopicBuilder.name(Topics.AUDIT_EVENTS).partitions(3).build();
    }
}
