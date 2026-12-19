package dev.devassess.challenge.infra.storage;

import java.net.URI;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** @param endpoint only for S3-compatible servers; null means AWS, with the role of the host */
@ConfigurationProperties("devassess.content")
public record ContentProperties(@DefaultValue("devassess-dev-content") String bucket,
        @DefaultValue("us-east-1") String region, URI endpoint, String accessKey, String secretKey) {
}
