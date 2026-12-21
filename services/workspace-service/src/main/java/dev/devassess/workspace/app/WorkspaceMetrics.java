package dev.devassess.workspace.app;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Warm-pool and node-capacity metrics for Prometheus (design 08 §2). */
@Component
class WorkspaceMetrics {

    private static final Logger log = LoggerFactory.getLogger(WorkspaceMetrics.class);

    private record PoolCount(String stackProfile, long count) {
    }

    private final JdbcClient jdbc;
    private final MeterRegistry registry;
    private final Map<String, AtomicLong> warmPools = new ConcurrentHashMap<>();
    private final AtomicReference<Double> maxReservedRatio = new AtomicReference<>(0.0);

    WorkspaceMetrics(JdbcClient jdbc, MeterRegistry registry) {
        this.jdbc = jdbc;
        this.registry = registry;
        Gauge.builder("rj.node.reserved.ratio", maxReservedRatio, AtomicReference::get)
                .description("Highest memory reservation ratio across active sandbox nodes")
                .register(registry);
    }

    @Scheduled(fixedDelay = 10_000)
    void refresh() {
        try {
            warmPools.values().forEach(v -> v.set(0));
            List<PoolCount> pools = jdbc.sql("""
                    SELECT p.stack_profile,
                           count(s.id) FILTER (WHERE s.session_id IS NULL AND s.state = 'WARM') AS count
                    FROM warm_pools p LEFT JOIN sandboxes s ON s.stack_profile = p.stack_profile
                    GROUP BY p.stack_profile
                    """).query(PoolCount.class).list();
            for (PoolCount pool : pools) {
                warmPools.computeIfAbsent(pool.stackProfile(), profile -> {
                    AtomicLong value = new AtomicLong();
                    Gauge.builder("rj.warm.pool.available", value, AtomicLong::get)
                            .tag("profile", profile)
                            .description("Available warm sandboxes per stack profile")
                            .register(registry);
                    return value;
                }).set(pool.count());
            }
            Double ratio = jdbc.sql("""
                    SELECT coalesce(max(cast(reserved_mb AS double precision) / nullif(capacity_mb, 0)), 0.0)
                    FROM nodes WHERE state = 'ACTIVE'
                    """).query(Double.class).single();
            maxReservedRatio.set(ratio == null ? 0.0 : ratio);
        } catch (RuntimeException e) {
            log.debug("Could not refresh workspace metrics: {}", e.toString());
        }
    }
}
