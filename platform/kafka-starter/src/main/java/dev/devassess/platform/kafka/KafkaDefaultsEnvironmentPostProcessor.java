package dev.devassess.platform.kafka;

import java.util.Map;
import org.springframework.boot.EnvironmentPostProcessor;
import org.springframework.boot.SpringApplication;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;

/** Default Kafka settings. They are added last, so a service can change each of them. */
class KafkaDefaultsEnvironmentPostProcessor implements EnvironmentPostProcessor {

    static final Map<String, Object> DEFAULTS = Map.ofEntries(
            Map.entry("spring.kafka.consumer.group-id", "${spring.application.name}"),
            // A new consumer group starts with the oldest event, so it misses nothing
            Map.entry("spring.kafka.consumer.auto-offset-reset", "earliest"),
            Map.entry("spring.kafka.consumer.properties.allow.auto.create.topics", "false"),
            // Notice new topics and partitions after 10 seconds instead of 5 minutes
            Map.entry("spring.kafka.consumer.properties.metadata.max.age.ms", "10000"),
            // The listener continues the trace that Outbox saved in headers. Do NOT enable
            // spring.kafka.template.observation-enabled here: OutboxRelay runs on a background
            // thread with no active span, so the template would overwrite the saved traceparent.
            Map.entry("spring.kafka.listener.observation-enabled", "true"),
            // If Kafka is down, fail after seconds. The outbox tries again.
            Map.entry("spring.kafka.producer.properties.max.block.ms", "5000"),
            Map.entry("spring.kafka.producer.properties.request.timeout.ms", "5000"),
            Map.entry("spring.kafka.producer.properties.delivery.timeout.ms", "10000"),
            Map.entry("spring.kafka.admin.operation-timeout", "5s"));

    @Override
    public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
        environment.getPropertySources().addLast(new MapPropertySource("devassessKafkaDefaults", DEFAULTS));
    }
}
