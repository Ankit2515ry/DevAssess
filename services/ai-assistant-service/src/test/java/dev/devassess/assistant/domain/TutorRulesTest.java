package dev.devassess.assistant.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class TutorRulesTest {

    @ParameterizedTest
    @CsvSource({"FULL,PRACTICE,FULL", "FULL,CONTEST,HINTS", "FULL,TIMED,HINTS", "FULL,ASSESSMENT,CONCEPTS",
            "HINTS,CONTEST,HINTS", "HINTS,ASSESSMENT,CONCEPTS", "CONCEPTS,PRACTICE,CONCEPTS", "OFF,PRACTICE,OFF"})
    void theKindOfTheSessionLimitsThePolicy(String ofChallenge, String mode, Policy expected) {
        assertThat(Policy.of(ofChallenge, mode)).isEqualTo(expected);
    }

    /** However the model cuts its answer into pieces, the result is the same. */
    @ParameterizedTest
    @ValueSource(ints = {1, 2, 3, 7, 1000})
    void cutsLongCodeAndNothingElse(int size) {
        String answer = "Look at `save`.\n\n```java\n" + lines(1, 8) + "```\nAnd `this`:\n```\nshort\n```\nWhy?";
        assertThat(limited(5, size, answer)).isEqualTo("Look at `save`.\n\n```java\n" + lines(1, 5)
                + CodeLimiter.CUT + "```\nAnd `this`:\n```\nshort\n```\nWhy?");
        assertThat(limited(0, size, answer)).isEqualTo(answer);
    }

    @Test
    void manyShortPiecesAreNotALongOne() {
        String four = "```\n" + lines(1, 4) + "```\n";
        assertThat(limited(5, 3, four + four + four)).isEqualTo(
                four + four + "```\n" + lines(1, 2) + CodeLimiter.CUT + "```\n");
    }

    @Test
    void closesCodeThatTheModelDidNotFinish() {
        assertThat(limited(5, 4, "```java\nint a")).isEqualTo("```java\nint a\n```");
        assertThat(limited(5, 4, "``")).isEqualTo("``");
    }

    @Test
    void normalTextIsNotHeldBack() {
        assertThat(new CodeLimiter(5).add("Think ab")).isEqualTo("Think ab");
    }

    private static String lines(int from, int to) {
        return IntStream.rangeClosed(from, to).mapToObj(i -> "  line" + i + ";\n").collect(Collectors.joining());
    }

    private static String limited(int max, int size, String answer) {
        CodeLimiter limiter = new CodeLimiter(max);
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < answer.length(); i += size) {
            out.append(limiter.add(answer.substring(i, Math.min(answer.length(), i + size))));
        }
        return out.append(limiter.end()).toString();
    }
}
