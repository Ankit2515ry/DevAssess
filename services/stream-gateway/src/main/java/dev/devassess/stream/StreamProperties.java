package dev.devassess.stream;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * @param allowedOrigin the address of our page; browsers send the address of the page that connects
 * @param agentSecret shared with the node agents (ADR-025)
 * @param authTimeout how long a new connection may take to send its ticket
 * @param idleTimeout the browser sends a ping every 20 seconds; without any message, it is gone
 */
@ConfigurationProperties("devassess.stream")
record StreamProperties(String allowedOrigin, String agentSecret, @DefaultValue("5s") Duration authTimeout,
        @DefaultValue("60s") Duration idleTimeout) {
}
