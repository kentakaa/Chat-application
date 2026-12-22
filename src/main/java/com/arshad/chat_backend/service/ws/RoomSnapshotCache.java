package com.arshad.chat_backend.service.ws;

import com.arshad.chat_backend.entity.ChatRoom;
import com.arshad.chat_backend.repository.RoomRepository;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

@Component
public class RoomSnapshotCache {

    private final Map<String, RoomSnapshot> snapshots = new ConcurrentHashMap<>();
    private final RoomRepository roomRepository;

    public RoomSnapshotCache(RoomRepository roomRepository) {
        this.roomRepository = roomRepository;
    }

    public Optional<RoomSnapshot> getOrLoad(String roomId) {
        if (roomId == null) {
            return Optional.empty();
        }
        RoomSnapshot cached = snapshots.get(roomId);
        if (cached != null) {
            return Optional.of(cached);
        }
        return roomRepository.findByName(roomId)
                .map(this::toSnapshot)
                .map(snapshot -> {
                    snapshots.put(roomId, snapshot);
                    return snapshot;
                });
    }

    public void evict(String roomId) {
        if (roomId != null) {
            snapshots.remove(roomId);
        }
    }

    private RoomSnapshot toSnapshot(ChatRoom room) {
        List<String> members = room.getMembers() == null
                ? List.of()
                : List.copyOf(room.getMembers());
        return new RoomSnapshot(room.getRequestStatus(), room.getInitiator(), members);
    }
}
