package dev.devassess.grading.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.devassess.grading.model.ExpectedTest.Visibility;
import dev.devassess.grading.model.TestResult.Status;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class ChallengeModelTest {

    private static final String VALID = """
            {"schemaVersion": 1, "slug": "todo", "title": "Todo", "difficulty": "EASY", "timeLimitMinutes": 60,
             "aiPolicy": "HINTS",
             "stacks": {"java-spring-maven@1": {"starterDir": "stacks/java/starter",
               "referenceDir": "stacks/java/reference", "editable": ["src/main/**"],
               "grading": {"mode": "IN_PROCESS", "hiddenTestsDir": "stacks/java/hidden", "buildCommand": "b",
                           "testCommand": "t", "reports": "target/surefire-reports", "timeoutSeconds": 60}}},
             "scoring": {"categories": {"correctness": 100},
               "rules": [{"match": "*", "category": "correctness", "weight": 1}], "canaries": ["Canary#*"]}}
            """;

    @Test
    void readsAManifestAndFillsInDefaults() {
        Manifest manifest = ManifestReader.read(VALID);

        assertThat(manifest.stacks().get("java-spring-maven@1").deny()).isEmpty();
        assertThat(manifest.validation().referenceRuns()).isEqualTo(5);
        assertThat(manifest.scoring().categories()).containsEntry("correctness", new BigDecimal("100"));
    }

    @Test
    void reportsMayBeInAHiddenFolder() {
        Manifest manifest = ManifestReader.read(VALID.replace("target/surefire-reports", ".rj/reports"));

        assertThat(manifest.stacks().get("java-spring-maven@1").grading().reports()).isEqualTo(".rj/reports");
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', value = {
            "\"slug\": \"todo\" | \"slug\": \"../todo\" | slug",
            "\"aiPolicy\": \"HINTS\" | \"aiPolicy\": \"HINTS\", \"typo\": 1 | typo",
            "\"stacks/java/hidden\" | \"stacks/../../etc\" | hiddenTestsDir",
            "\"target/surefire-reports\" | \".rj/../../etc\" | reports",
            "\"category\": \"correctness\", \"weight\" | \"category\": \"speed\", \"weight\" | unknown category speed",
            "\"mode\": \"IN_PROCESS\" | \"mode\": \"BLACK_BOX\" | startCommand",
            "{\"schemaVersion\" | {{\"schemaVersion\" | JSON"})
    void explainsWhatIsWrong(String text, String replacement, String expected) {
        assertThat(VALID).contains(text);
        assertThatThrownBy(() -> ManifestReader.read(VALID.replace(text, replacement)))
                .isInstanceOf(InvalidManifest.class).hasMessageContaining(expected);
    }

    @ParameterizedTest
    @CsvSource({"src/main/**,src/main/a/B.java,true", "src/main/**,src/test/B.java,false", "**/*.jar,a.jar,true",
        "**/*.jar,lib/x/a.jar,true", "*.xml,a/pom.xml,false", "**/META-INF/services/**,src/main/resources/META-INF/services/x,true",
        "pom.xml,pomxxml,false"})
    void pathPatterns(String pattern, String path, boolean matches) {
        assertThat(Patterns.path(pattern, path)).isEqualTo(matches);
    }

    /** The example of design 04 §9.3. */
    @Test
    void scoresPerCategory() {
        List<ExpectedTest> expected = new ArrayList<>();
        List<TestResult> results = new ArrayList<>();
        add(expected, results, "correctness", 12, 10, 1);
        add(expected, results, "concurrency", 2, 1, 3);
        add(expected, results, "regression", 5, 5, 1);
        results.add(new TestResult("Added#byTheCandidate", Status.PASSED, 1, null));
        Map<String, BigDecimal> points = new LinkedHashMap<>();
        points.put("correctness", new BigDecimal(60));
        points.put("concurrency", new BigDecimal(30));
        points.put("regression", new BigDecimal(10));

        Score score = Score.of(points, expected, results);

        assertThat(score.total()).isEqualByComparingTo("75");
        assertThat(score.max()).isEqualByComparingTo("100");
        assertThat(score.categories()).containsEntry("correctness", new BigDecimal("50.00"))
                .containsEntry("concurrency", new BigDecimal("15.00"));
    }

    private static void add(List<ExpectedTest> expected, List<TestResult> results, String category, int all,
            int passed, int weight) {
        for (int i = 0; i < all; i++) {
            String id = category + "#" + i;
            expected.add(new ExpectedTest(id, Visibility.HIDDEN, category, new BigDecimal(weight), null));
            results.add(new TestResult(id, i < passed ? Status.PASSED : Status.FAILED, 1, null));
        }
    }
}
