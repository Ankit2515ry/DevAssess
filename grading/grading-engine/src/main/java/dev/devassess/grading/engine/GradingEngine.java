package dev.devassess.grading.engine;

import static dev.devassess.grading.engine.Containers.readOnly;
import static dev.devassess.grading.engine.Containers.writable;

import dev.devassess.grading.engine.Containers.Command;
import dev.devassess.grading.engine.Containers.Finished;
import dev.devassess.grading.engine.GradingOutcome.Integrity;
import dev.devassess.grading.engine.GradingOutcome.Result;
import dev.devassess.grading.model.ExpectedTest;
import dev.devassess.grading.model.Patterns;
import dev.devassess.grading.model.TestResult;
import dev.devassess.grading.model.TestResult.Status;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Grades one submission (design 04 §8). Every step runs in its own container, so nothing that the
 * candidate's code starts can survive into the next step.
 */
public final class GradingEngine {

    private static final Duration BUILD_LIMIT = Duration.ofSeconds(120);
    private static final Duration HIDDEN_BUILD_LIMIT = Duration.ofSeconds(60);
    private static final int RUNNER_MEMORY_MB = 512;
    private static final int APP_START_FAILED = 90;   // exit code of our own script below
    private static final List<String> ENVIRONMENT = List.of("HOME=/home/runner", "TZ=UTC", "LANG=C.UTF-8",
            "LC_ALL=C.UTF-8");

    private final Containers containers;

    public GradingEngine(Containers containers) {
        this.containers = containers;
    }

    /**
     * @param folder an empty folder for this job; the caller deletes it
     * @param progress gets "build" and then "tests"
     * @throws IOException or RuntimeException if our platform fails. The job can then be tried again.
     */
    public GradingOutcome grade(GradingRequest request, Path folder, Consumer<String> progress) throws IOException {
        return new Job(request, folder, progress).run();
    }

    private final class Job {

        private final GradingRequest request;
        private final Path work;
        private final Path output;
        private final String outputName;
        private final Consumer<String> progress;
        private final List<TestResult> tests = new ArrayList<>();
        private final Map<String, Long> phases = new LinkedHashMap<>();
        private final StringBuilder log = new StringBuilder();
        private List<String> ignored = List.of();
        private boolean timeIsOver;

        Job(GradingRequest request, Path folder, Consumer<String> progress) throws IOException {
            this.request = request;
            this.progress = progress;
            this.work = folder.resolve("work");
            this.output = Files.createDirectories(folder.resolve("output"));
            // "target" for Maven: the only folder of the project where the build may write
            String reports = request.grading().reports();
            this.outputName = reports == null ? "target" : Path.of(reports).getName(0).toString();
        }

        GradingOutcome run() throws IOException {
            if (request.candidate() == null) {
                CleanRoom.copyAll(request.starter(), work);
            } else {
                ignored = CleanRoom.assemble(request.starter(), request.candidate(), work, request.editable(),
                        request.deny());
            }
            Files.createDirectories(work.resolve(outputName));

            progress.accept("build");
            Finished build = step("build", request.grading().buildCommand(), BUILD_LIMIT);
            if (!build.ok()) {
                return finish(build.exitCode() == null ? Result.BUILD_TIMEOUT : Result.BUILD_FAILED, build.log());
            }
            progress.accept("tests");
            // Black-box first: the hidden tests below must not be near the running application
            if (request.grading().mode().blackBox()) {
                Result result = blackBox();
                if (result != Result.COMPLETED) {
                    return finish(result, null);
                }
            }
            if (request.grading().mode().inProcess()) {
                Result result = insideTheBuild();
                if (result != Result.COMPLETED) {
                    return finish(result, null);
                }
            }
            return finish(Result.COMPLETED, null);
        }

        private Result insideTheBuild() throws IOException {
            CleanRoom.copyAll(request.hiddenTests(), work);
            Finished compiled = step("hidden-build", request.grading().buildCommand(), HIDDEN_BUILD_LIMIT);
            if (!compiled.ok()) {
                return Result.HIDDEN_COMPILE_FAILED;
            }
            Finished run = step("tests", request.grading().testCommand(),
                    Duration.ofSeconds(request.grading().timeoutSeconds()));
            timeIsOver |= run.exitCode() == null;
            // The exit code says nothing: code of the candidate can end the program with any value
            Path reports = Path.of(request.grading().reports());
            tests.addAll(JUnitReports.read(output, reports.subpath(1, reports.getNameCount()).toString()));
            return Result.COMPLETED;
        }

        private Result blackBox() throws IOException {
            String network = "rj-job-" + request.id();
            Path results = Files.createDirectories(work.resolveSibling("results"));
            containers.createNetwork(network);
            String app = null;
            String runner = null;
            long start = System.nanoTime();
            try {
                // Both folders are read-only here, so the application cannot prepare anything for later
                app = containers.start(new Command(network + "-app", request.image(), request.memoryMb(), network,
                        List.of(readOnly(work, "/workspace"), readOnly(output, "/workspace/" + outputName)),
                        ENVIRONMENT, request.grading().startCommand()));
                runner = containers.start(new Command(network + "-runner", request.runnerImage(), RUNNER_MEMORY_MB,
                        network, List.of(readOnly(request.suite(), "/suite"), writable(results, "/results")),
                        environment("BASE_URL=http://" + network + "-app:" + request.app().port()), """
                        for i in $(seq %d); do
                          if curl -sf -m 2 -o /dev/null "$BASE_URL%s"; then
                            touch /results/started; exec /opt/runner/run-tests.sh
                          fi
                          sleep 1
                        done
                        exit %d
                        """.formatted(request.app().startTimeoutSeconds(), request.app().healthPath(),
                        APP_START_FAILED)));
                Integer exit = waitForTests(app, runner, results);
                log.append("=== application\n").append(containers.log(app));
                log.append("\n=== black-box tests\n").append(containers.log(runner)).append('\n');
                if (!Files.exists(results.resolve("started"))) {
                    return Result.APP_START_TIMEOUT;
                }
                timeIsOver |= exit == null;
                tests.addAll(JUnitReports.read(results, "reports"));
                if (tests.isEmpty() && !timeIsOver) {
                    throw new IllegalStateException("The black-box tests did not run: exit code " + exit);
                }
                return Result.COMPLETED;
            } finally {
                for (String container : new String[] {app, runner}) {
                    if (container != null) {
                        containers.remove(container);
                    }
                }
                containers.removeNetwork(network);
                phases.put("black-box", Duration.ofNanos(System.nanoTime() - start).toMillis());
            }
        }

        private Integer waitForTests(String app, String runner, Path results) {
            long end = System.nanoTime() + Duration.ofSeconds(
                    request.app().startTimeoutSeconds() + request.grading().timeoutSeconds()).toNanos();
            while (System.nanoTime() < end) {
                Integer exit = containers.waitFor(runner, Duration.ofSeconds(2));
                if (exit != null) {
                    return exit;
                }
                if (!containers.isRunning(app) && !Files.exists(results.resolve("started"))) {
                    break;   // it crashed, so it will never answer
                }
            }
            containers.kill(runner);
            return null;
        }

        /** The project is read-only for the programs, except the folder for the results of the build. */
        private Finished step(String name, String command, Duration limit) {
            Finished finished = containers.run(new Command("rj-job-" + request.id() + "-" + name, request.image(),
                    request.memoryMb(), "none",
                    List.of(readOnly(work, "/workspace"), writable(output, "/workspace/" + outputName)),
                    ENVIRONMENT, command), limit);
            phases.put(name, finished.durationMs());
            log.append("=== ").append(name).append(": exit code ").append(finished.exitCode()).append('\n')
                    .append(finished.log()).append('\n');
            return finished;
        }

        private GradingOutcome finish(Result result, String buildLog) {
            Map<String, TestResult> byId = new LinkedHashMap<>();
            for (TestResult test : tests) {
                // The same id twice: the worse result counts, so an added report cannot hide a failure
                byId.merge(test.id(), test, (a, b) -> a.status() == Status.PASSED ? b : a);
            }
            List<String> canaries = byId.values().stream()
                    .filter(t -> t.status() == Status.PASSED && isCanary(t.id())).map(TestResult::id).toList();
            List<String> missing = new ArrayList<>();
            List<String> unexpected = new ArrayList<>();
            if (!request.expected().isEmpty()) {
                Map<String, TestResult> reported = new LinkedHashMap<>(byId);
                byId.clear();
                for (ExpectedTest test : request.expected()) {
                    TestResult found = reported.remove(test.id());
                    if (found == null) {
                        missing.add(test.id());
                        found = new TestResult(test.id(), timeIsOver ? Status.TIMEOUT : Status.MISSING, 0, null);
                    }
                    byId.put(test.id(), found);
                }
                unexpected.addAll(reported.keySet());
            }
            return new GradingOutcome(result, List.copyOf(byId.values()), ignored,
                    new Integrity(canaries, result == Result.COMPLETED ? missing : List.of(), unexpected), phases,
                    buildLog, log.toString());
        }

        private boolean isCanary(String id) {
            return request.canaries().stream().anyMatch(pattern -> Patterns.testId(pattern, id));
        }
    }

    private static List<String> environment(String more) {
        List<String> all = new ArrayList<>(ENVIRONMENT);
        all.add(more);
        return all;
    }
}
