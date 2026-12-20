package dev.devassess.preview;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * @param domain previews have the address {token}.{domain}. It must be another site than our page
 * @param appOrigin the address of our page
 * @param agentSecret shared with the node agents (ADR-025)
 * @param answerTimeout how long a program may take to begin its answer
 */
@ConfigurationProperties("devassess.preview")
record PreviewProperties(String domain, String appOrigin, String agentSecret,
        @DefaultValue("75s") Duration answerTimeout) {
}
