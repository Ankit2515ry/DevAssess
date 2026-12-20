package dev.devassess.grader;

import dev.devassess.grading.engine.Containers;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import org.apache.kafka.clients.admin.AdminClient;
import org.apache.kafka.clients.admin.AlterConfigOp;
import org.apache.kafka.clients.admin.ConfigEntry;
import org.apache.kafka.common.config.ConfigResource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.config.KafkaListenerEndpointRegistry;
import org.springframework.kafka.core.KafkaAdmin;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Prepares the queue and then starts the listener. By default, a new share group skips everything
 * that was sent before its first consumer came. For us, that would be lost submissions.
 */
@Component
class ShareGroup {

    private static final Logger log = LoggerFactory.getLogger(ShareGroup.class);

    private final KafkaAdmin kafka;
    private final KafkaListenerEndpointRegistry listeners;
    private final Containers containers;
    private boolean ready;

    ShareGroup(KafkaAdmin kafka, KafkaListenerEndpointRegistry listeners, Containers containers) {
        this.kafka = kafka;
        this.listeners = listeners;
        this.containers = containers;
    }

    /** Repeated until it works once, because Kafka or Docker may start later than this program. */
    @Scheduled(fixedDelay = 5_000)
    void start() {
        if (ready) {
            return;
        }
        var group = new ConfigResource(ConfigResource.Type.GROUP, GradingJobListener.GROUP);
        var earliest = new AlterConfigOp(new ConfigEntry("share.auto.offset.reset", "earliest"),
                AlterConfigOp.OpType.SET);
        try (AdminClient admin = AdminClient.create(kafka.getConfigurationProperties())) {
            admin.incrementalAlterConfigs(Map.of(group, List.of(earliest))).all().get(10, TimeUnit.SECONDS);
            containers.removeLeftovers();
            listeners.getListenerContainer(GradingJobListener.ID).start();
            ready = true;
            log.info("Waiting for grading jobs");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (Exception e) {
            log.warn("Not ready for grading jobs yet: {}", e.toString());
        }
    }
}
