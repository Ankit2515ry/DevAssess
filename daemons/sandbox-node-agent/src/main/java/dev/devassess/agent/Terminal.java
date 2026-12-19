package dev.devassess.agent;

import com.github.dockerjava.api.DockerClient;
import com.github.dockerjava.api.async.ResultCallback;
import com.github.dockerjava.api.exception.DockerException;
import com.github.dockerjava.api.model.Frame;
import java.io.InputStream;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * One terminal of a sandbox, shown in one stream (design 03 §9).
 *
 * <p>The shell does not belong to this object. It runs inside tmux, a program in the container that
 * keeps shells alive while nobody looks at them. We only attach to it, so after a lost connection
 * the next Terminal shows the same shell again.
 */
class Terminal {

    private static final Logger log = LoggerFactory.getLogger(Terminal.class);
    private static final int CHUNK = 16 * 1024;
    private static final int PAUSE_MS = 16;   // at most one chunk each 16 ms: about 1 MB per second

    private final DockerClient docker;
    private final Stream stream;
    private final int number;
    private final Input input = new Input();
    private final byte[] output = new byte[CHUNK];
    private final String exec;
    private int waiting;        // bytes in output; guarded by output
    private boolean closed;     // guarded by output

    /** @param onExit called with the exit code when the shell has ended or another stream took it */
    Terminal(DockerClient docker, UUID sandbox, String user, Stream stream, int number, int columns, int rows,
            java.util.function.IntConsumer onExit) {
        this.docker = docker;
        this.stream = stream;
        this.number = number;
        // A: attach if it exists. D: detach an older connection, for example from before a reload.
        this.exec = docker.execCreateCmd(Sandboxes.name(sandbox))
                .withUser(user).withTty(true)
                .withAttachStdin(true).withAttachStdout(true).withAttachStderr(true)
                .withEnv(List.of("TERM=xterm-256color", "HOME=/home/runner"))
                .withCmd("tmux", "-u", "start-server", ";",
                        "set-option", "-g", "history-limit", "10000", ";",
                        "set-option", "-g", "status", "off", ";",
                        "set-option", "-g", "mouse", "on", ";",        // the wheel scrolls the history
                        "set-option", "-g", "escape-time", "10", ";",
                        "set-option", "-g", "default-terminal", "tmux-256color", ";",
                        "new-session", "-A", "-D", "-s", "t" + number)
                .exec().getId();
        docker.execStartCmd(exec).withTty(true).withStdIn(input).exec(new ResultCallback.Adapter<Frame>() {
            @Override
            public void onNext(Frame frame) {
                add(frame.getPayload());
            }

            @Override
            public void onError(Throwable error) {
                log.debug("Terminal {} of {}: {}", number, sandbox, error.toString());
                finish(onExit);
            }

            @Override
            public void onComplete() {
                finish(onExit);
            }
        });
        Thread.ofVirtual().name("terminal-output").start(this::sendOutput);
        resize(columns, rows);
    }

    void type(byte[] bytes) {
        input.add(bytes);
    }

    void resize(int columns, int rows) {
        for (int attempt = 0; attempt < 20; attempt++) {
            try {
                docker.resizeExecCmd(exec).withSize(rows, columns).exec();
                return;
            } catch (DockerException e) {
                // Docker needs a moment until the program runs. Or it has ended already.
                try {
                    Thread.sleep(50);
                } catch (InterruptedException stop) {
                    Thread.currentThread().interrupt();
                    return;
                }
            }
        }
    }

    /** Stops looking at the shell. The shell itself continues. */
    void close() {
        input.add(Input.END);
        synchronized (output) {
            closed = true;
            output.notifyAll();
        }
    }

    private void finish(java.util.function.IntConsumer onExit) {
        boolean byItself;
        synchronized (output) {
            while (waiting > 0 && !closed) {
                waitForOutput();   // first send the last words of the shell
            }
            byItself = !closed;
        }
        close();
        if (byItself) {
            int code = 0;
            try {
                Long exit = docker.inspectExecCmd(exec).exec().getExitCodeLong();
                code = exit == null ? 0 : exit.intValue();
            } catch (DockerException e) {
                // the container is gone
            }
            onExit.accept(code);
        }
    }

    /** Waits while the buffer is full. Docker then waits too, and so does the program in the shell. */
    private void add(byte[] bytes) {
        int from = 0;
        synchronized (output) {
            while (from < bytes.length && !closed) {
                int length = Math.min(bytes.length - from, CHUNK - waiting);
                if (length == 0) {
                    waitForOutput();
                    continue;
                }
                System.arraycopy(bytes, from, output, waiting, length);
                waiting += length;
                from += length;
                output.notifyAll();
            }
        }
    }

    private void sendOutput() {
        byte[] chunk = new byte[CHUNK];
        while (true) {
            int length;
            synchronized (output) {
                while (waiting == 0 && !closed) {
                    waitForOutput();
                }
                if (waiting == 0) {
                    return;
                }
                length = waiting;
                System.arraycopy(output, 0, chunk, 0, length);
            }
            stream.sendOutput(number, chunk, length);
            synchronized (output) {
                // More may have arrived behind the part that we just sent
                System.arraycopy(output, length, output, 0, waiting - length);
                waiting -= length;
                output.notifyAll();
            }
            try {
                Thread.sleep(PAUSE_MS);
            } catch (InterruptedException e) {
                return;
            }
        }
    }

    private void waitForOutput() {
        try {
            output.wait();
        } catch (InterruptedException e) {
            closed = true;
        }
    }

    /** Hands the typed bytes to the Docker library, which reads them in its own thread. */
    private static class Input extends InputStream {

        static final byte[] END = {};

        private final BlockingQueue<byte[]> queue = new ArrayBlockingQueue<>(256);
        private byte[] current = {};
        private int position;

        void add(byte[] bytes) {
            if (bytes.length == 0 && bytes != END) {
                return;
            }
            try {
                // A program that does not read its input must not block the whole connection
                if (!queue.offer(bytes, 2, TimeUnit.SECONDS) && bytes == END) {
                    queue.clear();
                    queue.add(END);
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }

        @Override
        public int read() {
            byte[] one = new byte[1];
            return read(one, 0, 1) == -1 ? -1 : one[0] & 0xff;
        }

        @Override
        public int read(byte[] target, int offset, int length) {
            if (position == current.length) {
                if (current == END) {
                    return -1;
                }
                try {
                    current = queue.take();
                } catch (InterruptedException e) {
                    current = END;
                }
                position = 0;
                if (current == END) {
                    return -1;
                }
            }
            int count = Math.min(length, current.length - position);
            System.arraycopy(current, position, target, offset, count);
            position += count;
            return count;
        }
    }
}
