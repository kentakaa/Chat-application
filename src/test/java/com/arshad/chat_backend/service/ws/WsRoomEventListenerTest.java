package com.arshad.chat_backend.service.ws;

import com.arshad.chat_backend.dto.RoomLeaveEvent;
import com.arshad.chat_backend.entity.ChatRoom;
import com.arshad.chat_backend.repository.RoomRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class WsRoomEventListenerTest {

    @Mock private RoomRepository roomRepository;

    private RoomSnapshotCache cache;
    private WsSessionRegistry registry;
    private WsRoomEventListener listener;

    @BeforeEach
    void setUp() {
        cache = new RoomSnapshotCache(roomRepository);
        registry = new WsSessionRegistry();
        ChatMessageBroadcaster broadcaster = new ChatMessageBroadcaster(cache, registry);
        listener = new WsRoomEventListener(cache, broadcaster);
    }

    private ChatRoom room(String name, String... members) {
        ChatRoom room = new ChatRoom();
        room.setName(name);
        room.setRequestStatus("ACCEPTED");
        room.setInitiator("alice");
        room.setMembers(new ArrayList<>(List.of(members)));
        return room;
    }

    @Test
    void handleRoomLeaveEvent_evictsCacheAndBroadcasts() throws Exception {
        when(roomRepository.findByName("r1"))
                .thenReturn(Optional.of(room("r1", "alice")));
        cache.getOrLoad("r1");
        WebSocketSession alice = mock(WebSocketSession.class);
        when(alice.getAttributes()).thenReturn(new ConcurrentHashMap<>());
        when(alice.isOpen()).thenReturn(true);
        registry.register("alice", alice);

        listener.handleRoomLeaveEvent(new RoomLeaveEvent("r1", "{\"type\":\"LEAVE_EVENT\"}"));

        verify(roomRepository, times(2)).findByName("r1");
        verify(alice).sendMessage(any(TextMessage.class));
    }

    @Test
    void handleRoomLeaveEvent_broadcastFailure_doesNotThrow() {
        when(roomRepository.findByName("r1")).thenReturn(Optional.empty());

        assertThatCode(() -> listener.handleRoomLeaveEvent(new RoomLeaveEvent("r1", "{}")))
                .doesNotThrowAnyException();
    }
}
