package dev.devassess.agent;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class AppResponseTest {

    @Test
    void readsTheThreeKindsOfBodies() throws IOException {
        assertThat(body("HTTP/1.1 200 OK\r\nContent-Length: 5\r\n\r\nhello, and more")).isEqualTo("hello");
        assertThat(body("HTTP/1.0 200 OK\r\n\r\nuntil the end")).isEqualTo("until the end");
        assertThat(body("HTTP/1.1 200 OK\r\nTransfer-Encoding: chunked\r\n\r\n5\r\nhello\r\nC;x=y\r\n, big  world\r\n0\r\n\r\n"))
                .isEqualTo("hello, big  world");
    }

    @Test
    void skipsContinueAndKnowsAnswersWithoutABody() throws IOException {
        AppResponse answer = read("HTTP/1.1 100 Continue\r\n\r\nHTTP/1.1 204 No Content\r\nX-A:  b \r\n\r\n");
        assertThat(answer.status()).isEqualTo(204);
        assertThat(answer.header("x-a")).isEqualTo("b");
        assertThat(answer.body()).isNull();
        assertThat(read("")).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"SSH-2.0-OpenSSH\r\n\r\n", "HTTP/1.1 999 X\r\n\r\n", "HTTP/1.1 200 OK\r\nbad header\r\n\r\n",
            "HTTP/1.1 200 OK\r\nContent-Length: -5\r\n\r\n", "HTTP/1.1 200 OK\r\nContent-Length: 10\r\n\r\nshort",
            "HTTP/1.1 200 OK\r\nTransfer-Encoding: chunked\r\n\r\nxyz\r\n", "HTTP/1.1 200 OK\r\nA: b"})
    void refusesWhatIsNotHttp(String answer) {
        assertThatThrownBy(() -> body(answer)).isInstanceOf(AppResponse.BadResponse.class);
    }

    private static AppResponse read(String answer) throws IOException {
        return AppResponse.read(new ByteArrayInputStream(answer.getBytes(StandardCharsets.ISO_8859_1)), false);
    }

    private static String body(String answer) throws IOException {
        return new String(read(answer).body().readAllBytes(), StandardCharsets.ISO_8859_1);
    }
}
