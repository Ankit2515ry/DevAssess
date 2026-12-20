package dev.devassess.agent;

import com.github.dockerjava.api.DockerClient;
import com.github.dockerjava.api.exception.DockerException;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpUpgradeHandler;
import jakarta.servlet.http.WebConnection;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Passes an HTTP request on to a program in a sandbox (design 03 §11). Only preview-proxy calls
 * this; it has already checked the preview address.
 *
 * <p>Three values travel in headers of our own, because the request between preview-proxy and this
 * agent needs the normal ones itself: Rj-Target (path and query), Rj-Host and Rj-Authorization.
 * Our own errors have the header Rj-Error, so they cannot be confused with an answer of the program.
 */
@RestController
class PortController {

    private static final Logger log = LoggerFactory.getLogger(PortController.class);
    private static final int PARALLEL = 20;   // per sandbox; each connection needs 3 processes there
    private static final long FIRST_BYTE_MS = 60_000;
    private static final long NEXT_BYTE_MS = 600_000;

    /** These describe one connection, not the message, so they are not passed on (RFC 9110 §7.6.1). */
    private static final Set<String> CONNECTION_HEADERS = Set.of("connection", "keep-alive", "proxy-connection",
            "te", "trailer", "transfer-encoding", "upgrade", "expect", "content-length", "host", "authorization");

    private final DockerClient docker;
    private final Sandboxes sandboxes;
    private final Activity activity;
    private final ConcurrentHashMap<UUID, Semaphore> connections = new ConcurrentHashMap<>();

    PortController(@Qualifier("streamingDocker") DockerClient docker, Sandboxes sandboxes, Activity activity) {
        this.docker = docker;
        this.sandboxes = sandboxes;
        this.activity = activity;
    }

    @RequestMapping("/v1/sandboxes/{id}/ports/{port}")
    void forward(@PathVariable UUID id, @PathVariable int port, HttpServletRequest request,
            HttpServletResponse response) throws IOException, ServletException, InterruptedException {
        String target = request.getHeader("Rj-Target");
        if (port < 1 || port > 65535 || target == null || !target.startsWith("/")
                || !target.chars().allMatch(c -> c > 32 && c < 127)) {
            refuse(response, 400, "BAD_REQUEST");
            return;
        }
        if (!sandboxes.isRunning(id)) {
            connections.remove(id);
            refuse(response, 404, "SANDBOX_NOT_FOUND");
            return;
        }
        activity.touch(id);
        Semaphore free = connections.computeIfAbsent(id, sandbox -> new Semaphore(PARALLEL));
        if (!free.tryAcquire(10, TimeUnit.SECONDS)) {
            refuse(response, 503, "TOO_MANY_CONNECTIONS");
            return;
        }
        boolean upgraded = false;
        Tunnel tunnel = null;
        try {
            tunnel = new Tunnel(docker, id, sandboxes.user(), port);
            upgraded = exchange(tunnel, target, request, response, free);
        } catch (DockerException e) {
            refuse(response, 502, "SANDBOX_NOT_REACHABLE");
        } finally {
            if (!upgraded) {
                free.release();
                if (tunnel != null) {
                    tunnel.close();
                }
            }
        }
    }

    /** @return true if the connection stays open as a WebSocket */
    private boolean exchange(Tunnel tunnel, String target, HttpServletRequest request, HttpServletResponse response,
            Semaphore free) throws IOException, ServletException {
        boolean upgrade = request.getHeader("Upgrade") != null;
        tunnel.timeout(FIRST_BYTE_MS);
        AppResponse answer;
        try {
            try {
                send(tunnel.output(), target, upgrade, request);
            } catch (IOException e) {
                // The program may answer before it has read everything, for example "413 too large"
                log.debug("The request was not read completely: {}", e.toString());
            }
            answer = AppResponse.read(tunnel.input(), request.getMethod().equals("HEAD"));
        } catch (java.net.SocketTimeoutException e) {
            refuse(response, 504, "NO_ANSWER");
            return false;
        } catch (AppResponse.BadResponse e) {
            refuse(response, 502, "NOT_HTTP");
            return false;
        }
        if (answer == null) {
            refuse(response, 502, tunnel.nothingListens() ? "NOTHING_LISTENS" : "NO_ANSWER");
            return false;
        }
        response.setStatus(answer.status());
        for (AppResponse.Header header : answer.headers()) {
            String name = header.name().toLowerCase(java.util.Locale.ROOT);
            boolean length = name.equals("content-length") && (answer.body() != null
                    || request.getMethod().equals("HEAD"));
            boolean webSocket = answer.status() == 101 && (name.equals("upgrade") || name.equals("connection"));
            if ((!CONNECTION_HEADERS.contains(name) || length || webSocket) && !name.startsWith("rj-")
                    && !name.equals("date")) {
                response.addHeader(header.name(), header.value());
            }
        }
        if (answer.status() == 101) {
            if (!upgrade) {
                throw new AppResponse.BadResponse("An upgrade that nobody asked for");
            }
            tunnel.timeout(Long.MAX_VALUE);
            request.upgrade(WebSocketBridge.class).connect(tunnel, free);
            return true;
        }
        if (answer.body() != null) {
            tunnel.timeout(NEXT_BYTE_MS);
            boolean streaming = answer.header("Content-Length") == null;
            copy(answer.body(), response.getOutputStream(), streaming);
        }
        return false;
    }

    private static void send(OutputStream out, String target, boolean upgrade, HttpServletRequest request)
            throws IOException {
        StringBuilder head = new StringBuilder(request.getMethod()).append(' ').append(target).append(" HTTP/1.1\r\n");
        String host = request.getHeader("Rj-Host");
        head.append("Host: ").append(host == null ? "localhost" : host).append("\r\n");
        if (request.getHeader("Rj-Authorization") != null) {
            head.append("Authorization: ").append(request.getHeader("Rj-Authorization")).append("\r\n");
        }
        for (String name : Collections.list(request.getHeaderNames())) {
            String lower = name.toLowerCase(java.util.Locale.ROOT);
            if (!CONNECTION_HEADERS.contains(lower) && !lower.startsWith("rj-")) {
                for (String value : Collections.list(request.getHeaders(name))) {
                    head.append(name).append(": ").append(value).append("\r\n");
                }
            }
        }
        // One connection per request, so the end of the answer is always clear
        head.append(upgrade ? "Connection: Upgrade\r\nUpgrade: " + request.getHeader("Upgrade") + "\r\n"
                : "Connection: close\r\n");
        long length = request.getContentLengthLong();
        boolean chunked = length < 0 && request.getHeader("Transfer-Encoding") != null;
        if (length >= 0) {
            head.append("Content-Length: ").append(length).append("\r\n");
        } else if (chunked) {
            head.append("Transfer-Encoding: chunked\r\n");
        }
        out.write(head.append("\r\n").toString().getBytes(StandardCharsets.ISO_8859_1));
        if (length > 0) {
            copy(request.getInputStream(), out, false);
        } else if (chunked) {
            byte[] buffer = new byte[16 * 1024];
            int count;
            while ((count = request.getInputStream().read(buffer)) != -1) {
                if (count > 0) {
                    out.write((Integer.toHexString(count) + "\r\n").getBytes(StandardCharsets.US_ASCII));
                    out.write(buffer, 0, count);
                    out.write("\r\n".getBytes(StandardCharsets.US_ASCII));
                }
            }
            out.write("0\r\n\r\n".getBytes(StandardCharsets.US_ASCII));
        }
    }

    /** @param flush send each part at once, for answers that come little by little */
    private static void copy(InputStream in, OutputStream out, boolean flush) throws IOException {
        byte[] buffer = new byte[16 * 1024];
        int count;
        while ((count = in.read(buffer)) != -1) {
            out.write(buffer, 0, count);
            if (flush) {
                out.flush();
            }
        }
    }

    private static void refuse(HttpServletResponse response, int status, String code) {
        if (!response.isCommitted()) {
            response.reset();
            response.setHeader("Rj-Error", code);
            response.setStatus(status);
        }
    }

    /** After the answer "101 Switching Protocols", both sides just send bytes. We do not read them. */
    public static class WebSocketBridge implements HttpUpgradeHandler {

        private Tunnel tunnel;
        private Semaphore free;

        void connect(Tunnel tunnel, Semaphore free) {
            this.tunnel = tunnel;
            this.free = free;
        }

        @Override
        public void init(WebConnection connection) {
            Thread.ofVirtual().name("preview-in").start(() -> {
                try {
                    copy(connection.getInputStream(), tunnel.output(), false);
                } catch (IOException | RuntimeException e) {
                    // one side is gone
                }
                tunnel.close();
            });
            Thread.ofVirtual().name("preview-out").start(() -> {
                try {
                    copy(tunnel.input(), connection.getOutputStream(), true);
                } catch (IOException | RuntimeException e) {
                    // one side is gone
                }
                tunnel.close();
                free.release();
                try {
                    connection.close();
                } catch (Exception e) {
                    // closed already
                }
            });
        }

        @Override
        public void destroy() {
            tunnel.close();
        }
    }
}
