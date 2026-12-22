package com.arshad.chat_backend.service.ws;

import com.arshad.chat_backend.entity.ChatRoom;
import com.arshad.chat_backend.repository.RoomRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ChatMessageBroadcasterTest {

    @Mock private RoomRepository roomRepository;

    private WsSessionRegistry registry;
    private ChatMessageBroadcaster broadcaster;

    @BeforeEach
    void setUp() {
        registry = new WsSessionRegistry();
        broadcaster = new ChatMessageBroadcaster(new RoomSnapshotCache(roomRepository), registry);
    }

    private ChatRoom room(String name, String... members) {
        ChatRoom room = new ChatRoom();
        room.setName(name);
        room.setRequestStatus("ACCEPTED");
        room.setInitiator("alice");
        room.setMembers(new ArrayList<>(List.of(members)));
        return room;
    }

    private WebSocketSession registerSession(String username, boolean open) {
        WebSocketSession session = mock(WebSocketSession.class);
        when(session.getAttributes()).thenReturn(new ConcurrentHashMap<>());
        when(session.isOpen()).thenReturn(open);
        registry.register(username, session);
        return session;
    }

    @Test
    void broadcast_sendsToOpenRegisteredMembersOnly() throws Exception {
        when(roomRepository.findByName("r1"))
                .thenReturn(Optional.of(room("r1", "alice", "bob", "carol")));
        WebSocketSession alice = registerSession("alice", true);
        WebSocketSession bob = registerSession("bob", true);

        broadcaster.broadcastToRoom("r1", "{\"x\":1}");

        verify(alice).sendMessage(any(TextMessage.class));
        verify(bob).sendMessage(any(TextMessage.class));
    }

    @Test
    void broadcast_memberFailure_othersStillReceive() throws Exception {
        when(roomRepository.findByName("r1"))
                .thenReturn(Optional.of(room("r1", "alice", "bob", "carol")));
        WebSocketSession alice = registerSession("alice", true);
        WebSocketSession bob = registerSession("bob", true);
        WebSocketSession carol = registerSession("carol", true);
        doThrow(new IOException("dead")).when(bob).sendMessage(any(TextMessage.class));

        broadcaster.broadcastToRoom("r1", "{\"x\":1}");

        verify(alice).sendMessage(any(TextMessage.class));
        verify(carol).sendMessage(any(TextMessage.class));
    }

    @Test
    void broadcast_allMembersFail_throwsIOException() throws Exception {
        when(roomRepository.findByName("r1"))
                .thenReturn(Optional.of(room("r1", "alice", "bob")));
        WebSocketSession alice = registerSession("alice", true);
        WebSocketSession bob = registerSession("bob", true);
        doThrow(new IOException("dead")).when(alice).sendMessage(any(TextMessage.class));
        doThrow(new IOException("dead")).when(bob).sendMessage(any(TextMessage.class));

        assertThatThrownBy(() -> broadcaster.broadcastToRoom("r1", "{\"x\":1}"))
                .isInstanceOf(IOException.class);
    }

    @Test
    void broadcast_missingRoom_skipsSilently() {
        when(roomRepository.findByName("ghost")).thenReturn(Optional.empty());

        assertThatCode(() -> broadcaster.broadcastToRoom("ghost", "{\"x\":1}"))
                .doesNotThrowAnyException();
    }
}
