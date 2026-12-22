package com.arshad.chat_backend.service.ws;

import com.arshad.chat_backend.dto.RoomLeaveEvent;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

@Slf4j
@Component
public class WsRoomEventListener {

    private final RoomSnapshotCache roomSnapshotCache;
    private final ChatMessageBroadcaster broadcaster;

    public WsRoomEventListener(RoomSnapshotCache roomSnapshotCache, ChatMessageBroadcaster broadcaster) {
        this.roomSnapshotCache = roomSnapshotCache;
        this.broadcaster = broadcaster;
    }

    @EventListener
    public void handleRoomLeaveEvent(RoomLeaveEvent event) {
        try {
            log.info("BACKGROUND THREAD: Broadcasting leave event for room {}", event.getRoomName());
            roomSnapshotCache.evict(event.getRoomName());
            broadcaster.broadcastToRoom(event.getRoomName(), event.getPayload());
        } catch (Exception e) {
            log.error("Failed to broadcast background event", e);
        }
    }
}
