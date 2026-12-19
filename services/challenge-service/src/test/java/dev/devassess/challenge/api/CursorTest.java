package dev.devassess.challenge.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.devassess.platform.web.ApiException;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class CursorTest {

    @Test
    void decodesWhatItEncoded() {
        UUID id = UUID.fromString("01980000-0000-7000-8000-00000000000f");

        assertThat(Cursor.decode(Cursor.encode(id))).isEqualTo(id);
    }

    @ParameterizedTest
    @ValueSource(strings = {"broken", "%%%", "AAAA", "AZgAAAAAcACAAAAAAAAADwAA"})
    void rejectsAnythingElse(String cursor) {
        assertThatThrownBy(() -> Cursor.decode(cursor))
                .isInstanceOfSatisfying(ApiException.class,
                        e -> assertThat(e.code()).isEqualTo("INVALID_CURSOR"));
    }
}
