package dev.devassess.submission.config;

import dev.devassess.platform.events.Topics;
import dev.devassess.submission.infra.redis.SubmissionStreams;
import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.listener.PatternTopic;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;
import org.springframework.kafka.config.TopicBuilder;

@Configuration
class MessagingConfig {

    /** The service that writes a topic also creates it. */
    @Bean
    NewTopic gradingJobs() {
        return TopicBuilder.name(Topics.GRADING_JOBS).partitions(12).build();
    }

    @Bean
    NewTopic submissionEvents() {
        return TopicBuilder.name(Topics.SUBMISSION_EVENTS).partitions(12).build();
    }

    /** identity-service stores these. Several services write them, and each of them may be the first. */
    @Bean
    NewTopic auditEvents() {
        return TopicBuilder.name(Topics.AUDIT_EVENTS).partitions(3).build();
    }

    /** Any instance can process a result, and any instance can hold the connection of the browser. */
    @Bean
    RedisMessageListenerContainer submissionChanges(RedisConnectionFactory connections, SubmissionStreams streams) {
        var container = new RedisMessageListenerContainer();
        container.setConnectionFactory(connections);
        container.addMessageListener(streams, new PatternTopic(SubmissionStreams.CHANNEL + "*"));
        return container;
    }
}
