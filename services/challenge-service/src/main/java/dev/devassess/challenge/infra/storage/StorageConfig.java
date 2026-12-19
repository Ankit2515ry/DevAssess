package dev.devassess.challenge.infra.storage;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;

@Configuration
@EnableConfigurationProperties(ContentProperties.class)
class StorageConfig {

    @Bean
    S3Client s3(ContentProperties content) {
        var builder = S3Client.builder().region(Region.of(content.region()));
        if (content.endpoint() != null) {
            builder.endpointOverride(content.endpoint()).forcePathStyle(true)
                    .credentialsProvider(StaticCredentialsProvider.create(
                            AwsBasicCredentials.create(content.accessKey(), content.secretKey())));
        }
        return builder.build();
    }
}
