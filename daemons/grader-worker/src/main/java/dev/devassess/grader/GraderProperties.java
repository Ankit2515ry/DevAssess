package dev.devassess.grader;

import java.net.URI;
import java.nio.file.Path;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * @param host name of this computer in the results
 * @param slots how many jobs run at the same time
 * @param memoryMb for each container
 * @param runtime runsc (gVisor) or runc
 */
@ConfigurationProperties("devassess.grader")
public record GraderProperties(String host, @DefaultValue("1") int slots, @DefaultValue("3072") int memoryMb,
        @DefaultValue("runsc") String runtime, Path dataDir, @DefaultValue("dev") String version, S3 s3) {

    /** @param endpoint only for S3-compatible servers; null means AWS, with the role of the host */
    public record S3(URI endpoint, @DefaultValue("us-east-1") String region, String accessKey, String secretKey,
            String contentBucket, String hiddenBucket, String workspacesBucket, String artifactsBucket) {
    }
}
