package dev.devassess.todo.hidden;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureRestTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.client.RestTestClient;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureRestTestClient
class TodoRulesTest {

    @Autowired
    private RestTestClient client;

    @Test
    void rejectsAMissingTitle() {
        post("{}").expectStatus().isBadRequest();
    }

    @Test
    void rejectsATitleOfSpaces() {
        post("{\"title\": \"   \"}").expectStatus().isBadRequest();
    }

    @Test
    void rejectsALongTitle() {
        post("{\"title\": \"" + "x".repeat(101) + "\"}").expectStatus().isBadRequest();
    }

    @Test
    void acceptsATitleOf100Characters() {
        post("{\"title\": \"" + "y".repeat(100) + "\"}").expectStatus().isCreated();
    }

    @Test
    void rejectedTodosAreNotListed() {
        post("{\"title\": \"Walk the dog\"}").expectStatus().isCreated();
        post("{\"title\": \"\"}");
        client.get().uri("/todos").exchange().expectStatus().isOk()
                .expectBody().jsonPath("$[?(@.title == '')]").isEmpty()
                .jsonPath("$[?(@.title == 'Walk the dog')]").isNotEmpty();
    }

    private RestTestClient.ResponseSpec post(String json) {
        return client.post().uri("/todos").contentType(MediaType.APPLICATION_JSON).body(json).exchange();
    }
}
