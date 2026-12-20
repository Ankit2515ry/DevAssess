package dev.devassess.grader;

import com.github.luben.zstd.Zstd;
import dev.devassess.grading.engine.Archives;
import dev.devassess.grading.engine.Folders;
import dev.devassess.grading.engine.GradingEngine;
import dev.devassess.grading.engine.GradingOutcome;
import dev.devassess.grading.engine.GradingRequest;
import dev.devassess.grading.model.ExpectedTest;
import dev.devassess.grading.model.ExpectedTest.Visibility;
import dev.devassess.grading.model.GradingMode;
import dev.devassess.grading.model.Manifest;
import dev.devassess.platform.events.GradingCompletedV1;
import dev.devassess.platform.events.GradingJobRequestedV1;
import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.DirectoryNotEmptyException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;

/** One job from start to end: files from S3, clean room, log to S3. It leaves nothing behind. */
@Component
class JobRunner {

    private static final Logger log = LoggerFactory.getLogger(JobRunner.class);
    private static final int MAX_BUILD_LOG = 64 * 1024;   // an event in Kafka can have 1 MB
    private static final int MAX_NAMES = 100;

    private final GradingEngine engine;
    private final S3Client s3;
    private final GraderProperties grader;
    private final Path jobs;
    private final Path starters;

    JobRunner(GradingEngine engine, S3Client s3, GraderProperties grader) throws IOException {
        this.engine = engine;
        this.s3 = s3;
        this.grader = grader;
        Path data = grader.dataDir().toAbsolutePath().normalize();
        Files.createDirectories(data, PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------")));
        this.jobs = data.resolve("jobs");
        this.starters = Files.createDirectories(data.resolve("starters"));
        Folders.delete(jobs);   // from before a crash
        Files.createDirectories(jobs);
    }

    /** @throws Exception if our platform failed. A bad solution is a normal result, not an exception. */
    GradingCompletedV1 run(GradingJobRequestedV1 job, Consumer<String> progress) throws Exception {
        String id = job.submissionId() + "-" + job.attempt();
        Path folder = jobs.resolve(id);
        Folders.delete(folder);
        Files.createDirectories(folder);
        try {
            Path candidate = folder.resolve("candidate");
            unpack(grader.s3().workspacesBucket(), job.archive(), candidate, folder);
            Path hidden = folder.resolve("hidden");
            unpack(grader.s3().hiddenBucket(), job.hiddenTests(), hidden, folder);

            var commands = job.commands();
            GradingMode mode = GradingMode.valueOf(commands.mode());
            var app = job.app() == null ? null : new Manifest.App(job.app().port(), job.app().healthPath(),
                    job.app().startTimeoutSeconds());
            GradingOutcome outcome = engine.grade(new GradingRequest(id, job.imageDigest(), grader.memoryMb(),
                    job.editable(), job.deny(), new Manifest.Grading(mode, null, commands.build(), commands.test(),
                            commands.start(), commands.reports(), commands.timeoutSeconds()),
                    starter(job.starter(), folder), candidate,
                    mode.inProcess() ? hidden.resolve(job.stackProfile()) : null,
                    mode.blackBox() ? hidden.resolve("blackbox") : null, job.runnerImageDigest(), app,
                    job.expectedTests().stream().map(JobRunner::expected).toList(), job.canaries()),
                    Files.createDirectories(folder.resolve("engine")), progress);
            return result(job, outcome, storeLog(job, outcome.log()));
        } finally {
            try {
                Folders.delete(folder);
            } catch (IOException e) {
                log.warn("Could not delete {}: {}", folder, e.toString());
            }
        }
    }

    private GradingCompletedV1 result(GradingJobRequestedV1 job, GradingOutcome outcome, String logKey) {
        String build = outcome.buildLog();
        if (build != null && build.length() > MAX_BUILD_LOG) {
            build = "…" + build.substring(build.length() - MAX_BUILD_LOG);
        }
        return new GradingCompletedV1(job.submissionId(), job.attempt(), outcome.result().name(), outcome.phases(),
                outcome.tests().stream().map(t -> new GradingCompletedV1.Test(t.id(), t.status().name(),
                        t.durationMs(), t.message())).toList(),
                first(outcome.ignoredFiles()), first(outcome.integrity().canariesPassed()),
                first(outcome.integrity().missing()), first(outcome.integrity().unexpected()), build, logKey,
                grader.host(), job.imageDigest(), grader.version());
    }

    /** The same starter is needed for many submissions, so it stays on this computer. */
    private Path starter(GradingJobRequestedV1.File file, Path folder) throws IOException {
        Path known = starters.resolve(file.sha256());
        if (!Files.isDirectory(known)) {
            Path prepared = folder.resolve("starter-" + UUID.randomUUID());
            unpack(grader.s3().contentBucket(), file, prepared, folder);
            try {
                Files.move(prepared, known);   // one atomic step, so nobody sees half a starter
            } catch (FileAlreadyExistsException | DirectoryNotEmptyException e) {
                // another slot was faster
            }
        }
        return known;
    }

    private void unpack(String bucket, GradingJobRequestedV1.File file, Path target, Path folder) throws IOException {
        Path archive = folder.resolve("archive-" + UUID.randomUUID());
        s3.getObject(request -> request.bucket(bucket).key(file.key()), archive);
        if (!Archives.sha256(archive).equals(file.sha256())) {
            throw new IOException("Wrong checksum: " + file.key());
        }
        try (InputStream in = Files.newInputStream(archive)) {
            Archives.unpack(in, target);
        }
        Files.delete(archive);
    }

    private String storeLog(GradingJobRequestedV1 job, String text) {
        String key = "grading/" + job.submissionId() + "/" + job.attempt() + "/log.txt.zst";
        try {
            s3.putObject(request -> request.bucket(grader.s3().artifactsBucket()).key(key),
                    RequestBody.fromBytes(Zstd.compress(text.getBytes(StandardCharsets.UTF_8))));
            return key;
        } catch (RuntimeException e) {
            log.warn("The log of submission {} is lost: {}", job.submissionId(), e.toString());
            return null;   // the result matters more
        }
    }

    /** The engine needs only the ids. submission-service knows the rest and computes the score. */
    private static ExpectedTest expected(String id) {
        return new ExpectedTest(id, Visibility.HIDDEN, null, BigDecimal.ZERO, null);
    }

    private static List<String> first(List<String> names) {
        return names.size() <= MAX_NAMES ? names : names.subList(0, MAX_NAMES);
    }
}
