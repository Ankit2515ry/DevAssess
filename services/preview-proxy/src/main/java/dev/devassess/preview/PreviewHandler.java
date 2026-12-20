package dev.devassess.preview;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.BodyInserters;
import org.springframework.web.reactive.function.client.ClientResponse;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.reactive.socket.CloseStatus;
import org.springframework.web.reactive.socket.WebSocketHandler;
import org.springframework.web.reactive.socket.WebSocketMessage;
import org.springframework.web.reactive.socket.WebSocketSession;
import org.springframework.web.reactive.socket.client.WebSocketClient;
import org.springframework.web.reactive.socket.server.WebSocketService;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebHandler;
import org.springframework.core.io.buffer.DataBuffer;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

/**
 * Passes a request for a preview on to the sandbox (design 03 §11 and 06 §6).
 *
 * <p>What comes back was written by a candidate, so it may be hostile. It is kept away from our own
 * page by its address: for the browser, a preview is another website.
 */
@Component
class PreviewHandler implements WebHandler {

    private static final Logger log = LoggerFactory.getLogger(PreviewHandler.class);

    /** These belong to one connection, or we set them ourselves. */
    private static final Set<String> NOT_FOR_THE_APP = Set.of("host", "connection", "keep-alive", "proxy-connection",
            "te", "trailer", "transfer-encoding", "upgrade", "authorization", "expect", "content-length");
    private static final Set<String> NOT_FOR_THE_BROWSER = Set.of("connection", "keep-alive", "proxy-connection",
            "te", "trailer", "transfer-encoding", "upgrade", "x-frame-options", "referrer-policy", "x-robots-tag");

    private static final String NOT_FOUND = "This preview does not exist (any more)";

    private final Previews previews;
    private final WebClient agents;
    private final WebSocketClient agentSockets;
    private final WebSocketService browserSockets;
    private final PreviewProperties properties;

    PreviewHandler(Previews previews, WebClient agents, WebSocketClient agentSockets,
            WebSocketService browserSockets, PreviewProperties properties) {
        this.previews = previews;
        this.agents = agents;
        this.agentSockets = agentSockets;
        this.browserSockets = browserSockets;
        this.properties = properties;
    }

    @Override
    public Mono<Void> handle(ServerWebExchange exchange) {
        ServerHttpRequest request = exchange.getRequest();
        HttpHeaders headers = request.getHeaders();
        boolean apiTester = properties.appOrigin().equals(headers.getOrigin());
        if (apiTester) {
            allowOurPage(exchange.getResponse().getHeaders());
            if (request.getMethod() == HttpMethod.OPTIONS
                    && headers.getFirst(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD) != null) {
                return permit(exchange);
            }
        }
        return previews.find(headers.getFirst(HttpHeaders.HOST)).map(java.util.Optional::of)
                .defaultIfEmpty(java.util.Optional.empty())
                .flatMap(agent -> agent.isEmpty() ? page(exchange, HttpStatus.NOT_FOUND, NOT_FOUND,
                                "It ends together with its session. Open the preview again in DevAssess.")
                        : "websocket".equalsIgnoreCase(headers.getUpgrade()) ? webSocket(exchange, agent.get())
                        : forward(exchange, agent.get(), apiTester));
    }

    private Mono<Void> forward(ServerWebExchange exchange, URI agent, boolean apiTester) {
        ServerHttpRequest request = exchange.getRequest();
        HttpHeaders sent = request.getHeaders();
        var call = agents.method(request.getMethod()).uri(agent).headers(headers -> {
            forApp(request, headers);
            if (apiTester) {
                // For the program this is like a request of curl, not one of a foreign website
                headers.remove(HttpHeaders.ORIGIN);
                headers.remove(HttpHeaders.REFERER);
            }
        });
        boolean hasBody = sent.getContentLength() > 0 || sent.getFirst(HttpHeaders.TRANSFER_ENCODING) != null;
        if (hasBody) {
            call.headers(headers -> {
                if (sent.getContentLength() > 0) {
                    headers.setContentLength(sent.getContentLength());
                }
            });
            call.body(BodyInserters.fromDataBuffers(request.getBody()));
        }
        return call.exchangeToMono(answer -> answer(exchange, answer))
                .onErrorResume(e -> {
                    log.debug("Preview: {}", e.toString());
                    return exchange.getResponse().isCommitted() ? Mono.error(e)
                            : page(exchange, HttpStatus.BAD_GATEWAY, "The workspace cannot be reached",
                                    "Please try again in a moment.");
                });
    }

    private Mono<Void> answer(ServerWebExchange exchange, ClientResponse answer) {
        String problem = answer.headers().asHttpHeaders().getFirst("Rj-Error");
        if (problem != null) {
            return answer.releaseBody().then(Mono.defer(() -> explain(exchange, problem)));
        }
        ServerHttpResponse response = exchange.getResponse();
        response.setStatusCode(answer.statusCode());
        answer.headers().asHttpHeaders().forEach((name, values) -> {
            String lower = name.toLowerCase(Locale.ROOT);
            if (NOT_FOR_THE_BROWSER.contains(lower) || lower.startsWith("access-control-")
                    && response.getHeaders().getAccessControlAllowOrigin() != null) {
                return;
            }
            for (String value : values) {
                // A cookie for the whole domain would reach the previews of other people
                response.getHeaders().add(name, lower.equals("set-cookie")
                        ? value.replaceAll("(?i);\\s*domain=[^;]*", "") : value);
            }
        });
        protect(response.getHeaders());
        // Every part is sent at once, for programs that answer little by little
        Flux<DataBuffer> body = answer.bodyToFlux(DataBuffer.class);
        return response.writeAndFlushWith(body.map(Flux::just));
    }

    /** The headers that a program gets, and three of our own for the node agent. */
    private void forApp(ServerHttpRequest request, HttpHeaders headers) {
        request.getHeaders().forEach((name, values) -> {
            String lower = name.toLowerCase(Locale.ROOT);
            if (!NOT_FOR_THE_APP.contains(lower) && !lower.startsWith("rj-") && !lower.startsWith("sec-websocket-")) {
                headers.addAll(name, values);
            }
        });
        headers.setBearerAuth(properties.agentSecret());
        String authorization = request.getHeaders().getFirst(HttpHeaders.AUTHORIZATION);
        if (authorization != null) {
            headers.set("Rj-Authorization", authorization);
        }
        headers.set("Rj-Host", request.getHeaders().getFirst(HttpHeaders.HOST));
        URI uri = request.getURI();
        String path = uri.getRawPath() == null || uri.getRawPath().isEmpty() ? "/" : uri.getRawPath();
        headers.set("Rj-Target", uri.getRawQuery() == null ? path : path + "?" + uri.getRawQuery());
    }

    /**
     * Only our page may show a preview in a frame. The address contains the key, so it must not
     * reach other websites through the Referer header or a search engine.
     */
    private void protect(HttpHeaders headers) {
        headers.add("Content-Security-Policy", "frame-ancestors " + properties.appOrigin());
        // Not "no-referrer": with it, browsers send "Origin: null" for forms, and Django refuses them
        headers.set("Referrer-Policy", "same-origin");
        headers.set("X-Robots-Tag", "noindex, nofollow");
    }

    private void allowOurPage(HttpHeaders headers) {
        headers.setAccessControlAllowOrigin(properties.appOrigin());
        headers.setAccessControlExposeHeaders(List.of("*"));
        headers.add(HttpHeaders.VARY, HttpHeaders.ORIGIN);
    }

    /** The browser asks whether our API tester may send such a request. */
    private static Mono<Void> permit(ServerWebExchange exchange) {
        HttpHeaders wanted = exchange.getRequest().getHeaders();
        HttpHeaders headers = exchange.getResponse().getHeaders();
        headers.set(HttpHeaders.ACCESS_CONTROL_ALLOW_METHODS, "GET, HEAD, POST, PUT, PATCH, DELETE, OPTIONS");
        String names = wanted.getFirst(HttpHeaders.ACCESS_CONTROL_REQUEST_HEADERS);
        if (names != null) {
            headers.set(HttpHeaders.ACCESS_CONTROL_ALLOW_HEADERS, names);
        }
        headers.setAccessControlMaxAge(600);
        exchange.getResponse().setStatusCode(HttpStatus.NO_CONTENT);
        return exchange.getResponse().setComplete();
    }

    private Mono<Void> explain(ServerWebExchange exchange, String problem) {
        return switch (problem) {
            case "NOTHING_LISTENS" -> page(exchange, HttpStatus.BAD_GATEWAY, "Nothing is running on this port yet",
                    "Start your program in a terminal, then reload this preview.");
            case "NO_ANSWER" -> page(exchange, HttpStatus.BAD_GATEWAY, "Your program did not answer",
                    "Look at its output in the terminal.");
            case "NOT_HTTP" -> page(exchange, HttpStatus.BAD_GATEWAY, "This is not a web server",
                    "Something listens on this port, but it does not speak HTTP.");
            case "TOO_MANY_CONNECTIONS" -> page(exchange, HttpStatus.SERVICE_UNAVAILABLE, "Too many open requests",
                    "Your program is still working on 20 other requests.");
            case "SANDBOX_NOT_FOUND" -> page(exchange, HttpStatus.NOT_FOUND, NOT_FOUND,
                    "Open the preview again in DevAssess.");
            default -> page(exchange, HttpStatus.BAD_GATEWAY, "The workspace cannot be reached",
                    "Please try again in a moment.");
        };
    }

    /** Only fixed texts of our own, so there is nothing to escape. */
    private Mono<Void> page(ServerWebExchange exchange, HttpStatusCode status, String title, String text) {
        ServerHttpResponse response = exchange.getResponse();
        response.setStatusCode(status);
        response.getHeaders().setContentType(new MediaType(MediaType.TEXT_HTML, StandardCharsets.UTF_8));
        response.getHeaders().setCacheControl("no-store");
        response.getHeaders().set("X-Preview-Error", title);
        protect(response.getHeaders());
        byte[] html = """
                <!doctype html><html lang="en"><meta charset="utf-8"><title>%s</title>
                <body style="font: 16px system-ui; margin: 3rem; color: #555; background: #fff">
                <h1 style="font-size: 1.25rem; color: #222">%s</h1><p>%s</p></body></html>
                """.formatted(title, title, text).getBytes(StandardCharsets.UTF_8);
        return response.writeWith(Mono.fromSupplier(() -> response.bufferFactory().wrap(html)));
    }

    // ---- WebSockets, for example for "hot reload"

    private Mono<Void> webSocket(ServerWebExchange exchange, URI agent) {
        ServerHttpRequest request = exchange.getRequest();
        HttpHeaders headers = new HttpHeaders();
        forApp(request, headers);
        String wanted = request.getHeaders().getFirst("Sec-WebSocket-Protocol");
        List<String> protocols = wanted == null ? List.of() : List.of(wanted.split("\\s*,\\s*"));
        URI address = URI.create(agent.toString().replaceFirst("^http", "ws"));

        return browserSockets.handleRequest(exchange, new WebSocketHandler() {
            @Override
            public List<String> getSubProtocols() {
                return protocols;
            }

            @Override
            public Mono<Void> handle(WebSocketSession browser) {
                return agentSockets.execute(address, headers, new WebSocketHandler() {
                    @Override
                    public List<String> getSubProtocols() {
                        return protocols;
                    }

                    @Override
                    public Mono<Void> handle(WebSocketSession app) {
                        return Mono.firstWithSignal(pass(browser, app), pass(app, browser));
                    }
                }).onErrorResume(e -> browser.close(CloseStatus.SERVER_ERROR));
            }
        });
    }

    private static Mono<Void> pass(WebSocketSession from, WebSocketSession to) {
        return to.send(from.receive().filter(message -> message.getType() == WebSocketMessage.Type.TEXT
                        || message.getType() == WebSocketMessage.Type.BINARY)
                .map(message -> {
                    byte[] bytes = new byte[message.getPayload().readableByteCount()];
                    message.getPayload().read(bytes);
                    return message.getType() == WebSocketMessage.Type.TEXT
                            ? to.textMessage(new String(bytes, StandardCharsets.UTF_8))
                            : to.binaryMessage(factory -> factory.wrap(bytes));
                })).then(to.close());
    }
}
