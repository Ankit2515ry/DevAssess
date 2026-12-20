package dev.devassess.preview;

import io.netty.channel.ChannelOption;
import java.util.Map;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.reactive.ReactorClientHttpConnector;
import org.springframework.web.cors.reactive.CorsUtils;
import org.springframework.web.reactive.HandlerMapping;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.reactive.handler.SimpleUrlHandlerMapping;
import org.springframework.web.reactive.socket.client.ReactorNettyWebSocketClient;
import org.springframework.web.reactive.socket.client.WebSocketClient;
import org.springframework.web.reactive.socket.server.WebSocketService;
import org.springframework.web.reactive.socket.server.support.HandshakeWebSocketService;
import org.springframework.web.reactive.socket.server.upgrade.ReactorNettyRequestUpgradeStrategy;
import org.springframework.web.reactive.result.SimpleHandlerAdapter;
import org.springframework.web.server.WebFilter;
import reactor.netty.http.client.HttpClient;
import reactor.netty.http.client.WebsocketClientSpec;
import reactor.netty.http.server.WebsocketServerSpec;
import reactor.netty.resources.ConnectionProvider;

@Configuration
class PreviewConfig {

    private static final int MAX_FRAME = 4 * 1024 * 1024;

    /**
     * Every path of every preview goes to one handler. The health checks on the management port see
     * this mapping too. Theirs has the order -100, so this one must come later.
     */
    @Bean
    HandlerMapping everyPathToThePreview(PreviewHandler handler) {
        return new SimpleUrlHandlerMapping(Map.of("/**", handler), 1);
    }

    /**
     * Spring answers the question "may this page send such a request?" (a CORS preflight) itself,
     * before it looks for a handler. Here the answer is up to us, or to the program of the candidate.
     */
    @Bean
    WebFilter preflights(PreviewHandler handler) {
        return (exchange, chain) -> CorsUtils.isPreFlightRequest(exchange.getRequest())
                ? handler.handle(exchange) : chain.filter(exchange);
    }

    @Bean
    SimpleHandlerAdapter webHandlerAdapter() {
        return new SimpleHandlerAdapter();
    }

    /** Redirects are for the browser, so we do not follow them. */
    @Bean
    WebClient agentClient(PreviewProperties properties) {
        HttpClient http = HttpClient.create(ConnectionProvider.builder("agents").maxConnections(500).build())
                .option(ChannelOption.CONNECT_TIMEOUT_MILLIS, 2000)
                .httpResponseDecoder(spec -> spec.maxHeaderSize(64 * 1024))
                .responseTimeout(properties.answerTimeout());
        return WebClient.builder().clientConnector(new ReactorClientHttpConnector(http)).build();
    }

    @Bean
    WebSocketClient agentWebSockets() {
        return new ReactorNettyWebSocketClient(
                HttpClient.create().option(ChannelOption.CONNECT_TIMEOUT_MILLIS, 2000),
                () -> WebsocketClientSpec.builder().maxFramePayloadLength(MAX_FRAME));
    }

    @Bean
    WebSocketService browserWebSockets() {
        return new HandshakeWebSocketService(new ReactorNettyRequestUpgradeStrategy(
                () -> WebsocketServerSpec.builder().maxFramePayloadLength(MAX_FRAME)));
    }
}
