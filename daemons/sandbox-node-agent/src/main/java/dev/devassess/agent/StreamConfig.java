package dev.devassess.agent;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;
import org.springframework.web.socket.server.standard.ServletServerContainerFactoryBean;

@Configuration
@EnableWebSocket
class StreamConfig implements WebSocketConfigurer {

    private final StreamHandler handler;

    StreamConfig(StreamHandler handler) {
        this.handler = handler;
    }

    /** The shared secret is checked by the security filter, as for every other request. */
    @Override
    public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
        registry.addHandler(handler, "/v1/sandboxes/{id}/stream");
    }

    @Bean
    ServletServerContainerFactoryBean messageSizes() {
        var container = new ServletServerContainerFactoryBean();
        container.setMaxTextMessageBufferSize(8 * 1024);
        container.setMaxBinaryMessageBufferSize(64 * 1024);
        return container;
    }
}
