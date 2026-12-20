package dev.devassess.leaderboard.config;

import dev.devassess.platform.events.Topics;
import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;

/** The service that writes a topic also creates it. */
@Configuration
class TopicConfig {

    @Bean
    NewTopic leaderboardEvents() {
        return TopicBuilder.name(Topics.LEADERBOARD_EVENTS).partitions(3).build();
    }

    @Bean
    NewTopic notificationCommands() {
        return TopicBuilder.name(Topics.NOTIFICATION_COMMANDS).partitions(6).build();
    }
}
