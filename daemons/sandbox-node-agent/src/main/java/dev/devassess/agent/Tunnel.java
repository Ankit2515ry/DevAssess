package dev.devassess.agent;

import com.github.dockerjava.api.DockerClient;
import com.github.dockerjava.api.async.ResultCallback;
import com.github.dockerjava.api.exception.DockerException;
import com.github.dockerjava.api.model.Frame;
import com.github.dockerjava.api.model.StreamType;
import java.io.Closeable;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * A connection to a program in a sandbox, although the container has no network (ADR-032).
 *
 * <p>Inside every container there is still "localhost". So we start a small helper in the container
 * that connects to the port there, and we talk to the helper through its standard input and output,
 * like "ssh host nc localhost 8000". bash can open such a connection by itself: /dev/tcp.
 */
class Tunnel implements Closeable {

    private static final Logger log = LoggerFactory.getLogger(Tunnel.class);
    private static final int NOTHING_LISTENS = 7;

    /** Programs listen on the IPv4 or the IPv6 address. When one direction ends, everything ends. */
    private static final String HELPER = """
            { exec 3<>"/dev/tcp/127.0.0.1/$1" || exec 3<>"/dev/tcp/::1/$1" || exit 7; } 2>/dev/null
            cat <&3 & cat <&0 >&3 &
            wait -n
            kill $(jobs -p) 2>/dev/null
            """;

    private final Pipe toApp = new Pipe();
    private final Pipe fromApp = new Pipe();
    private final DockerClient docker;
    private final String exec;
    private final ResultCallback.Adapter<Frame> connection;

    Tunnel(DockerClient docker, UUID sandbox, String user, int port) {
        this.docker = docker;
        this.exec = docker.execCreateCmd(Sandboxes.name(sandbox)).withUser(user)
                .withAttachStdin(true).withAttachStdout(true).withAttachStderr(true)
                .withCmd("bash", "-c", HELPER, "tunnel", String.valueOf(port)).exec().getId();
        this.connection = docker.execStartCmd(exec).withStdIn(toApp).exec(new ResultCallback.Adapter<Frame>() {
            @Override
            public void onNext(Frame frame) {
                if (frame.getStreamType() == StreamType.STDOUT || frame.getStreamType() == StreamType.RAW) {
                    try {
                        fromApp.write(frame.getPayload());
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                }
            }

            @Override
            public void onError(Throwable error) {
                log.debug("Tunnel to {}: {}", sandbox, error.toString());
                fromApp.end();
            }

            @Override
            public void onComplete() {
                fromApp.end();
            }
        });
    }

    /** What the program sends. */
    InputStream input() {
        return fromApp;
    }

    /** How long a read from the program may wait. */
    void timeout(long ms) {
        fromApp.timeout(ms);
    }

    /** What the program gets. Every write is sent at once. */
    OutputStream output() {
        return new OutputStream() {
            @Override
            public void write(int b) throws IOException {
                write(new byte[] {(byte) b}, 0, 1);
            }

            @Override
            public void write(byte[] bytes, int offset, int length) throws IOException {
                try {
                    if (!toApp.write(java.util.Arrays.copyOfRange(bytes, offset, offset + length))) {
                        throw new IOException("The program closed the connection");
                    }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new IOException("Interrupted", e);
                }
            }
        };
    }

    /** Ask this when the program sent nothing at all. */
    boolean nothingListens() {
        try {
            for (int i = 0; i < 20; i++) {
                Long code = docker.inspectExecCmd(exec).exec().getExitCodeLong();
                if (code != null) {
                    return code == NOTHING_LISTENS;
                }
                Thread.sleep(50);
            }
        } catch (DockerException e) {
            // the container is gone
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        return false;
    }

    /** The helper sees the end of its input and stops. */
    @Override
    public void close() {
        toApp.close();
        fromApp.close();
        Thread.ofVirtual().start(() -> {
            try {
                Thread.sleep(500);   // let the end of the input arrive first
                connection.close();
            } catch (IOException | InterruptedException e) {
                // it is closed already
            }
        });
    }
}
