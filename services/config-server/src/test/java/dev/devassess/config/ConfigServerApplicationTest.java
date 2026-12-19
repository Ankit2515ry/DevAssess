package dev.devassess.config;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureRestTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.client.RestTestClient;

/** Reads the real dev/config-repo folder, so a broken file there fails the build. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "DEVASSESS_CONFIG_REPO=../../dev/config-repo")
@ActiveProfiles("dev")
@AutoConfigureRestTestClient
class ConfigServerApplicationTest {

    @Autowired
    private RestTestClient client;

    @Test
    void servesSharedAndServiceSettings() {
        String body = client.get().uri("/challenge-service/default").exchange().expectStatus().isOk()
                .expectBody(String.class).returnResult().getResponseBody();

        assertThat(body).contains("config-repo/application.yml", "config-repo/challenge-service.yml",
                "eureka.client.registry-fetch-interval-seconds");
    }

    @Test
    void isHealthy() {
        client.get().uri("/actuator/health").exchange().expectStatus().isOk()
                .expectBody().jsonPath("$.status").isEqualTo("UP");
    }
}
