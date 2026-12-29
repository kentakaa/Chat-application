package com.arshad.chat_backend.config;

import org.junit.jupiter.api.Test;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistration;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;
import org.springframework.web.socket.server.support.HttpSessionHandshakeInterceptor;
import org.springframework.web.socket.server.standard.ServletServerContainerFactoryBean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class WebSocketConfigTest {

    @Test
    void createWebSocketContainer_idleTimeoutIs120s() {
        WebSocketConfig config = new WebSocketConfig(mock(ChatWebSocketHandler.class), new String[]{"http://localhost:8080"});

        ServletServerContainerFactoryBean container = config.createWebSocketContainer();

        assertThat(container).isNotNull();
        assertThat(container.getMaxSessionIdleTimeout()).isEqualTo(120_000L);
    }

    @Test
    void registerWebSocketHandlers_usesConfiguredAllowedOriginPatterns() {
        ChatWebSocketHandler handler = mock(ChatWebSocketHandler.class);
        String[] patterns = {"https://chat.example.com", "http://localhost:8080"};
        WebSocketConfig config = new WebSocketConfig(handler, patterns);

        WebSocketHandlerRegistry registry = mock(WebSocketHandlerRegistry.class);
        WebSocketHandlerRegistration registration = mock(WebSocketHandlerRegistration.class);
        when(registry.addHandler(handler, "/ws")).thenReturn(registration);
        when(registration.setAllowedOriginPatterns(patterns)).thenReturn(registration);
        when(registration.addInterceptors(any(HttpSessionHandshakeInterceptor.class))).thenReturn(registration);

        config.registerWebSocketHandlers(registry);

        verify(registry).addHandler(handler, "/ws");
        verify(registration).setAllowedOriginPatterns(patterns);
        verify(registration).addInterceptors(any(HttpSessionHandshakeInterceptor.class));
    }

    @Test
    void registerWebSocketHandlers_singleAllowedOriginPattern() {
        ChatWebSocketHandler handler = mock(ChatWebSocketHandler.class);
        String[] patterns = {"http://localhost:8080"};
        WebSocketConfig config = new WebSocketConfig(handler, patterns);

        WebSocketHandlerRegistry registry = mock(WebSocketHandlerRegistry.class);
        WebSocketHandlerRegistration registration = mock(WebSocketHandlerRegistration.class);
        when(registry.addHandler(eq(handler), eq("/ws"))).thenReturn(registration);
        when(registration.setAllowedOriginPatterns(patterns)).thenReturn(registration);
        when(registration.addInterceptors(any(HttpSessionHandshakeInterceptor.class))).thenReturn(registration);

        config.registerWebSocketHandlers(registry);

        verify(registration).setAllowedOriginPatterns(patterns);
    }
}
