package dev.devassess.grading.cli;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Base64;
import java.util.Map;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.BucketAlreadyOwnedByYouException;
import software.amazon.awssdk.services.s3.model.S3Exception;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Uploads files to S3 and calls challenge-service, signed in as the client "challenge-cli". */
final class Platform implements AutoCloseable {

    static final String CONTENT = "content";
    static final String HIDDEN = "hidden";
    static final String ARTIFACTS = "artifacts";

    private final Map<String, String> settings;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    private final JsonMapper json = new JsonMapper();
    private final S3Client s3;
    private String token;

    Platform(Map<String, String> settings) {
        this.settings = settings;
        this.s3 = S3Client.builder().region(Region.US_EAST_1).forcePathStyle(true)
                .endpointOverride(URI.create(settings.getOrDefault("S3_ENDPOINT", "http://127.0.0.1:9300")))
                .credentialsProvider(StaticCredentialsProvider.create(
                        AwsBasicCredentials.create(required("S3_ACCESS_KEY"), required("S3_SECRET_KEY"))))
                .build();
    }

    /** Only on this computer. In the cloud, Terraform creates the buckets with their rules. */
    void createBuckets() {
        for (String bucket : new String[] {CONTENT, HIDDEN, ARTIFACTS, "workspaces"}) {
            try {
                s3.createBucket(b -> b.bucket(name(bucket)));
            } catch (BucketAlreadyOwnedByYouException e) {
                // it exists
            } catch (S3Exception e) {
                if (e.statusCode() != 409) {
                    throw e;
                }
            }
        }
    }

    void upload(String bucket, String key, Path file) {
        s3.putObject(b -> b.bucket(name(bucket)).key(key), file);
    }

    void upload(String bucket, String key, String text) {
        s3.putObject(b -> b.bucket(name(bucket)).key(key), RequestBody.fromString(text));
    }

    JsonNode call(String method, String path, Object body) throws IOException {
        var request = HttpRequest.newBuilder(service(path)).timeout(Duration.ofSeconds(30))
                .header("Authorization", "Bearer " + token()).header("Content-Type", "application/json")
                .method(method, body == null ? BodyPublishers.noBody()
                        : BodyPublishers.ofString(json.writeValueAsString(body))).build();
        HttpResponse<String> response = send(request, "challenge-service");
        if (response.statusCode() >= 300) {
            throw new IOException("challenge-service answered " + response.statusCode() + ": " + response.body());
        }
        return response.body().isBlank() ? null : json.readTree(response.body());
    }

    private URI service(String path) {
        return URI.create(settings.getOrDefault("CHALLENGE_SERVICE_URL", "http://localhost:8081") + path);
    }

    /** Client credentials: the program signs in as itself, there is no user (design 06 §3.3). */
    private String token() throws IOException {
        if (token == null) {
            String basic = "challenge-cli:" + URLEncoder.encode(required("CHALLENGE_CLI_SECRET"),
                    StandardCharsets.UTF_8);
            var request = HttpRequest.newBuilder(URI.create(
                            settings.getOrDefault("ISSUER_URL", "http://localhost:9000") + "/oauth2/token"))
                    .timeout(Duration.ofSeconds(10))
                    .header("Authorization", "Basic " + Base64.getEncoder()
                            .encodeToString(basic.getBytes(StandardCharsets.UTF_8)))
                    .header("Content-Type", "application/x-www-form-urlencoded")
                    .POST(BodyPublishers.ofString("grant_type=client_credentials&scope=challenge.publish")).build();
            HttpResponse<String> response = send(request, "identity-service");
            if (response.statusCode() != 200) {
                throw new IOException("identity-service refused to sign in challenge-cli (" + response.statusCode()
                        + "). Was it restarted after CHALLENGE_CLI_SECRET was added to dev/.env?");
            }
            token = json.readTree(response.body()).get("access_token").asString();
        }
        return token;
    }

    private HttpResponse<String> send(HttpRequest request, String service) throws IOException {
        try {
            return http.send(request, HttpResponse.BodyHandlers.ofString());
        } catch (IOException e) {
            throw new IOException(service + " does not answer at " + request.uri().getAuthority()
                    + ". Start the services first: dev/services.sh start", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException(e);
        }
    }

    private String name(String bucket) {
        return settings.getOrDefault("BUCKET_PREFIX", "devassess-dev") + "-" + bucket;
    }

    private String required(String name) {
        String value = settings.get(name);
        if (value == null || value.isBlank()) {
            throw new IllegalStateException(name + " is not set. Start this program with dev/challenge.sh");
        }
        return value;
    }

    @Override
    public void close() {
        s3.close();
        http.close();
    }
}
