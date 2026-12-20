package dev.devassess.todo.visible;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureRestTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.client.RestTestClient;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureRestTestClient
class TodoApiTest {

    @Autowired
    private RestTestClient client;

    @Test
    void acceptsAValidTodo() {
        post("{\"title\": \"Buy milk\"}").expectStatus().isCreated()
                .expectBody().jsonPath("$.title").isEqualTo("Buy milk");
    }

    @Test
    void rejectsAnEmptyTitle() {
        post("{\"title\": \"\"}").expectStatus().isBadRequest();
    }

    private RestTestClient.ResponseSpec post(String json) {
        return client.post().uri("/todos").contentType(MediaType.APPLICATION_JSON).body(json).exchange();
    }
}
