package dev.devassess.submission.infra.storage;

import java.net.URI;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** @param endpoint only for S3-compatible servers; null means AWS, with the role of the host */
@ConfigurationProperties("devassess.storage")
public record StorageProperties(@DefaultValue("devassess-dev-content") String contentBucket,
        @DefaultValue("devassess-dev-workspaces") String workspacesBucket, @DefaultValue("us-east-1") String region,
        URI endpoint, String accessKey, String secretKey) {
}
