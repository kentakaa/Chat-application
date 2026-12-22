package com.arshad.chat_backend.config;

import com.arshad.chat_backend.entity.ChatMessage;
import com.arshad.chat_backend.service.ws.ChatMessageBroadcaster;
import com.arshad.chat_backend.service.ws.ChatMessageSaver;
import com.arshad.chat_backend.service.ws.RoomSnapshotCache;
import com.arshad.chat_backend.service.ws.WsErrorNotifier;
import com.arshad.chat_backend.service.ws.WsMessageCodec;
import com.arshad.chat_backend.service.ws.WsMessageValidator;
import com.arshad.chat_backend.service.ws.WsSessionRegistry;
import com.arshad.chat_backend.service.ws.WsValidationResult;
import lombok.extern.slf4j.Slf4j;
import org.springframework.lang.NonNull;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.TextWebSocketHandler;

import java.io.IOException;
import java.util.Optional;

@Component
@Slf4j
public class ChatWebSocketHandler extends TextWebSocketHandler {

    private final WsSessionRegistry sessionRegistry;
    private final WsMessageCodec messageCodec;
    private final WsMessageValidator messageValidator;
    private final ChatMessageSaver messageSaver;
    private final ChatMessageBroadcaster broadcaster;
    private final WsErrorNotifier errorNotifier;
    private final RoomSnapshotCache roomSnapshotCache;

    public ChatWebSocketHandler(WsSessionRegistry sessionRegistry,
                                WsMessageCodec messageCodec,
                                WsMessageValidator messageValidator,
                                ChatMessageSaver messageSaver,
                                ChatMessageBroadcaster broadcaster,
                                WsErrorNotifier errorNotifier,
                                RoomSnapshotCache roomSnapshotCache) {
        this.sessionRegistry = sessionRegistry;
        this.messageCodec = messageCodec;
        this.messageValidator = messageValidator;
        this.messageSaver = messageSaver;
        this.broadcaster = broadcaster;
        this.errorNotifier = errorNotifier;
        this.roomSnapshotCache = roomSnapshotCache;
    }

    public void evictRoomCache(String roomId) {
        roomSnapshotCache.evict(roomId);
    }

    public void broadcastToRoom(String roomId, @NonNull String payload) throws IOException {
        broadcaster.broadcastToRoom(roomId, payload);
    }

    public void removeUserSession(String userId) {
        if (userId != null) {
            sessionRegistry.removeAndClose(userId,
                    CloseStatus.NOT_ACCEPTABLE.withReason("user logged out"));
        }
    }

    @Override
    public void afterConnectionEstablished(@NonNull WebSocketSession session) throws Exception {
        String username = sessionRegistry.resolveUsername(session);
        if (username == null || username.isEmpty()) {
            log.warn("security: WS connection without authentication - closing");
            session.close(CloseStatus.NOT_ACCEPTABLE.withReason("unauthorised"));
            return;
        }
        sessionRegistry.register(username, session);
    }

    @Override
    protected void handleTextMessage(@NonNull WebSocketSession session, @NonNull TextMessage message) throws Exception {
        String payload = message.getPayload();
        String sessionUser = sessionRegistry.resolveUsername(session);
        String roomId = null;

        try {
            Optional<ChatMessage> parsed = messageCodec.parseChatMessage(payload);
            if (parsed.isEmpty()) {
                return;
            }
            ChatMessage chatMessage = parsed.get();
            roomId = chatMessage.getRoomId();

            WsValidationResult result = messageValidator.validate(chatMessage, sessionUser);
            if (result instanceof WsValidationResult.Rejected rejected) {
                log.warn("SECURITY BLOCK: {} (session='{}', claimed='{}', room='{}')",
                        rejected.code(), sessionUser, chatMessage.getSender(), roomId);
                if (rejected.notifyClient() && sessionUser != null) {
                    errorNotifier.sendError(sessionUser, roomId, rejected.code(), rejected.message());
                }
                return;
            }

            if ("PING".equals(chatMessage.getType())) {
                return;
            }

            if ("TYPING".equals(chatMessage.getType())) {
                log.debug("User '{}' is typing in room '{}'", sessionUser, roomId);
                broadcastQuietly(roomId, payload);
                return;
            }

            log.info("INCOMING PACKET: Type=[{}] | Sender='{}' | Room='{}' | Size={} bytes",
                    chatMessage.getType(), sessionUser, roomId, payload.length());

            messageSaver.save(chatMessage);

            try {
                broadcaster.broadcastToRoom(roomId, payload);
            } catch (IOException e) {
                log.warn("DELIVERY FAILED: saved message not delivered to any member of room '{}'", roomId, e);
                errorNotifier.sendError(sessionUser, roomId, "DELIVERY_FAILED", "Message saved but delivery failed");
            }
        } catch (Exception e) {
            log.error("WebSocket message processing failed (room='{}', user='{}')", roomId, sessionUser, e);
            if (sessionUser != null) {
                errorNotifier.sendError(sessionUser, roomId, "SERVER_ERROR", "Message could not be processed");
            }
        }
    }

    @Override
    public void afterConnectionClosed(@NonNull WebSocketSession session, @NonNull CloseStatus status) throws Exception {
        sessionRegistry.unregister(session);
        log.info("Connection closed. Remaining online users {}", sessionRegistry.onlineCount());
    }

    private void broadcastQuietly(String roomId, String payload) {
        try {
            broadcaster.broadcastToRoom(roomId, payload);
        } catch (IOException e) {
            log.warn("DELIVERY FAILED: typing event dropped for room '{}'", roomId, e);
        }
    }
}
