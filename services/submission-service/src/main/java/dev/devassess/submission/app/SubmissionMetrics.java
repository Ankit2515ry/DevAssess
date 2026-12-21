package dev.devassess.submission.app;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.concurrent.atomic.AtomicLong;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Grading queue, stuck saga, and integrity-failure metrics for Prometheus (design 08 §2). */
@Component
class SubmissionMetrics {

    private static final Logger log = LoggerFactory.getLogger(SubmissionMetrics.class);

    private record Stats(long queued, long stuck) {
    }

    private final JdbcClient jdbc;
    private final AtomicLong queued = new AtomicLong();
    private final AtomicLong stuck = new AtomicLong();

    SubmissionMetrics(JdbcClient jdbc, MeterRegistry registry) {
        this.jdbc = jdbc;
        Gauge.builder("rj.grading.queued", queued, AtomicLong::get)
                .description("Submissions waiting for or currently running in grading")
                .register(registry);
        Gauge.builder("rj.saga.stuck", stuck, AtomicLong::get)
                .description("Unfinished submissions older than 15 minutes")
                .register(registry);
    }

    @Scheduled(fixedDelay = 10_000)
    void refresh() {
        try {
            Stats stats = jdbc.sql("""
                    SELECT count(*) FILTER (WHERE status IN ('QUEUED','RUNNING')) AS queued,
                           count(*) FILTER (WHERE status IN ('SNAPSHOTTING','QUEUED','RUNNING')
                                            AND submitted_at < now() - interval '15 minutes') AS stuck
                    FROM submissions
                    """).query(Stats.class).single();
            queued.set(stats.queued());
            stuck.set(stats.stuck());
        } catch (RuntimeException e) {
            log.debug("Could not refresh submission metrics: {}", e.toString());
        }
    }
}
