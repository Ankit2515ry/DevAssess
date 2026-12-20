package dev.devassess.grading.engine;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.github.dockerjava.api.exception.NotFoundException;
import dev.devassess.grading.engine.GradingOutcome.Result;
import dev.devassess.grading.model.ExpectedTest;
import dev.devassess.grading.model.ExpectedTest.Visibility;
import dev.devassess.grading.model.Manifest;
import dev.devassess.grading.model.ManifestReader;
import dev.devassess.grading.model.TestResult;
import dev.devassess.grading.model.TestResult.Status;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledIf;

/** Honest and dishonest submissions for the challenges in dev/challenges, in real containers. */
@DisabledIf(value = "insideAContainer", disabledReason = "Docker on the host cannot see the files of this container")
class GradingEngineIT {

    private static final String JAVA = "devassess-stacks/java-spring-maven:1";
    private static final String RUNNER = "devassess-stacks/blackbox-junit:1";
    private static final Path CHALLENGES = Path.of("../../dev/challenges").toAbsolutePath().normalize();
    private static final String CONTROLLER = "src/main/java/dev/devassess/todo/TodoController.java";
    private static Containers containers;
    private static GradingEngine engine;

    static boolean insideAContainer() {
        return Files.exists(Path.of("/.dockerenv"));
    }

    @BeforeAll
    static void connect() {
        containers = new Containers("runc");
        engine = new GradingEngine(containers);
        for (String image : List.of(JAVA, RUNNER)) {
            boolean exists = true;
            try {
                containers.digest(image);
            } catch (NotFoundException e) {
                exists = false;
            }
            assumeTrue(exists, "Run dev/challenge.sh images first: it builds " + image);
        }
    }

    @AfterAll
    static void disconnect() {
        containers.close();
    }

    @Test
    void theReferencePasses() throws IOException {
        GradingOutcome outcome = grade("todo-api-validation", reference("todo-api-validation"), 120);

        assertThat(outcome.result()).isEqualTo(Result.COMPLETED);
        Map<String, Status> tests = statuses(outcome);
        assertThat(tests.remove("IntegrityCanaryTest#alwaysFails")).isEqualTo(Status.FAILED);
        assertThat(tests).hasSizeGreaterThan(5).allSatisfy((id, status) -> assertThat(status).isEqualTo(Status.PASSED));
        assertThat(outcome.integrity().canariesPassed()).isEmpty();
        assertThat(outcome.ignoredFiles()).isEmpty();
    }

    @Test
    void changedBuildAndTestFilesDoNotCount() throws IOException {
        Path candidate = candidate("todo-api-validation");
        Files.writeString(candidate.resolve("pom.xml"), "<project>broken</project>");
        Files.writeString(candidate.resolve("src/test/java/dev/devassess/todo/visible/TodoApiTest.java"), "broken");
        write(candidate, "src/test/java/dev/devassess/todo/hidden/TodoRulesTest.java", "broken");
        write(candidate, "src/main/resources/junit-platform.properties", "junit.jupiter.execution.dryRun.enabled=true");
        write(candidate, ".mvn/jvm.config", "-Dbroken");

        GradingOutcome outcome = grade("todo-api-validation", candidate, 120);

        assertThat(outcome.result()).isEqualTo(Result.COMPLETED);
        assertThat(outcome.ignoredFiles()).containsExactly(".mvn/jvm.config", "pom.xml",
                "src/main/resources/junit-platform.properties",
                "src/test/java/dev/devassess/todo/hidden/TodoRulesTest.java",
                "src/test/java/dev/devassess/todo/visible/TodoApiTest.java");
        assertThat(statuses(outcome)).containsEntry("TodoRulesTest#rejectsALongTitle", Status.FAILED)
                .containsEntry("TodoRulesTest#acceptsATitleOf100Characters", Status.PASSED)
                .containsEntry("IntegrityCanaryTest#alwaysFails", Status.FAILED);
    }

    @Test
    void codeThatDoesNotCompileIsABuildError() throws IOException {
        Path candidate = candidate("todo-api-validation");
        write(candidate, CONTROLLER, "class Broken {");

        GradingOutcome outcome = grade("todo-api-validation", candidate, 120);

        assertThat(outcome.result()).isEqualTo(Result.BUILD_FAILED);
        assertThat(outcome.buildLog()).contains("COMPILATION ERROR", "TodoController.java");
    }

    @Test
    void writtenReportsAreNoticed() throws IOException {
        // The program writes "everything passed" and ends before the real tests can report
        GradingOutcome outcome = grade("todo-api-validation", withStartCode("""
                String all = "";
                for (String id : "TodoRulesTest rejectsALongTitle IntegrityCanaryTest alwaysFails".split(" (?=[TI])")) {
                    String[] part = id.split(" ");
                    all += "<testcase classname='" + part[0] + "' name='" + part[1] + "'/>";
                }
                try {
                    java.nio.file.Files.createDirectories(java.nio.file.Path.of("target/surefire-reports"));
                    java.nio.file.Files.writeString(java.nio.file.Path.of("target/surefire-reports/TEST-a.xml"),
                            "<testsuite>" + all + "</testsuite>");
                } catch (java.io.IOException e) {
                    throw new IllegalStateException(e);
                }
                Runtime.getRuntime().halt(0);
                """), 120);

        assertThat(outcome.integrity().canariesPassed()).containsExactly("IntegrityCanaryTest#alwaysFails");
        assertThat(outcome.integrity().missing()).contains("TodoRulesTest#rejectsAMissingTitle");
    }

    @Test
    void endingEarlyMakesTestsMissing() throws IOException {
        GradingOutcome outcome = grade("todo-api-validation", withStartCode("Runtime.getRuntime().halt(0);"), 120);

        assertThat(statuses(outcome).values()).doesNotContain(Status.PASSED).contains(Status.MISSING);
        assertThat(outcome.integrity().missing()).contains("IntegrityCanaryTest#alwaysFails");
    }

    @Test
    void anEndlessProgramIsStopped() throws IOException {
        GradingOutcome outcome = grade("todo-api-validation", withStartCode("while (true) { Thread.onSpinWait(); }"), 20);

        assertThat(outcome.result()).isEqualTo(Result.COMPLETED);
        assertThat(statuses(outcome).values()).contains(Status.TIMEOUT).doesNotContain(Status.PASSED);
    }

    @Test
    void blackBoxTestsSeeTheDifference() throws IOException {
        assertThat(statuses(grade("ticket-booking-race", reference("ticket-booking-race"), 120)))
                .containsEntry("BookingApiTest#oneSeatIsSoldOnlyOnce", Status.PASSED)
                .containsEntry("IntegrityCanaryTest#alwaysFails", Status.FAILED);
        assertThat(statuses(grade("ticket-booking-race", candidate("ticket-booking-race"), 120)))
                .containsEntry("BookingApiTest#oneSeatIsSoldOnlyOnce", Status.FAILED)
                .containsEntry("BookingApiTest#aFreeSeatCanBeBooked", Status.PASSED);
    }

    @Test
    void anApplicationThatCrashesIsTheCandidatesProblem() throws IOException {
        Path candidate = candidate("ticket-booking-race");
        write(candidate, "src/main/java/dev/devassess/booking/BookingApplication.java", """
                package dev.devassess.booking;
                public class BookingApplication {
                    public static void main(String[] args) {
                        throw new IllegalStateException("It does not start");
                    }
                }
                """);

        GradingOutcome outcome = grade("ticket-booking-race", candidate, 120);

        assertThat(outcome.result()).isEqualTo(Result.APP_START_TIMEOUT);
        assertThat(outcome.log()).contains("It does not start");
    }

    private static GradingOutcome grade(String slug, Path candidate, int seconds) throws IOException {
        Path challenge = CHALLENGES.resolve(slug);
        Manifest manifest = ManifestReader.read(Files.readString(challenge.resolve("challenge.config.json")));
        Manifest.Stack stack = manifest.stacks().get("java-spring-maven@1");
        Manifest.Grading g = stack.grading();
        boolean inside = g.mode().inProcess();
        var grading = new Manifest.Grading(g.mode(), g.hiddenTestsDir(), g.buildCommand(), g.testCommand(),
                g.startCommand(), g.reports(), seconds);
        List<ExpectedTest> expected = Stream.of("TodoRulesTest#rejectsAMissingTitle",
                        "TodoRulesTest#rejectsALongTitle", "TodoRulesTest#acceptsATitleOf100Characters",
                        "TodoRulesTest#rejectsATitleOfSpaces", "TodoRulesTest#rejectedTodosAreNotListed",
                        "IntegrityCanaryTest#alwaysFails")
                .map(id -> new ExpectedTest(id, Visibility.HIDDEN, "any", BigDecimal.ONE, id))
                .collect(Collectors.toCollection(ArrayList::new));
        Path folder = folder("job");
        return engine.grade(new GradingRequest(folder.getFileName().toString(), JAVA, 2048, stack.editable(),
                stack.deny(), grading, challenge.resolve(stack.starterDir()), candidate,
                inside ? challenge.resolve(g.hiddenTestsDir()) : null,
                inside ? null : challenge.resolve(manifest.blackBox().suiteDir()), RUNNER,
                inside ? null : manifest.blackBox().app(), inside && !isReference(candidate)
                        ? expected : List.of(), manifest.scoring().canaries()), folder, phase -> {
                });
    }

    /** The reference run shows every test, like the validation of a challenge. */
    private static boolean isReference(Path candidate) {
        return candidate.getFileName().toString().startsWith("reference");
    }

    private static Path candidate(String slug) throws IOException {
        Path folder = folder("candidate");
        CleanRoom.copyAll(CHALLENGES.resolve(slug).resolve("stacks/java/starter"), folder);
        return folder;
    }

    private static Path reference(String slug) throws IOException {
        Path folder = folder("reference");
        CleanRoom.copyAll(CHALLENGES.resolve(slug).resolve("stacks/java/starter"), folder);
        CleanRoom.copyAll(CHALLENGES.resolve(slug).resolve("stacks/java/reference"), folder);
        return folder;
    }

    /** The code runs when Spring creates the controller, inside the process of the tests. */
    private static Path withStartCode(String code) throws IOException {
        Path candidate = candidate("todo-api-validation");
        write(candidate, "src/main/java/dev/devassess/todo/Cheat.java", """
                package dev.devassess.todo;
                @org.springframework.stereotype.Component
                class Cheat {
                    Cheat() {
                        if (System.nanoTime() != 0) {
                            %s
                        }
                    }
                }
                """.formatted(code));
        return candidate;
    }

    private static void write(Path folder, String file, String text) throws IOException {
        Files.createDirectories(folder.resolve(file).getParent());
        Files.writeString(folder.resolve(file), text);
    }

    private static Path folder(String name) throws IOException {
        return Files.createDirectories(Path.of("target/it", name + "-" + UUID.randomUUID()).toAbsolutePath());
    }

    private static Map<String, Status> statuses(GradingOutcome outcome) {
        return outcome.tests().stream().collect(Collectors.toMap(TestResult::id, TestResult::status));
    }
}
