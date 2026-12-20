package dev.devassess.agent;

import com.github.dockerjava.api.DockerClient;
import com.github.dockerjava.core.DefaultDockerClientConfig;
import com.github.dockerjava.core.DockerClientImpl;
import com.github.dockerjava.zerodep.ZerodepDockerHttpClient;
import dev.devassess.platform.web.ApiSecurity;
import java.io.IOException;
import java.time.Duration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.web.SecurityFilterChain;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;

@Configuration
class AgentConfig {

    @Bean
    SecurityFilterChain security(HttpSecurity http, ApiSecurity apiSecurity, AgentProperties agent) throws Exception {
        apiSecurity.applySharedSecret(http, agent.secret());
        // Answers of candidates' programs pass through here. Only their own headers belong to them;
        // preview-proxy adds ours.
        http.headers(headers -> headers.disable());
        return http.build();
    }

    @Bean(destroyMethod = "close")
    @Primary
    DockerClient docker() {
        return docker(Duration.ofSeconds(45));
    }

    /** For terminals and tests: here it is normal that nothing happens for a long time. */
    @Bean(destroyMethod = "close")
    DockerClient streamingDocker() {
        return docker(Duration.ZERO);
    }

    private static DockerClient docker(Duration responseTimeout) {
        // Docker 29 refuses the very old API version that the library uses by default
        var config = DefaultDockerClientConfig.createDefaultConfigBuilder().withApiVersion("1.44").build();
        return DockerClientImpl.getInstance(config, new ZerodepDockerHttpClient.Builder()
                .dockerHost(config.getDockerHost()).sslConfig(config.getSSLConfig())
                .connectionTimeout(Duration.ofSeconds(5)).responseTimeout(responseTimeout).build());
    }

    @Bean
    S3Client s3(AgentProperties agent) {
        AgentProperties.S3 s3 = agent.s3();
        var builder = S3Client.builder().region(Region.of(s3.region()));
        if (s3.endpoint() != null) {
            builder.endpointOverride(s3.endpoint()).forcePathStyle(true)
                    .credentialsProvider(StaticCredentialsProvider.create(
                            AwsBasicCredentials.create(s3.accessKey(), s3.secretKey())));
        }
        return builder.build();
    }

    @Bean
    WorkspaceFiles workspaceFiles(AgentProperties agent) throws IOException {
        return new WorkspaceFiles(agent.dataDir());
    }
}
