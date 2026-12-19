package dev.devassess.stream;

import java.util.Map;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.web.reactive.HandlerMapping;
import org.springframework.web.reactive.handler.SimpleUrlHandlerMapping;
import org.springframework.web.reactive.socket.client.ReactorNettyWebSocketClient;
import org.springframework.web.reactive.socket.client.WebSocketClient;
import org.springframework.web.reactive.socket.server.WebSocketService;
import org.springframework.web.reactive.socket.server.support.HandshakeWebSocketService;
import org.springframework.web.reactive.socket.server.support.WebSocketHandlerAdapter;
import org.springframework.web.reactive.socket.server.upgrade.ReactorNettyRequestUpgradeStrategy;
import org.springframework.web.server.WebFilter;
import reactor.netty.http.client.HttpClient;
import reactor.netty.http.client.WebsocketClientSpec;
import reactor.netty.http.server.WebsocketServerSpec;

@Configuration
class StreamConfig {

    static final String PATH = "/v1/stream";

    @Bean
    HandlerMapping streamMapping(StreamHandler handler) {
        return new SimpleUrlHandlerMapping(Map.of(PATH, handler), Ordered.HIGHEST_PRECEDENCE);
    }

    @Bean
    WebSocketHandlerAdapter webSocketHandlerAdapter() {
        WebSocketService service = new HandshakeWebSocketService(new ReactorNettyRequestUpgradeStrategy(
                () -> WebsocketServerSpec.builder().maxFramePayloadLength(64 * 1024)));
        return new WebSocketHandlerAdapter(service);
    }

    /**
     * A WebSocket is not protected by the same-origin rule: any website could open one from the
     * browser of our user. So we compare the address of the page, which the browser always sends.
     */
    @Bean
    @Order(Ordered.HIGHEST_PRECEDENCE)
    WebFilter originCheck(StreamProperties properties) {
        return (exchange, chain) -> {
            boolean stream = exchange.getRequest().getPath().value().equals(PATH);
            if (stream && !properties.allowedOrigin().equals(exchange.getRequest().getHeaders().getOrigin())) {
                exchange.getResponse().setStatusCode(HttpStatus.FORBIDDEN);
                return exchange.getResponse().setComplete();
            }
            return chain.filter(exchange);
        };
    }

    @Bean
    WebSocketClient agentClient() {
        return new ReactorNettyWebSocketClient(
                HttpClient.create().option(io.netty.channel.ChannelOption.CONNECT_TIMEOUT_MILLIS, 2000),
                () -> WebsocketClientSpec.builder().maxFramePayloadLength(4 * 1024 * 1024));
    }
}
