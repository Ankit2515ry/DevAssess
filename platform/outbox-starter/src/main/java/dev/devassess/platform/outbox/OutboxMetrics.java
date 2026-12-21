package dev.devassess.platform.outbox;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.concurrent.atomic.AtomicLong;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;

/**
 * Exposes rj_outbox_pending and rj_outbox_oldest_age_seconds for every service that uses the outbox
 * (design 08 §2). Values refresh cheaply every 10 s instead of querying on every Prometheus scrape.
 */
class OutboxMetrics {

    private static final Logger log = LoggerFactory.getLogger(OutboxMetrics.class);

    private record Stats(long pending, double oldestAgeSeconds) {
    }

    private final JdbcClient jdbc;
    private final AtomicLong pending = new AtomicLong();
    private final AtomicLong oldestAgeSeconds = new AtomicLong();

    OutboxMetrics(JdbcClient jdbc, MeterRegistry registry, String service) {
        this.jdbc = jdbc;
        Gauge.builder("rj.outbox.pending", pending, AtomicLong::get)
                .tag("service", service)
                .description("Unpublished rows waiting in the outbox")
                .register(registry);
        Gauge.builder("rj.outbox.oldest.age.seconds", oldestAgeSeconds, AtomicLong::get)
                .tag("service", service)
                .description("Age in seconds of the oldest unpublished outbox row")
                .register(registry);
    }

    @Scheduled(fixedDelay = 10_000)
    void refresh() {
        try {
            Stats stats = jdbc.sql("""
                    SELECT count(*) AS pending,
                           coalesce(extract(epoch FROM now() - min(created_at)), 0) AS oldest_age_seconds
                    FROM outbox WHERE published_at IS NULL
                    """).query(Stats.class).single();
            pending.set(stats.pending());
            oldestAgeSeconds.set(Math.max(0L, Math.round(stats.oldestAgeSeconds())));
        } catch (RuntimeException e) {
            log.debug("Could not refresh outbox metrics: {}", e.toString());
        }
    }
}
