package dev.devassess.grader;

import dev.devassess.grading.engine.Containers;
import dev.devassess.grading.engine.GradingEngine;
import dev.devassess.platform.events.Topics;
import java.util.HashMap;
import java.util.List;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.ShareKafkaListenerContainerFactory;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.ConsumerFactory;
import org.springframework.kafka.core.DefaultShareConsumerFactory;
import org.springframework.kafka.core.ShareConsumerFactory;
import org.springframework.kafka.listener.ContainerProperties.ShareAckMode;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;

@Configuration
class GraderConfig {

    private static final Logger log = LoggerFactory.getLogger(GraderConfig.class);

    @Bean
    Containers containers(GraderProperties grader) {
        if (!"runsc".equals(grader.runtime())) {
            log.warn("Grading uses {} and is NOT isolated safely. Run only your own code.", grader.runtime());
        }
        return new Containers(grader.runtime());
    }

    @Bean
    GradingEngine gradingEngine(Containers containers) {
        return new GradingEngine(containers);
    }

    @Bean
    NewTopic gradingResults() {
        return TopicBuilder.name(Topics.GRADING_RESULTS).partitions(12).build();
    }

    /**
     * A share group is a queue (design 04 §11): every job is locked for one grader and confirmed on
     * its own. If a grader dies, the lock ends after 30 seconds and another grader gets the job.
     */
    @Bean
    ShareConsumerFactory<String, String> gradingConsumers(ConsumerFactory<?, ?> ordinary) {
        var settings = new HashMap<>(ordinary.getConfigurationProperties());   // with the address of Kafka
        // Settings of ordinary groups, which a share consumer refuses
        settings.keySet().removeAll(List.of("auto.offset.reset", "enable.auto.commit", "group.instance.id",
                "isolation.level", "partition.assignment.strategy", "interceptor.classes", "session.timeout.ms",
                "heartbeat.interval.ms", "group.protocol", "group.remote.assignor"));
        settings.put("max.poll.records", 1);   // a grader must not lock jobs that it cannot start yet
        settings.put("share.acquire.mode", "record_limit");
        return new DefaultShareConsumerFactory<>(settings, StringDeserializer::new, StringDeserializer::new);
    }

    @Bean
    ShareKafkaListenerContainerFactory<String, String> gradingJobs(ShareConsumerFactory<String, String> consumers,
            GraderProperties grader) {
        var factory = new ShareKafkaListenerContainerFactory<>(consumers);
        factory.setConcurrency(grader.slots());
        // The container confirms each job. Only in this mode can it also renew the lock of a long job.
        factory.getContainerProperties().setShareAckMode(ShareAckMode.EXPLICIT);
        factory.getContainerProperties().setShareAutoRenewLocks(true);
        factory.setShareConsumerRecordRecoverer(GradingJobListener::afterError);
        return factory;
    }

    @Bean
    S3Client s3(GraderProperties grader) {
        GraderProperties.S3 s3 = grader.s3();
        var builder = S3Client.builder().region(Region.of(s3.region()));
        if (s3.endpoint() != null) {
            builder.endpointOverride(s3.endpoint()).forcePathStyle(true)
                    .credentialsProvider(StaticCredentialsProvider.create(
                            AwsBasicCredentials.create(s3.accessKey(), s3.secretKey())));
        }
        return builder.build();
    }
}
