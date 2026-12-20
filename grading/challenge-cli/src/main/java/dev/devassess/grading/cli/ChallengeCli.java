package dev.devassess.grading.cli;

import dev.devassess.grading.cli.StackProfiles.Profile;
import dev.devassess.grading.engine.Containers;
import dev.devassess.grading.engine.GradingEngine;
import dev.devassess.grading.engine.GradingOutcome;
import dev.devassess.grading.model.ExpectedTest;
import dev.devassess.grading.model.ExpectedTest.Visibility;
import dev.devassess.grading.model.InvalidManifest;
import dev.devassess.grading.model.Score;
import dev.devassess.grading.model.TestResult;
import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.function.Function;
import java.util.stream.Collectors;
import picocli.CommandLine;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;
import picocli.CommandLine.Parameters;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** The tool of challenge authors. dev/challenge.sh starts it with the settings from dev/.env. */
@Command(name = "dev/challenge.sh", description = "Checks, grades and publishes challenges.",
        subcommands = {ChallengeCli.Validate.class, ChallengeCli.Grade.class, ChallengeCli.Publish.class},
        mixinStandardHelpOptions = true)
public final class ChallengeCli {

    public static void main(String[] arguments) {
        CommandLine commands = new CommandLine(new ChallengeCli());
        commands.setExecutionExceptionHandler((e, command, result) -> {
            command.getErr().println("Failed: " + (e.getMessage() == null ? e : e.getMessage()));
            return 1;
        });
        System.exit(commands.execute(arguments));
    }

    /** What all commands need. */
    abstract static class Base implements Callable<Integer> {

        @Option(names = "--challenges", description = "Folder with the challenges", defaultValue = "dev/challenges")
        Path challenges;
        @Option(names = "--stacks", description = "Folder with the stacks", defaultValue = "stacks")
        Path stacks;
        @Option(names = "--build", description = "Folder for temporary files", defaultValue = "dev/.build")
        Path build;
        @Option(names = "--runtime", description = "runc or runsc", defaultValue = "runc")
        String runtime;
        @Option(names = "--memory", description = "Megabytes for each container", defaultValue = "2048")
        int memoryMb;

        Map<String, Profile> profiles;
        Validation validation;

        abstract int run() throws IOException;

        @Override
        public Integer call() throws IOException {
            build = build.toAbsolutePath().normalize();
            try (Containers containers = new Containers(runtime)) {
                profiles = StackProfiles.read(stacks, containers);
                validation = new Validation(new GradingEngine(containers), profiles, build, memoryMb, System.out);
                return run();
            }
        }

        ChallengePackage read(String slug) throws IOException {
            Path folder = challenges.toAbsolutePath().normalize().resolve(slug);
            if (!Files.exists(folder.resolve("challenge.config.json"))) {
                throw new IOException("There is no file " + folder.resolve("challenge.config.json"));
            }
            return ChallengePackage.read(folder, build.resolve("packages").resolve(slug));
        }

        List<String> slugs(List<String> chosen) throws IOException {
            if (!chosen.equals(List.of("all"))) {
                return chosen;
            }
            List<String> all = new ArrayList<>();
            try (DirectoryStream<Path> folders = Files.newDirectoryStream(challenges,
                    folder -> Files.exists(folder.resolve("challenge.config.json")))) {
                folders.forEach(folder -> all.add(folder.getFileName().toString()));
            }
            all.sort(null);
            return all;
        }

        /** @return null if there are problems; they are printed */
        Validation.Report validate(ChallengePackage challenge, boolean again) throws IOException {
            Validation.Report report = validation.run(challenge, again);
            String slug = challenge.manifest().slug();
            if (report.ok()) {
                System.out.println(slug + ": VALID");
                return report;
            }
            System.out.println(slug + ": NOT VALID");
            report.problems().forEach(problem -> System.out.println("  - " + problem));
            return null;
        }
    }

    @Command(name = "validate", description = "Runs the starter and the reference solution in containers.",
            mixinStandardHelpOptions = true)
    static final class Validate extends Base {

        @Parameters(arity = "1..*", description = "Slugs, or: all")
        List<String> slugs;
        @Option(names = "--again", description = "Validate also if nothing changed")
        boolean again;

        @Override
        int run() throws IOException {
            int failed = 0;
            for (String slug : slugs(slugs)) {
                try {
                    failed += validate(read(slug), again) == null ? 1 : 0;
                } catch (InvalidManifest e) {
                    System.out.println(slug + ": NOT VALID\n  - " + e.getMessage());
                    failed++;
                }
            }
            return failed == 0 ? 0 : 1;
        }
    }

    @Command(name = "grade", description = "Grades a folder like a submission.", mixinStandardHelpOptions = true)
    static final class Grade extends Base {

        @Parameters(index = "0", description = "Slug of the challenge")
        String slug;
        @Parameters(index = "1", description = "Folder with the solution")
        Path solution;
        @Option(names = "--stack", description = "Stack profile, if the challenge has several")
        String stack;

        @Override
        int run() throws IOException {
            ChallengePackage challenge = read(slug);
            var known = challenge.manifest().stacks().keySet();
            if (stack == null && known.size() == 1) {
                stack = known.iterator().next();
            }
            if (stack == null || !known.contains(stack)) {
                throw new IOException("Choose a stack with --stack: " + String.join(", ", known));
            }
            Validation.Report report = validate(challenge, false);
            if (report == null) {
                return 1;
            }
            List<ExpectedTest> expected = report.stacks().get(stack).expectedTests();
            GradingOutcome outcome = validation.grade(challenge, stack, solution.toAbsolutePath(), expected);
            Map<String, TestResult> results = outcome.tests().stream()
                    .collect(Collectors.toMap(TestResult::id, Function.identity()));
            System.out.println("\nResult: " + outcome.result());
            if (outcome.buildLog() != null) {
                System.out.println(outcome.buildLog());
            }
            for (ExpectedTest test : expected) {
                if (test.visibility() != Visibility.CANARY) {
                    System.out.printf("  %-8s %-12s %s%n", results.get(test.id()).status(), test.category(),
                            test.displayName());
                }
            }
            Score score = Score.of(challenge.manifest().scoring().categories(), expected, outcome.tests());
            score.categories().forEach((category, points) -> System.out.println("  " + category + ": " + points));
            System.out.println("Score: " + score.total() + " of " + score.max());
            if (!outcome.ignoredFiles().isEmpty()) {
                System.out.println("Not graded: " + String.join(", ", outcome.ignoredFiles()));
            }
            if (!outcome.integrity().canariesPassed().isEmpty()) {
                System.out.println("Somebody changed the results: " + outcome.integrity().canariesPassed());
            }
            return 0;
        }
    }

    @Command(name = "publish", description = "Validates, uploads and publishes.", mixinStandardHelpOptions = true)
    static final class Publish extends Base {

        @Parameters(arity = "1..*", description = "Slugs, or: all")
        List<String> slugs;
        @Option(names = "--reason", defaultValue = "Published from the command line",
                description = "Why there are new hidden tests")
        String reason;
        @Option(names = "--max-sandbox-memory", defaultValue = "65536",
                description = "Upper limit for the memory of a sandbox, in megabytes")
        int maxSandboxMb;

        @Override
        int run() throws IOException {
            // First all validations: either everything is published or nothing
            Map<ChallengePackage, Validation.Report> valid = new LinkedHashMap<>();
            for (String slug : slugs(slugs)) {
                ChallengePackage challenge = read(slug);
                Validation.Report report = validate(challenge, false);
                if (report == null) {
                    return 1;
                }
                valid.put(challenge, report);
            }
            try (Platform platform = new Platform(System.getenv())) {
                platform.createBuckets();
                for (Profile p : profiles.values()) {
                    int limit = Math.min(p.limitMb(), maxSandboxMb);
                    platform.call("PUT", "/internal/v1/stack-profiles/" + p.id(), Map.of("imageDigest", p.image(),
                            "reservationMb", Math.min(p.reservationMb(), limit * 3 / 4), "limitMb", limit,
                            "visibleTestCommand", p.visibleTestCommand()));
                }
                for (var entry : valid.entrySet()) {
                    publish(platform, entry.getKey(), entry.getValue());
                }
            }
            return 0;
        }

        private void publish(Platform platform, ChallengePackage challenge, Validation.Report report)
                throws IOException {
            String slug = challenge.manifest().slug();
            // The hash is part of every name, so a file in S3 never changes its content
            String ticket = "challenges/" + slug + "/ticket-" + challenge.ticket().sha256() + ".md";
            platform.upload(Platform.CONTENT, ticket, challenge.ticket().file());
            List<Map<String, Object>> stacks = new ArrayList<>();
            for (var starter : challenge.starters().entrySet()) {
                String key = "challenges/" + slug + "/starter-" + starter.getValue().sha256() + ".tar.zst";
                platform.upload(Platform.CONTENT, key, starter.getValue().file());
                var stack = challenge.manifest().stacks().get(starter.getKey());
                stacks.add(Map.of("stackProfile", starter.getKey(), "starterKey", key, "starterSha256",
                        starter.getValue().sha256(), "gradingMode", stack.grading().mode(), "editable",
                        stack.editable(), "deny", stack.deny()));
            }
            String hidden = "challenges/" + slug + "/hidden-" + challenge.hidden().sha256() + ".tar.zst";
            platform.upload(Platform.HIDDEN, hidden, challenge.hidden().file());
            String reportKey = "validation/" + slug + "/" + report.key() + ".json";
            platform.upload(Platform.ARTIFACTS, reportKey, new JsonMapper().writeValueAsString(report));

            Map<String, List<ExpectedTest>> expected = report.stacks().entrySet().stream()
                    .collect(Collectors.toMap(Map.Entry::getKey, e -> e.getValue().expectedTests()));
            JsonNode version = platform.call("POST", "/internal/v1/challenges/" + slug + "/versions", Map.of(
                    "contentHash", challenge.contentHash(), "sourceCommit", commit(challenge.folder()),
                    "manifest", challenge.manifestJson(), "ticketKey", ticket, "stacks", stacks,
                    "grader", Map.of("hiddenTestsKey", hidden, "hiddenTestsSha256", challenge.hidden().sha256(),
                            "expectedTests", expected, "validationReportKey", reportKey, "reason", reason)));
            platform.call("POST", "/internal/v1/challenge-versions/" + version.get("versionId").asString()
                    + ":publish", null);
            System.out.printf("%s: published version %s, grader revision %s%s%n", slug,
                    version.get("version").asString(), version.get("graderRevision").asString(),
                    version.get("changed").asBoolean() ? "" : " (no change)");
        }

        private static String commit(Path folder) {
            try {
                Process git = new ProcessBuilder("git", "-C", folder.toString(), "rev-parse", "HEAD")
                        .redirectError(ProcessBuilder.Redirect.DISCARD).start();
                String commit = new String(git.getInputStream().readAllBytes()).trim();
                return commit.matches("[0-9a-f]{40}") ? commit : "0".repeat(40);
            } catch (IOException e) {
                return "0".repeat(40);   // git is not installed
            }
        }
    }
}
