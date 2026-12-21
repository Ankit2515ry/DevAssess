package dev.devassess.platform.web;

import java.util.Map;
import org.springframework.boot.EnvironmentPostProcessor;
import org.springframework.boot.SpringApplication;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;

/**
 * Default settings for every service. They are added last, so any other source (application.yml,
 * Config Server, environment variables, command line) wins. This runs before logging starts, which
 * an ordinary configuration class could not do.
 */
class WebDefaultsEnvironmentPostProcessor implements EnvironmentPostProcessor {

    static final Map<String, Object> DEFAULTS = Map.of(
            // One JSON object per log line; set this to an empty value for plain text
            "logging.structured.format.console", "logstash",
            // Expose /actuator/health and /actuator/prometheus (only on management ports where separated)
            "management.endpoints.web.exposure.include", "health,prometheus",
            // Exact HTTP latency buckets for SLO burn-rate queries (design 08 §1.1)
            "management.metrics.distribution.slo.http.server.requests", "100ms,200ms,400ms,1s,2s",
            // Accept only tokens that were issued for our API
            "spring.security.oauth2.resourceserver.jwt.audiences", "devassess-api",
            "management.tracing.sampling.probability", "1.0",
            // Keep OTLP export off by default so services do not log errors when Tempo is not running.
            // management.tracing.export.enabled=false would also stop passing trace ids on.
            "management.tracing.export.otlp.enabled", "false",
            "management.otlp.metrics.export.enabled", "false",
            "management.logging.export.otlp.enabled", "false");

    @Override
    public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
        environment.getPropertySources().addLast(new MapPropertySource("devassessWebDefaults", DEFAULTS));
    }
}
