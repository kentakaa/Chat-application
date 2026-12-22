package com.arshad.chat_backend.service.ws;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;

import java.util.concurrent.ConcurrentHashMap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class WsErrorNotifierTest {

    private final WsSessionRegistry registry = new WsSessionRegistry();
    private final WsMessageCodec codec = new WsMessageCodec();
    private final WsErrorNotifier notifier = new WsErrorNotifier(registry, codec);

    @Test
    void sendError_openSession_sendsErrorFrame() throws Exception {
        WebSocketSession session = mock(WebSocketSession.class);
        when(session.getAttributes()).thenReturn(new ConcurrentHashMap<>());
        when(session.isOpen()).thenReturn(true);
        registry.register("alice", session);

        notifier.sendError("alice", "DM-alice-AND-bob", "FORBIDDEN", "You are not a member of this room");

        ArgumentCaptor<TextMessage> captor = ArgumentCaptor.forClass(TextMessage.class);
        verify(session).sendMessage(captor.capture());
        String payload = captor.getValue().getPayload();
        assertThat(payload)
                .contains("\"type\":\"ERROR\"")
                .contains("\"code\":\"FORBIDDEN\"")
                .contains("\"roomId\":\"DM-alice-AND-bob\"");
    }

    @Test
    void sendError_noSession_doesNothing() {
        notifier.sendError("ghost", "r1", "ROOM_NOT_FOUND", "Room not found");
    }

    @Test
    void sendError_closedSession_doesNotSend() throws Exception {
        WebSocketSession session = mock(WebSocketSession.class);
        when(session.getAttributes()).thenReturn(new ConcurrentHashMap<>());
        when(session.isOpen()).thenReturn(false);
        registry.register("alice", session);

        notifier.sendError("alice", "r1", "ROOM_NOT_FOUND", "Room not found");

        verify(session, never()).sendMessage(any());
    }
}
