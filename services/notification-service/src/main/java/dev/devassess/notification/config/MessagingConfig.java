package dev.devassess.notification.config;

import dev.devassess.notification.infra.redis.NotificationStreams;
import dev.devassess.platform.events.Topics;
import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.listener.PatternTopic;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;
import org.springframework.kafka.config.TopicBuilder;

@Configuration
class MessagingConfig {

    /** Any service can write commands, so the reader of this topic creates it. */
    @Bean
    NewTopic notificationCommands() {
        return TopicBuilder.name(Topics.NOTIFICATION_COMMANDS).partitions(6).build();
    }

    /** Any instance can process an event, and any instance can hold the connection of the browser. */
    @Bean
    RedisMessageListenerContainer notificationChanges(RedisConnectionFactory connections,
            NotificationStreams streams) {
        var container = new RedisMessageListenerContainer();
        container.setConnectionFactory(connections);
        container.addMessageListener(streams, new PatternTopic(NotificationStreams.CHANNEL + "*"));
        return container;
    }
}
