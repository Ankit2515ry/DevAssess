package dev.devassess.grading.cli;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.devassess.grading.model.ExpectedTest;
import dev.devassess.grading.model.ExpectedTest.Visibility;
import dev.devassess.grading.model.InvalidManifest;
import dev.devassess.grading.model.TestResult.Status;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.util.FileSystemUtils;

/** The parts of the CLI that need no containers, with a copy of a real challenge. */
class ChallengePackageTest {

    private static final String SLUG = "todo-api-validation";
    private static final String STACK = "java-spring-maven@1";

    @TempDir
    private Path temp;
    private Path folder;

    @BeforeEach
    void copy() throws IOException {
        folder = temp.resolve(SLUG);
        FileSystemUtils.copyRecursively(Path.of("../../dev/challenges", SLUG), folder);
    }

    @Test
    void hiddenTestsAndReferenceDoNotChangeWhatCandidatesSee() throws IOException {
        ChallengePackage before = read();
        assertThat(read().validationKey()).isEqualTo(before.validationKey());   // packing is repeatable

        append("stacks/java/hidden");
        ChallengePackage newTests = read();
        assertThat(newTests.contentHash()).isEqualTo(before.contentHash());
        assertThat(newTests.hidden().sha256()).isNotEqualTo(before.hidden().sha256());
        assertThat(newTests.validationKey()).isNotEqualTo(before.validationKey());

        append("stacks/java/reference");
        ChallengePackage newReference = read();
        assertThat(newReference.contentHash()).isEqualTo(before.contentHash());
        assertThat(newReference.validationKey()).isNotEqualTo(newTests.validationKey());

        Files.writeString(folder.resolve("ticket.md"), "# Another task");
        assertThat(read().contentHash()).isNotEqualTo(before.contentHash());
    }

    @Test
    void reportsAllProblemsTogether() throws IOException {
        Files.move(folder.resolve("ticket.md"), temp.resolve("ticket.md"));
        Files.writeString(folder.resolve("stacks/java/reference/pom.xml"), "<project/>");
        Path wrongName = Files.move(folder, temp.resolve("other-name"));

        assertThatThrownBy(() -> ChallengePackage.read(wrongName, temp.resolve("out")))
                .isInstanceOf(InvalidManifest.class)
                .hasMessageContaining("name of the slug")
                .hasMessageContaining("ticket.md is missing")
                .hasMessageContaining("the reference changes pom.xml");
    }

    @Test
    void testsOfTheReferenceBecomeTheExpectedTests() throws IOException {
        List<String> problems = new ArrayList<>();

        List<ExpectedTest> tests = Validation.expected(read(), STACK, Map.of(
                "TodoRulesTest#rejectsALongTitle", Status.PASSED,
                "TodoApiTest#somethingVisible", Status.PASSED,
                "IntegrityCanaryTest#alwaysFails", Status.FAILED), problems);

        assertThat(tests).filteredOn(t -> t.id().startsWith("TodoRulesTest"))
                .singleElement().extracting(ExpectedTest::visibility).isEqualTo(Visibility.HIDDEN);
        assertThat(tests).filteredOn(t -> t.id().startsWith("TodoApiTest"))
                .singleElement().extracting(ExpectedTest::visibility).isEqualTo(Visibility.VISIBLE);
        assertThat(tests).filteredOn(t -> t.id().startsWith("IntegrityCanary"))
                .singleElement().extracting(ExpectedTest::visibility).isEqualTo(Visibility.CANARY);
        assertThat(problems).noneMatch(p -> p.contains("canary") || p.contains("canaries"));
    }

    @Test
    void aPassingCanaryOrAFailingReferenceStopsTheChallenge() throws IOException {
        List<String> problems = new ArrayList<>();

        Validation.expected(read(), STACK, Map.of("TodoRulesTest#rejectsALongTitle", Status.FAILED,
                "IntegrityCanaryTest#alwaysFails", Status.PASSED), problems);

        assertThat(problems).anyMatch(p -> p.contains("the canary IntegrityCanaryTest#alwaysFails passes"))
                .anyMatch(p -> p.contains("the reference gets FAILED for TodoRulesTest#rejectsALongTitle"));
    }

    @ParameterizedTest
    @CsvSource({"TodoTest#rejectsALongTitle,Rejects a long title", "A#returns404ForUnknownIds,Returns404 for unknown ids",
            "A#with_underscore,With underscore", "A#,A#"})
    void namesOfMethodsBecomeWords(String id, String words) {
        assertThat(Validation.words(id)).isEqualTo(words);
    }

    private ChallengePackage read() throws IOException {
        return ChallengePackage.read(folder, temp.resolve("out"));
    }

    private void append(String directory) throws IOException {
        try (var files = Files.walk(folder.resolve(directory))) {
            Path java = files.filter(f -> f.toString().endsWith(".java")).findFirst().orElseThrow();
            Files.writeString(java, Files.readString(java) + "\n// changed\n");
        }
    }
}
