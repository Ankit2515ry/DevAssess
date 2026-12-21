package dev.devassess.assistant.config;

import dev.devassess.platform.events.Topics;
import java.time.Duration;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.common.config.TopicConfig;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;

/** The same settings as in the other services that write these topics. */
@Configuration
class TopicsConfig {

    @Bean
    NewTopic activityEvents() {
        return TopicBuilder.name(Topics.ACTIVITY_EVENTS).partitions(24)
                .config(TopicConfig.RETENTION_MS_CONFIG, String.valueOf(Duration.ofDays(3).toMillis())).build();
    }

    @Bean
    NewTopic auditEvents() {
        return TopicBuilder.name(Topics.AUDIT_EVENTS).partitions(3).build();
    }

    @Bean
    NewTopic userEvents() {
        return TopicBuilder.name(Topics.USER_EVENTS).partitions(6).build();
    }
}
