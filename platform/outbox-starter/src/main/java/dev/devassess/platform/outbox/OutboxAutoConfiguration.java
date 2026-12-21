package dev.devassess.platform.outbox;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.tracing.Tracer;
import io.micrometer.tracing.propagation.Propagator;
import net.javacrumbs.shedlock.core.DefaultLockingTaskExecutor;
import net.javacrumbs.shedlock.core.LockProvider;
import net.javacrumbs.shedlock.provider.jdbctemplate.JdbcTemplateLockProvider;
import net.javacrumbs.shedlock.spring.annotation.EnableSchedulerLock;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.kafka.core.KafkaOperations;
import org.springframework.scheduling.annotation.EnableScheduling;
import tools.jackson.databind.json.JsonMapper;

/** The service needs the tables outbox, processed_events and shedlock (design 05 §1). */
@AutoConfiguration(afterName = {
        "org.springframework.boot.kafka.autoconfigure.KafkaAutoConfiguration",
        "org.springframework.boot.jdbc.autoconfigure.JdbcClientAutoConfiguration",
        "org.springframework.boot.micrometer.metrics.autoconfigure.MetricsAutoConfiguration"})
@EnableScheduling
@EnableSchedulerLock(defaultLockAtMostFor = "PT1M")
class OutboxAutoConfiguration {

    @Bean
    LockProvider lockProvider(JdbcTemplate jdbc) {
        return new JdbcTemplateLockProvider(JdbcTemplateLockProvider.Configuration.builder()
                .withJdbcTemplate(jdbc).usingDbTime().build());
    }

    @Bean
    Outbox outbox(JdbcClient jdbc, JsonMapper json, ObjectProvider<Tracer> tracer,
            ObjectProvider<Propagator> propagator, @Value("${spring.application.name}") String service) {
        return new Outbox(jdbc, json, tracer.getIfAvailable(), propagator.getIfAvailable(), service);
    }

    @Bean
    OutboxRelay outboxRelay(JdbcClient jdbc, KafkaOperations<String, String> kafka, LockProvider locks,
            JsonMapper json) {
        return new OutboxRelay(jdbc, kafka, new DefaultLockingTaskExecutor(locks), json);
    }

    @Bean
    @ConditionalOnBean(MeterRegistry.class)
    OutboxMetrics outboxMetrics(JdbcClient jdbc, MeterRegistry registry,
            @Value("${spring.application.name}") String service) {
        return new OutboxMetrics(jdbc, registry, service);
    }

    @Bean
    ProcessedEvents processedEvents(JdbcClient jdbc, @Value("${spring.application.name}") String service) {
        return new ProcessedEvents(jdbc, service);
    }
}
