package dev.devassess.gateway;

import io.micrometer.tracing.Span;
import io.micrometer.tracing.handler.TracingObservationHandler.TracingContext;
import java.net.ConnectException;
import java.net.UnknownHostException;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.webflux.error.ErrorWebExceptionHandler;
import org.springframework.core.annotation.Order;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.http.server.reactive.observation.ServerRequestObservationContext;
import org.springframework.security.oauth2.core.OAuth2AuthorizationException;
import org.springframework.security.oauth2.core.OAuth2ErrorCodes;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;
import tools.jackson.databind.json.JsonMapper;

/**
 * Errors of the gateway itself, as Problem Details. Errors that a service returns pass through
 * unchanged. web-starter cannot be used here: it is for Spring MVC, and the gateway is WebFlux.
 */
@Component
@Order(-2)   // before Spring Boot's own error handler, which is -1
class GatewayErrorHandler implements ErrorWebExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GatewayErrorHandler.class);

    private final JsonMapper json;

    GatewayErrorHandler(JsonMapper json) {
        this.json = json;
    }

    @Override
    public Mono<Void> handle(ServerWebExchange exchange, Throwable error) {
        ServerHttpResponse response = exchange.getResponse();
        if (response.isCommitted()) {
            return Mono.error(error);   // the answer has already started, too late to change it
        }
        HttpStatus status = statusOf(error);
        String path = exchange.getRequest().getPath().value();
        if (status == HttpStatus.INTERNAL_SERVER_ERROR) {
            log.error("Unexpected error for {}", path, error);
        } else if (status.is5xxServerError()) {
            log.warn("{} for {}: {}", status, path, error.toString());
        }

        Map<String, Object> problem = new LinkedHashMap<>();
        problem.put("type", "https://docs.devassess.example/errors/"
                + status.name().toLowerCase(Locale.ROOT).replace('_', '-'));
        problem.put("title", status.getReasonPhrase());
        problem.put("status", status.value());
        problem.put("detail", detailFor(status));
        problem.put("instance", path);
        problem.put("code", status.name());
        traceId(exchange).ifPresent(id -> problem.put("traceId", id));

        response.setStatusCode(status);
        response.getHeaders().setContentType(MediaType.APPLICATION_PROBLEM_JSON);
        DataBuffer body = response.bufferFactory().wrap(json.writeValueAsBytes(problem));
        return response.writeWith(Mono.just(body));
    }

    private static HttpStatus statusOf(Throwable error) {
        for (Throwable t = error; t != null; t = t.getCause()) {
            if (t instanceof ConnectException || t instanceof UnknownHostException) {
                return HttpStatus.SERVICE_UNAVAILABLE;   // registered, but nobody answers
            }
            if (t instanceof OAuth2AuthorizationException e
                    && OAuth2ErrorCodes.INVALID_GRANT.equals(e.getError().getErrorCode())) {
                return HttpStatus.UNAUTHORIZED;   // the sign-in is too old to be renewed
            }
            if (t instanceof ResponseStatusException known) {
                HttpStatus status = HttpStatus.resolve(known.getStatusCode().value());
                if (status != null) {
                    return status;   // includes 503 "no instance found" and 504 "timeout"
                }
            }
        }
        return HttpStatus.INTERNAL_SERVER_ERROR;
    }

    private static String detailFor(HttpStatus status) {
        return switch (status) {
            case UNAUTHORIZED -> "Please sign in.";
            case FORBIDDEN -> "You are not allowed to do this.";
            case NOT_FOUND -> "There is nothing at this address.";
            case TOO_MANY_REQUESTS -> "Too many requests. Please wait a moment and try again.";
            case SERVICE_UNAVAILABLE -> "The service is not available right now. Please try again soon.";
            case GATEWAY_TIMEOUT -> "The service took too long to answer.";
            default -> status.is5xxServerError()
                    ? "Something went wrong on our side. Please report the traceId."
                    : "The request could not be processed.";
        };
    }

    private static Optional<String> traceId(ServerWebExchange exchange) {
        return ServerRequestObservationContext.findCurrent(exchange.getAttributes())
                .map(context -> context.<TracingContext>get(TracingContext.class))
                .map(TracingContext::getSpan)
                .map(Span::context)
                .map(context -> context.traceId());
    }
}
