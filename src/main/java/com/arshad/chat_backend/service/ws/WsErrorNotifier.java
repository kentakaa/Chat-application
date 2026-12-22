package com.arshad.chat_backend.service.ws;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;

import java.util.LinkedHashMap;
import java.util.Map;

@Slf4j
@Component
public class WsErrorNotifier {

    private final WsSessionRegistry sessionRegistry;
    private final WsMessageCodec messageCodec;

    public WsErrorNotifier(WsSessionRegistry sessionRegistry, WsMessageCodec messageCodec) {
        this.sessionRegistry = sessionRegistry;
        this.messageCodec = messageCodec;
    }

    public void sendError(String username, String roomId, String code, String message) {
        if (username == null) {
            return;
        }
        WebSocketSession session = sessionRegistry.find(username).orElse(null);
        if (session == null || !session.isOpen()) {
            return;
        }
        try {
            Map<String, Object> frame = new LinkedHashMap<>();
            frame.put("type", "ERROR");
            frame.put("code", code);
            frame.put("message", message);
            if (roomId != null) {
                frame.put("roomId", roomId);
            }
            session.sendMessage(new TextMessage(messageCodec.toJson(frame)));
        } catch (Exception e) {
            log.warn("Failed to send ERROR frame '{}' to '{}'", code, username, e);
        }
    }
}
