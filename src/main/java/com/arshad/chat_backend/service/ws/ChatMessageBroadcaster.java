package com.arshad.chat_backend.service.ws;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;

import java.io.IOException;

@Slf4j
@Component
public class ChatMessageBroadcaster {

    private final RoomSnapshotCache roomSnapshotCache;
    private final WsSessionRegistry sessionRegistry;

    public ChatMessageBroadcaster(RoomSnapshotCache roomSnapshotCache, WsSessionRegistry sessionRegistry) {
        this.roomSnapshotCache = roomSnapshotCache;
        this.sessionRegistry = sessionRegistry;
    }

    public void broadcastToRoom(String roomId, String payload) throws IOException {
        RoomSnapshot snapshot = roomSnapshotCache.getOrLoad(roomId).orElse(null);
        if (snapshot == null) {
            log.warn("Broadcast skipped: room '{}' not found", roomId);
            return;
        }

        TextMessage responseMessage = new TextMessage(payload);
        int attempted = 0;
        int failed = 0;

        for (String member : snapshot.members()) {
            WebSocketSession targetSession = sessionRegistry.find(member).orElse(null);
            if (targetSession == null || !targetSession.isOpen()) {
                continue;
            }
            attempted++;
            try {
                targetSession.sendMessage(responseMessage);
                log.debug("Message routed successfully for user {}", member);
            } catch (IOException e) {
                failed++;
                log.warn("Failed to deliver message to user '{}' in room '{}': {}", member, roomId, e.getMessage());
            }
        }

        if (attempted > 0 && failed == attempted) {
            throw new IOException("Failed to deliver message to any member of room '" + roomId + "'");
        }
    }
}
