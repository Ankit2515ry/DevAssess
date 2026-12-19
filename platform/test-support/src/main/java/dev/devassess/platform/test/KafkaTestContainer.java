package dev.devassess.platform.test;

import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.testcontainers.kafka.KafkaContainer;

/** A real Kafka for tests. A test class implements this interface to use it. */
public interface KafkaTestContainer {

    @ServiceConnection
    KafkaContainer KAFKA = start();

    private static KafkaContainer start() {
        KafkaContainer kafka = new KafkaContainer("apache/kafka:4.4.0");
        kafka.start();
        return kafka;
    }
}
