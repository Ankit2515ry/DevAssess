package dev.devassess.agent;

import java.net.URI;
import java.nio.file.Path;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * @param url where workspace-service reaches this agent
 * @param capacityMb memory that sandboxes on this host may reserve together
 * @param runtime the container runtime: runsc (gVisor) or runc
 */
@ConfigurationProperties("devassess.agent")
public record AgentProperties(String nodeId, String zone, URI url, URI workspaceService, String secret,
        Path dataDir, int capacityMb, String runtime, String network,
        @DefaultValue("5s") Duration heartbeatInterval, S3 s3) {

    /** @param endpoint only for S3-compatible servers; null means AWS, with the role of the host */
    public record S3(URI endpoint, String region, String accessKey, String secretKey, String contentBucket,
            String workspacesBucket) {
    }
}
