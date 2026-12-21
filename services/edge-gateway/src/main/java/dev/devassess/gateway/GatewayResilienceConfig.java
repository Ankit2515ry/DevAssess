package dev.devassess.gateway;

import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import io.github.resilience4j.timelimiter.TimeLimiterConfig;
import java.net.InetSocketAddress;
import java.time.Duration;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.circuitbreaker.resilience4j.ReactiveResilience4JCircuitBreakerFactory;
import org.springframework.cloud.circuitbreaker.resilience4j.Resilience4JConfigBuilder;
import org.springframework.cloud.client.circuitbreaker.Customizer;
import org.springframework.cloud.gateway.filter.ratelimit.KeyResolver;
import org.springframework.cloud.gateway.filter.ratelimit.RedisRateLimiter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.core.OAuth2AuthorizationException;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.server.WebFilter;
import reactor.core.publisher.Mono;

/**
 * Circuit breakers and Valkey-backed rate limits for edge-gateway (design 02 §7.3, 06 §5).
 */
@Configuration
class GatewayResilienceConfig {

    private static final Logger log = LoggerFactory.getLogger(GatewayResilienceConfig.class);
    private static final Set<String> STREAMING_ROUTES = Set.of(
            "ai-ask", "ai-assistant-service", "submission-events", "notification-stream");
    private static final Set<String> SUBMISSION_ROUTES = Set.of("submission-create", "submission-service");

    /** Keys rate limits by signed-in user id, falling back to client IP when unauthenticated. */
    @Bean
    @Primary
    KeyResolver userOrIpKeyResolver() {
        return exchange -> exchange.getPrincipal()
                .map(principal -> "user:" + principal.getName())
                .switchIfEmpty(Mono.fromSupplier(() -> "ip:" + clientIp(exchange.getRequest().getRemoteAddress())));
    }

    /** General API: 20 req/s, burst 40. */
    @Bean
    @Primary
    RedisRateLimiter generalRateLimiter(
            @Value("${devassess.rate-limit.general.replenish:20}") int replenish,
            @Value("${devassess.rate-limit.general.burst:40}") int burst) {
        return new RedisRateLimiter(replenish, burst, 1);
    }

    /** Creating submissions: 6 per minute (1 token/s, 10 tokens per request, burst 60 = 6 calls). */
    @Bean
    RedisRateLimiter submissionRateLimiter(
            @Value("${devassess.rate-limit.submission.replenish:1}") int replenish,
            @Value("${devassess.rate-limit.submission.burst:60}") int burst,
            @Value("${devassess.rate-limit.submission.cost:10}") int cost) {
        return new RedisRateLimiter(replenish, burst, cost);
    }

    /** Asking the AI tutor: 10 per minute (1 token/s, 6 tokens per request, burst 60 = 10 calls). */
    @Bean
    RedisRateLimiter aiRateLimiter(
            @Value("${devassess.rate-limit.ai.replenish:1}") int replenish,
            @Value("${devassess.rate-limit.ai.burst:60}") int burst,
            @Value("${devassess.rate-limit.ai.cost:6}") int cost) {
        return new RedisRateLimiter(replenish, burst, cost);
    }

    /** Activity recording batches: 1 per 2 seconds (1 token/s, 2 tokens per request, burst 4 = 2 calls). */
    @Bean
    RedisRateLimiter activityRateLimiter(
            @Value("${devassess.rate-limit.activity.replenish:1}") int replenish,
            @Value("${devassess.rate-limit.activity.burst:4}") int burst,
            @Value("${devassess.rate-limit.activity.cost:2}") int cost) {
        return new RedisRateLimiter(replenish, burst, cost);
    }

    /**
     * Per-route circuit breakers. TimeLimiter stays above the gateway's HTTP response timeout so
     * normal slow calls and long SSE streams are not cut off early.
     */
    @Bean
    Customizer<ReactiveResilience4JCircuitBreakerFactory> circuitBreakerCustomizer() {
        CircuitBreakerConfig breaker = CircuitBreakerConfig.custom()
                .slidingWindowSize(10)
                .minimumNumberOfCalls(5)
                .failureRateThreshold(50.0f)
                .waitDurationInOpenState(Duration.ofSeconds(10))
                .permittedNumberOfCallsInHalfOpenState(2)
                // An expired user sign-in is a client problem, not a broken backend service.
                .ignoreException(error -> hasCause(error, OAuth2AuthorizationException.class))
                .build();
        TimeLimiterConfig defaultTimeout = TimeLimiterConfig.custom()
                .timeoutDuration(Duration.ofSeconds(12))
                .build();
        TimeLimiterConfig submissionTimeout = TimeLimiterConfig.custom()
                .timeoutDuration(Duration.ofSeconds(95))
                .build();
        TimeLimiterConfig streamingTimeout = TimeLimiterConfig.custom()
                .timeoutDuration(Duration.ofHours(1))
                .build();

        return factory -> {
            factory.configureDefault(id -> new Resilience4JConfigBuilder(id)
                    .circuitBreakerConfig(breaker)
                    .timeLimiterConfig(defaultTimeout)
                    .build());
            for (String id : SUBMISSION_ROUTES) {
                factory.configure(builder -> builder
                        .circuitBreakerConfig(breaker)
                        .timeLimiterConfig(submissionTimeout), id);
            }
            for (String id : STREAMING_ROUTES) {
                factory.configure(builder -> builder
                        .circuitBreakerConfig(breaker)
                        .timeLimiterConfig(streamingTimeout), id);
            }
        };
    }

    /**
     * Simple per-IP fixed-window limit for sign-in routes, which run in Spring Security before
     * gateway route filters. Fails open if Valkey is temporarily unavailable.
     */
    @Bean
    @Order(Ordered.HIGHEST_PRECEDENCE)
    WebFilter signInRateLimit(ReactiveStringRedisTemplate redis,
            @Value("${devassess.rate-limit.sign-in-per-minute:30}") long limit) {
        return (exchange, chain) -> {
            String path = exchange.getRequest().getPath().value();
            if (!path.startsWith("/oauth2/authorization/") && !path.startsWith("/login/oauth2/")) {
                return chain.filter(exchange);
            }
            String key = "rl:signin:" + clientIp(exchange.getRequest().getRemoteAddress());
            return redis.opsForValue().increment(key)
                    .flatMap(count -> count == 1
                            ? redis.expire(key, Duration.ofMinutes(1)).thenReturn(count)
                            : Mono.just(count))
                    .onErrorResume(error -> {
                        log.warn("Sign-in rate limit unavailable: {}", error.toString());
                        return Mono.just(0L);
                    })
                    .flatMap(count -> count > limit
                            ? Mono.error(new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS))
                            : chain.filter(exchange));
        };
    }

    private static boolean hasCause(Throwable error, Class<? extends Throwable> type) {
        for (Throwable t = error; t != null; t = t.getCause()) {
            if (type.isInstance(t)) {
                return true;
            }
        }
        return false;
    }

    private static String clientIp(InetSocketAddress address) {
        return address == null || address.getAddress() == null ? "unknown" : address.getAddress().getHostAddress();
    }
}
