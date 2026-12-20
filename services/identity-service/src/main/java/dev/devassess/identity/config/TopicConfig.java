package dev.devassess.identity.config;

import dev.devassess.platform.events.Topics;
import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;

/** The service that writes a topic also creates it. */
@Configuration
class TopicConfig {

    @Bean
    NewTopic userEvents() {
        return TopicBuilder.name(Topics.USER_EVENTS).partitions(6).build();
    }
}
