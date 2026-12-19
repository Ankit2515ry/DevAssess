package dev.devassess.agent;

import com.github.dockerjava.api.DockerClient;
import com.github.dockerjava.api.async.ResultCallback;
import com.github.dockerjava.api.model.Frame;
import dev.devassess.platform.web.ApiException;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.CharsetDecoder;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Runs the tests that the candidate may see (design 03 §10). The result is only feedback: the
 * candidate could change it, so it never counts for the score.
 */
@Component
class VisibleTests {

    private static final Logger log = LoggerFactory.getLogger(VisibleTests.class);
    private static final int LIMIT_SECONDS = 300;
    private static final int MAX_OUTPUT = 512 * 1024;   // characters per run
    private static final int MAX_CHUNK = 16 * 1024;
    private static final List<String> REPORT_FOLDERS = List.of("target/surefire-reports", ".rj/reports");

    /** The newest run of a sandbox. Streams that open later get its output and result too. */
    private static final class Run {

        private final UUID id;
        private final StringBuilder output = new StringBuilder();   // guarded by this
        private Map<String, Object> result;                         // guarded by this

        private Run(UUID id) {
            this.id = id;
        }
    }

    private final ConcurrentHashMap<UUID, Run> runs = new ConcurrentHashMap<>();
    private final DockerClient docker;
    private final Sandboxes sandboxes;
    private final WorkspaceFiles files;
    private final StreamHub hub;

    VisibleTests(@Qualifier("streamingDocker") DockerClient docker, Sandboxes sandboxes, WorkspaceFiles files,
            StreamHub hub) {
        this.docker = docker;
        this.sandboxes = sandboxes;
        this.files = files;
        this.hub = hub;
    }

    /** Returns at once. A run that is still going on is cancelled. */
    void run(UUID sandbox, UUID runId, String command) {
        if (!sandboxes.isRunning(sandbox)) {
            throw new ApiException(HttpStatus.NOT_FOUND, "SANDBOX_NOT_FOUND", "Sandbox not found",
                    "The sandbox does not run.");
        }
        Run run = new Run(runId);
        Run old = runs.put(sandbox, run);
        Thread.ofVirtual().name("tests-" + runId).start(() -> {
            try {
                if (old != null) {
                    cancel(sandbox, old);
                }
                execute(sandbox, run, command);
            } catch (Exception e) {
                log.warn("Test run {} of sandbox {}: {}", runId, sandbox, e.toString());
                finish(sandbox, run, List.of(), "ERROR");
            }
        });
    }

    /** For a stream that opens during or after a run, for example after a reload of the page. */
    void replay(UUID sandbox, Stream stream) {
        Run run = runs.get(sandbox);
        if (run != null) {
            synchronized (run) {
                stream.send(Map.of("type", "test.output", "runId", run.id, "chunk", run.output.toString(),
                        "replay", true));
                if (run.result != null) {
                    stream.send(run.result);
                }
            }
        }
    }

    @Scheduled(fixedDelay = 60_000)
    void forgetOldSandboxes() {
        for (UUID sandbox : runs.keySet()) {
            if (!sandboxes.isRunning(sandbox)) {
                runs.remove(sandbox);
            }
        }
    }

    private void execute(UUID sandbox, Run run, String command) throws Exception {
        for (String folder : REPORT_FOLDERS) {
            try {
                files.delete(sandbox, folder, null);   // reports of an older run
            } catch (ApiException e) {
                // there are none
            }
        }
        output(sandbox, run, "$ " + command + "\n");
        // "timeout" runs the command in its own process group and stops the whole group
        String exec = docker.execCreateCmd(Sandboxes.name(sandbox)).withUser(sandboxes.user())
                .withAttachStdout(true).withAttachStderr(true)
                .withCmd("sh", "-c", "echo $$ > " + pidFile(run) + "; exec timeout -k 5 " + LIMIT_SECONDS
                        + " sh -c \"$1\"", "tests", command)
                .exec().getId();
        CharsetDecoder decoder = StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPLACE).onUnmappableCharacter(CodingErrorAction.REPLACE);
        ByteBuffer rest = ByteBuffer.allocate(128 * 1024);
        boolean ended = docker.execStartCmd(exec).exec(new ResultCallback.Adapter<Frame>() {
            @Override
            public void onNext(Frame frame) {
                // A letter such as "é" can be split over two frames. The decoder keeps its first half.
                byte[] bytes = frame.getPayload();
                for (int from = 0; from < bytes.length; ) {
                    int length = Math.min(bytes.length - from, rest.remaining());
                    rest.put(bytes, from, length).flip();
                    CharBuffer text = CharBuffer.allocate(rest.remaining() + 1);
                    decoder.decode(rest, text, false);
                    rest.compact();
                    output(sandbox, run, text.flip().toString());
                    from += length;
                }
            }
        }).awaitCompletion(LIMIT_SECONDS + 30, TimeUnit.SECONDS);
        Long exit = ended ? docker.inspectExecCmd(exec).exec().getExitCodeLong() : Long.valueOf(124);
        List<byte[]> reports = new ArrayList<>();
        for (String folder : REPORT_FOLDERS) {
            reports.addAll(files.readAll(sandbox, folder, ".xml", 200));
        }
        finish(sandbox, run, TestReports.parse(reports), exit != null && exit == 124 ? "TIMEOUT" : "FINISHED");
    }

    private void output(UUID sandbox, Run run, String text) {
        synchronized (run) {
            if (runs.get(sandbox) != run || run.output.length() >= MAX_OUTPUT) {
                return;
            }
            String part = text;
            if (run.output.length() + text.length() >= MAX_OUTPUT) {
                part = text.substring(0, MAX_OUTPUT - run.output.length());
                run.output.append(part).append("\n… more output was left out\n");
                part += "\n… more output was left out\n";
            } else {
                run.output.append(part);
            }
            for (int from = 0; from < part.length(); from += MAX_CHUNK) {
                hub.send(sandbox, Map.of("type", "test.output", "runId", run.id,
                        "chunk", part.substring(from, Math.min(part.length(), from + MAX_CHUNK))));
            }
        }
    }

    private void finish(UUID sandbox, Run run, List<TestReports.TestCase> tests, String outcome) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("type", "test.result");
        result.put("runId", run.id);
        result.put("outcome", outcome);
        result.put("passed", tests.stream().filter(t -> t.status().equals("PASSED")).count());
        result.put("failed", tests.stream().filter(t -> t.status().equals("FAILED")).count());
        result.put("tests", tests);
        synchronized (run) {
            run.result = result;
            if (runs.get(sandbox) == run) {   // otherwise a newer run has replaced it
                hub.send(sandbox, result);
            }
        }
    }

    private void cancel(UUID sandbox, Run old) {
        synchronized (old) {
            if (old.result != null) {
                return;
            }
        }
        sandboxes.execute(sandbox, "sh", "-c", """
                for i in 1 2 3 4 5 6 7 8 9 10; do [ -s "$1" ] && break; sleep 0.1; done
                pid=$(cat "$1") && kill "$pid"
                for i in $(seq 40); do kill -0 "$pid" || break; sleep 0.1; done
                """, "cancel", pidFile(old));
    }

    private static String pidFile(Run run) {
        return "/tmp/.tests-" + run.id;
    }
}
