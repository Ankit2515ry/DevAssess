package dev.devassess.gateway;

import org.springframework.cloud.gateway.support.ServerWebExchangeUtils;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.core.OAuth2AuthorizationException;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

/**
 * Target of gateway circuit-breaker fallbacks (forward:/internal-fallback). Preserves client
 * sign-in failures (401) and gateway timeouts (504), and turns open/failing circuits into 503.
 * GatewayErrorHandler formats the thrown exception as Problem Details with traceId.
 */
@RestController
class FallbackController {

    @RequestMapping("/internal-fallback")
    Mono<Void> unavailable(ServerWebExchange exchange) {
        Throwable cause = exchange.getAttribute(ServerWebExchangeUtils.CIRCUITBREAKER_EXECUTION_EXCEPTION_ATTR);
        for (Throwable t = cause; t != null; t = t.getCause()) {
            if (t instanceof OAuth2AuthorizationException) {
                return Mono.error(t);
            }
            if (t instanceof ResponseStatusException rse && rse.getStatusCode().equals(HttpStatus.GATEWAY_TIMEOUT)) {
                return Mono.error(rse);
            }
        }
        return Mono.error(new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE));
    }
}
