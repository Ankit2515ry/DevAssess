package dev.devassess.assessment.app;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Bounded-label session metrics for Prometheus (design 08 §2). */
@Component
class AssessmentMetrics {

    private static final Logger log = LoggerFactory.getLogger(AssessmentMetrics.class);
    private static final List<String> MODES = List.of("PRACTICE", "TIMED", "CONTEST", "ASSESSMENT");

    private record ModeCount(String mode, long count) {
    }

    private final JdbcClient jdbc;
    private final Map<String, AtomicLong> active = new ConcurrentHashMap<>();

    AssessmentMetrics(JdbcClient jdbc, MeterRegistry registry) {
        this.jdbc = jdbc;
        for (String mode : MODES) {
            AtomicLong value = new AtomicLong();
            active.put(mode, value);
            Gauge.builder("rj.sessions.active", value, AtomicLong::get)
                    .tag("mode", mode)
                    .description("Sessions currently in ACTIVE or SUBMITTING state")
                    .register(registry);
        }
    }

    @Scheduled(fixedDelay = 10_000)
    void refresh() {
        try {
            active.values().forEach(v -> v.set(0));
            List<ModeCount> rows = jdbc.sql("""
                    SELECT mode, count(*) AS count FROM sessions
                    WHERE status IN ('ACTIVE','SUBMITTING') GROUP BY mode
                    """).query(ModeCount.class).list();
            for (ModeCount row : rows) {
                AtomicLong gauge = active.get(row.mode());
                if (gauge != null) {
                    gauge.set(row.count());
                }
            }
        } catch (RuntimeException e) {
            log.debug("Could not refresh session metrics: {}", e.toString());
        }
    }
}
