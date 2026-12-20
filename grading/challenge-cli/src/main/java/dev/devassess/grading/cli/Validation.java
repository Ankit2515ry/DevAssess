package dev.devassess.grading.cli;

import dev.devassess.grading.cli.StackProfiles.Profile;
import dev.devassess.grading.engine.Archives;
import dev.devassess.grading.engine.Folders;
import dev.devassess.grading.engine.GradingEngine;
import dev.devassess.grading.engine.GradingOutcome;
import dev.devassess.grading.engine.GradingOutcome.Result;
import dev.devassess.grading.engine.GradingRequest;
import dev.devassess.grading.model.ExpectedTest;
import dev.devassess.grading.model.ExpectedTest.Visibility;
import dev.devassess.grading.model.Manifest;
import dev.devassess.grading.model.Patterns;
import dev.devassess.grading.model.Score;
import dev.devassess.grading.model.TestResult;
import dev.devassess.grading.model.TestResult.Status;
import java.io.IOException;
import java.io.PrintStream;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.UUID;
import java.util.stream.Collectors;
import tools.jackson.databind.json.JsonMapper;

/**
 * The gate before publishing (design 04 §4). It proves with real runs that the starter fails, that
 * the correct solution passes every time, and that the canaries work. The list of tests that it
 * finds becomes the list that every later grading must match.
 */
final class Validation {

    /** The result. It is kept in a file, so the same content is not validated twice. */
    record Report(String key, String slug, Instant validatedAt, List<String> problems,
            Map<String, StackReport> stacks) {

        boolean ok() {
            return problems.isEmpty();
        }
    }

    record StackReport(List<ExpectedTest> expectedTests, BigDecimal starterPercent, int referenceRuns,
            long slowestRunMs) {
    }

    private final GradingEngine engine;
    private final Map<String, Profile> profiles;
    private final Path build;
    private final int memoryMb;
    private final PrintStream out;
    private final JsonMapper json = new JsonMapper();

    Validation(GradingEngine engine, Map<String, Profile> profiles, Path build, int memoryMb, PrintStream out) {
        this.engine = engine;
        this.profiles = profiles;
        this.build = build;
        this.memoryMb = memoryMb;
        this.out = out;
    }

    Report run(ChallengePackage challenge, boolean again) throws IOException {
        Manifest manifest = challenge.manifest();
        String key = key(challenge);
        Path file = build.resolve("validation").resolve(key + ".json");
        if (!again && Files.exists(file)) {
            Report report = json.readValue(Files.readString(file), Report.class);
            out.printf("%s: nothing changed since the last validation (%s)%n", manifest.slug(),
                    report.validatedAt().toString().substring(0, 16));
            return report;
        }
        List<String> problems = new ArrayList<>();
        Map<String, StackReport> stacks = new TreeMap<>();
        for (String stack : manifest.stacks().keySet()) {
            validate(challenge, stack, problems).ifPresent(report -> stacks.put(stack, report));
        }
        Report report = new Report(key, manifest.slug(), Instant.now(), problems, stacks);
        if (report.ok()) {   // problems are not kept, so the next call tries again
            Files.createDirectories(file.getParent());
            Files.writeString(file, json.writerWithDefaultPrettyPrinter().writeValueAsString(report));
        }
        return report;
    }

    private String key(ChallengePackage challenge) {
        StringBuilder text = new StringBuilder(challenge.validationKey()).append(memoryMb);
        challenge.manifest().stacks().keySet().forEach(stack -> text.append(profile(stack).image()));
        if (challenge.manifest().blackBox() != null) {
            text.append(profile(challenge.manifest().blackBox().runnerProfile()).image());
        }
        return ChallengePackage.sha256(text.toString());
    }

    private Optional<StackReport> validate(ChallengePackage challenge, String stack, List<String> problems)
            throws IOException {
        Manifest manifest = challenge.manifest();
        String title = manifest.slug() + " / " + stack;
        Path reference = build.resolve("jobs").resolve("reference-" + UUID.randomUUID());
        List<ExpectedTest> expected = null;
        Map<String, Status> first = null;
        long slowest = 0;
        int runs = manifest.validation().referenceRuns();
        try {
            copy(challenge.folder().resolve(manifest.stacks().get(stack).starterDir()), reference);
            copy(challenge.folder().resolve(manifest.stacks().get(stack).referenceDir()), reference);
            for (int run = 1; run <= runs; run++) {
                long start = System.nanoTime();
                GradingOutcome outcome = grade(challenge, stack, reference, List.of());
                long ms = (System.nanoTime() - start) / 1_000_000;
                slowest = Math.max(slowest, ms);
                if (outcome.result() != Result.COMPLETED) {
                    problems.add(title + ": the reference ends with " + outcome.result() + "\n" + end(outcome.log()));
                    return Optional.empty();
                }
                Map<String, Status> statuses = outcome.tests().stream()
                        .collect(Collectors.toMap(TestResult::id, TestResult::status, (a, b) -> b, TreeMap::new));
                if (first == null) {
                    first = statuses;
                    List<String> found = new ArrayList<>();
                    expected = expected(challenge, stack, statuses, found);
                    if (!found.isEmpty()) {
                        found.forEach(problem -> problems.add(title + ": " + problem));
                        problems.add(end(outcome.log()));
                        return Optional.empty();
                    }
                } else if (!statuses.equals(first)) {
                    problems.add(title + ": run " + run + " of the reference differs from the first. A test is flaky: "
                            + statuses + " instead of " + first);
                    return Optional.empty();
                }
                out.printf("%s: reference, run %d of %d: %d tests pass, %.1f s%n", title, run, runs,
                        statuses.values().stream().filter(s -> s == Status.PASSED).count(), ms / 1000.0);
            }
        } finally {
            Folders.delete(reference);
        }
        if (slowest > manifest.validation().maxGradingSeconds() * 1000L) {
            problems.add(title + ": grading took " + slowest / 1000 + " s, the limit is "
                    + manifest.validation().maxGradingSeconds() + " s");
        }
        GradingOutcome outcome = grade(challenge, stack, null, expected);
        if (outcome.result() != Result.COMPLETED) {
            problems.add(title + ": the starter ends with " + outcome.result() + "\n" + end(outcome.log()));
            return Optional.empty();
        }
        Score score = Score.of(manifest.scoring().categories(), expected, outcome.tests());
        BigDecimal percent = score.total().multiply(BigDecimal.valueOf(100))
                .divide(score.max(), 1, java.math.RoundingMode.HALF_UP);
        out.printf("%s: the starter gets %s %%%n", title, percent);
        if (percent.compareTo(BigDecimal.valueOf(manifest.validation().starterMaxScorePercent())) > 0) {
            problems.add(title + ": the starter gets " + percent + " %, the limit is "
                    + manifest.validation().starterMaxScorePercent() + " %");
        }
        return Optional.of(new StackReport(expected, percent, runs, slowest));
    }

    /** @param candidate null means the starter as it is */
    GradingOutcome grade(ChallengePackage challenge, String stack, Path candidate, List<ExpectedTest> expected)
            throws IOException {
        Manifest manifest = challenge.manifest();
        Manifest.Stack s = manifest.stacks().get(stack);
        boolean blackBox = s.grading().mode().blackBox();
        String id = "cli-" + UUID.randomUUID();
        Path job = build.resolve("jobs").resolve(id);
        Files.createDirectories(job);
        try {
            return engine.grade(new GradingRequest(id, profile(stack).image(), memoryMb, s.editable(), s.deny(),
                    s.grading(), challenge.folder().resolve(s.starterDir()), candidate,
                    s.grading().mode().inProcess() ? challenge.folder().resolve(s.grading().hiddenTestsDir()) : null,
                    blackBox ? challenge.folder().resolve(manifest.blackBox().suiteDir()) : null,
                    blackBox ? profile(manifest.blackBox().runnerProfile()).image() : null,
                    blackBox ? manifest.blackBox().app() : null, expected, manifest.scoring().canaries()), job,
                    phase -> {
                    });
        } finally {
            Folders.delete(job);
        }
    }

    /** Turns the tests of the first reference run into the list for every later grading. */
    static List<ExpectedTest> expected(ChallengePackage challenge, String stack, Map<String, Status> tests,
            List<String> problems) throws IOException {
        Manifest manifest = challenge.manifest();
        Manifest.Scoring scoring = manifest.scoring();
        List<String> hiddenClasses = new ArrayList<>();
        Manifest.Grading grading = manifest.stacks().get(stack).grading();
        if (grading.mode().inProcess()) {
            hiddenClasses.addAll(classes(challenge.folder().resolve(grading.hiddenTestsDir())));
        }
        if (grading.mode().blackBox()) {
            hiddenClasses.addAll(classes(challenge.folder().resolve(manifest.blackBox().suiteDir())));
        }
        List<ExpectedTest> expected = new ArrayList<>();
        boolean canary = false;
        for (var test : tests.entrySet()) {
            String id = test.getKey();
            if (scoring.canaries().stream().anyMatch(pattern -> Patterns.testId(pattern, id))) {
                canary = true;
                if (test.getValue() == Status.PASSED) {
                    problems.add("the canary " + id + " passes, but it must fail");
                }
                expected.add(new ExpectedTest(id, Visibility.CANARY, null, BigDecimal.ZERO, "Canary"));
                continue;
            }
            if (test.getValue() != Status.PASSED) {
                problems.add("the reference gets " + test.getValue() + " for " + id);
            }
            var rule = scoring.rules().stream().filter(r -> Patterns.testId(r.match(), id)).findFirst();
            if (rule.isEmpty()) {
                problems.add("no rule gives a category to " + id);
                continue;
            }
            String testClass = id.substring(0, id.indexOf('#')).replaceFirst("\\$.*", "");
            expected.add(new ExpectedTest(id, hiddenClasses.contains(testClass) ? Visibility.HIDDEN
                    : Visibility.VISIBLE, rule.get().category(), rule.get().weight(),
                    scoring.displayNames().getOrDefault(id, words(id))));
        }
        if (!canary) {
            problems.add("no test matches the canaries " + scoring.canaries());
        }
        for (String category : scoring.categories().keySet()) {
            if (expected.stream().noneMatch(test -> category.equals(test.category()))) {
                problems.add("no test belongs to the category " + category);
            }
        }
        return expected;
    }

    /** TodoTest#rejectsALongTitle becomes "Rejects a long title". */
    static String words(String id) {
        String text = id.substring(id.indexOf('#') + 1).replace('_', ' ')
                .replaceAll("(?<=[a-z0-9])(?=[A-Z])|(?<=[A-Z])(?=[A-Z][a-z])", " ").toLowerCase(Locale.ROOT);
        return text.isEmpty() ? id : text.substring(0, 1).toUpperCase(Locale.ROOT) + text.substring(1);
    }

    private Profile profile(String id) {
        Profile profile = profiles.get(id);
        if (profile == null) {
            throw new IllegalArgumentException("There is no stack " + id + " in the folder stacks");
        }
        return profile;
    }

    private static List<String> classes(Path folder) throws IOException {
        return Archives.files(folder).stream().map(f -> f.substring(f.lastIndexOf('/') + 1).replaceFirst("\\..*", ""))
                .toList();
    }

    private static void copy(Path from, Path to) throws IOException {
        for (String file : Archives.files(from)) {
            Files.createDirectories(to.resolve(file).getParent());
            Files.copy(from.resolve(file), to.resolve(file), StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private static String end(String log) {
        return log.length() <= 4000 ? log : "…" + log.substring(log.length() - 4000);
    }
}
