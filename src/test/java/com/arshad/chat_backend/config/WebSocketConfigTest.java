package com.arshad.chat_backend.config;

import org.junit.jupiter.api.Test;
import org.springframework.web.socket.server.standard.ServletServerContainerFactoryBean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

class WebSocketConfigTest {

    @Test
    void createWebSocketContainer_idleTimeoutIs120s() {
        WebSocketConfig config = new WebSocketConfig(mock(ChatWebSocketHandler.class));

        ServletServerContainerFactoryBean container = config.createWebSocketContainer();

        assertThat(container).isNotNull();
        assertThat(container.getMaxSessionIdleTimeout()).isEqualTo(120_000L);
    }
}
