package com.arshad.chat_backend.config;

import com.arshad.chat_backend.entity.ChatMessage;
import com.arshad.chat_backend.entity.ChatRoom;
import com.arshad.chat_backend.repository.ChatRepository;
import com.arshad.chat_backend.repository.RoomRepository;
import com.arshad.chat_backend.service.RateLimitingService;
import com.arshad.chat_backend.service.ws.ChatMessageBroadcaster;
import com.arshad.chat_backend.service.ws.ChatMessageSaver;
import com.arshad.chat_backend.service.ws.RoomSnapshotCache;
import com.arshad.chat_backend.service.ws.WsErrorNotifier;
import com.arshad.chat_backend.service.ws.WsMessageCodec;
import com.arshad.chat_backend.service.ws.WsMessageValidator;
import com.arshad.chat_backend.service.ws.WsSessionRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketMessage;
import org.springframework.web.socket.WebSocketSession;

import java.io.IOException;
import java.security.Principal;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
public class ChatWebSocketHandlerTest {

    @Mock private ChatRepository chatRepository;
    @Mock private RoomRepository roomRepository;
    @Mock private RateLimitingService rateLimitingService;

    private ChatWebSocketHandler handler;

    @BeforeEach
    void setUp() {
        WsSessionRegistry registry = new WsSessionRegistry();
        WsMessageCodec codec = new WsMessageCodec();
        RoomSnapshotCache cache = new RoomSnapshotCache(roomRepository);
        WsMessageValidator validator = new WsMessageValidator(rateLimitingService, cache, chatRepository);
        ChatMessageSaver saver = new ChatMessageSaver(chatRepository);
        ChatMessageBroadcaster broadcaster = new ChatMessageBroadcaster(cache, registry);
        WsErrorNotifier notifier = new WsErrorNotifier(registry, codec);
        handler = new ChatWebSocketHandler(registry, codec, validator, saver, broadcaster, notifier, cache);
    }

    private WebSocketSession session(String principalName) {
        WebSocketSession session = mock(WebSocketSession.class);
        if (principalName != null) {
            Principal principal = mock(Principal.class);
            when(principal.getName()).thenReturn(principalName);
            when(session.getPrincipal()).thenReturn(principal);
        }
        return session;
    }

    private WebSocketSession openSession(String principalName) {
        WebSocketSession session = session(principalName);
        when(session.getAttributes()).thenReturn(new ConcurrentHashMap<>());
        return session;
    }

    private ChatRoom room(String name, String status, String... members) {
        ChatRoom room = new ChatRoom();
        room.setName(name);
        room.setMembers(new ArrayList<>(List.of(members)));
        room.setRequestStatus(status);
        room.setInitiator("alice");
        room.setGroupChat(false);
        return room;
    }

    @Test
    void establish_principalMapped_receivesOwnMessages() throws Exception {
        WebSocketSession alice = openSession("alice");
        when(alice.isOpen()).thenReturn(true);
        when(roomRepository.findByName("DM-alice-AND-bob"))
                .thenReturn(Optional.of(room("DM-alice-AND-bob", "ACCEPTED", "alice", "bob")));
        handler.afterConnectionEstablished(alice);

        handler.broadcastToRoom("DM-alice-AND-bob", "{\"x\":1}");

        verify(alice).sendMessage(any(TextMessage.class));
    }

    @Test
    void establish_spoofQueryIgnored_attackerGetsNothing() throws Exception {
        WebSocketSession mallory = openSession("mallory");
        WebSocketSession alice = openSession("alice");
        when(alice.isOpen()).thenReturn(true);
        when(roomRepository.findByName("DM-alice-AND-bob"))
                .thenReturn(Optional.of(room("DM-alice-AND-bob", "ACCEPTED", "alice", "bob")));
        handler.afterConnectionEstablished(mallory);
        handler.afterConnectionEstablished(alice);

        handler.broadcastToRoom("DM-alice-AND-bob", "{\"x\":1}");

        verify(alice).sendMessage(any(TextMessage.class));
        verify(mallory, never()).sendMessage(any(TextMessage.class));
    }

    @Test
    void establish_noPrincipal_closesSession() throws Exception {
        WebSocketSession session = session(null);

        handler.afterConnectionEstablished(session);

        verify(session).close(any(CloseStatus.class));
    }

    @Test
    void message_senderMismatch_droppedBeforeDb() throws Exception {
        WebSocketSession alice = session("alice");
        String payload = "{\"sender\":\"mallory\",\"content\":\"hi\",\"type\":\"CHAT\",\"roomId\":\"DM-alice-AND-bob\"}";

        handler.handleTextMessage(alice, new TextMessage(payload));

        verify(roomRepository, never()).findByName(any());
        verify(chatRepository, never()).save(any(ChatMessage.class));
    }

    @Test
    void message_serverTypeFromClient_dropped() throws Exception {
        WebSocketSession alice = session("alice");
        String payload = "{\"sender\":\"alice\",\"content\":\"x\",\"type\":\"SYSTEM\",\"roomId\":\"DM-alice-AND-bob\"}";

        handler.handleTextMessage(alice, new TextMessage(payload));

        verify(chatRepository, never()).save(any(ChatMessage.class));
    }

    @Test
    void message_unparseablePayload_dropped() throws Exception {
        WebSocketSession alice = session("alice");

        handler.handleTextMessage(alice, new TextMessage("not-json"));

        verify(roomRepository, never()).findByName(any());
        verify(chatRepository, never()).save(any(ChatMessage.class));
    }

    @Test
    void message_legitChat_savedAndBroadcast() throws Exception {
        WebSocketSession alice = openSession("alice");
        when(alice.isOpen()).thenReturn(true);
        when(roomRepository.findByName("DM-alice-AND-bob"))
                .thenReturn(Optional.of(room("DM-alice-AND-bob", "ACCEPTED", "alice", "bob")));
        when(rateLimitingService.tryConsume(anyString(), anyString())).thenReturn(true);
        handler.afterConnectionEstablished(alice);

        String payload = "{\"sender\":\"alice\",\"content\":\"hi\",\"type\":\"CHAT\",\"roomId\":\"DM-alice-AND-bob\"}";
        handler.handleTextMessage(alice, new TextMessage(payload));

        verify(chatRepository).save(any(ChatMessage.class));
        verify(alice).sendMessage(any(TextMessage.class));
    }

    @Test
    void message_roomNotFound_sendsErrorFrame() throws Exception {
        WebSocketSession alice = openSession("alice");
        when(alice.isOpen()).thenReturn(true);
        when(rateLimitingService.tryConsume(anyString(), anyString())).thenReturn(true);
        when(roomRepository.findByName("DM-ghost")).thenReturn(Optional.empty());
        handler.afterConnectionEstablished(alice);

        String payload = "{\"sender\":\"alice\",\"content\":\"hi\",\"type\":\"CHAT\",\"roomId\":\"DM-ghost\"}";
        handler.handleTextMessage(alice, new TextMessage(payload));

        ArgumentCaptor<TextMessage> captor = ArgumentCaptor.forClass(TextMessage.class);
        verify(alice).sendMessage(captor.capture());
        assertThat(captor.getValue().getPayload()).contains("\"type\":\"ERROR\"", "\"code\":\"ROOM_NOT_FOUND\"");
        verify(chatRepository, never()).save(any(ChatMessage.class));
    }

    @Test
    void message_allDeliveryFail_sendsDeliveryErrorFrame() throws Exception {
        WebSocketSession alice = openSession("alice");
        when(alice.isOpen()).thenReturn(true);
        when(roomRepository.findByName("DM-alice-AND-bob"))
                .thenReturn(Optional.of(room("DM-alice-AND-bob", "ACCEPTED", "alice")));
        when(rateLimitingService.tryConsume(anyString(), anyString())).thenReturn(true);
        doThrow(new IOException("dead")).when(alice)
                .sendMessage(argThat((WebSocketMessage<?> m) -> m != null && String.valueOf(m.getPayload()).contains("\"type\":\"CHAT\"")));
        handler.afterConnectionEstablished(alice);

        String payload = "{\"sender\":\"alice\",\"content\":\"hi\",\"type\":\"CHAT\",\"roomId\":\"DM-alice-AND-bob\"}";
        handler.handleTextMessage(alice, new TextMessage(payload));

        ArgumentCaptor<TextMessage> captor = ArgumentCaptor.forClass(TextMessage.class);
        verify(alice, times(2)).sendMessage(captor.capture());
        assertThat(captor.getAllValues().get(1).getPayload()).contains("\"code\":\"DELIVERY_FAILED\"");
        verify(chatRepository).save(any(ChatMessage.class));
    }

    @Test
    void message_pingReceived_ignoredWithoutSaveOrBroadcast() throws Exception {
        WebSocketSession alice = session("alice");
        when(rateLimitingService.tryConsume(anyString(), anyString())).thenReturn(true);

        String payload = "{\"sender\":\"alice\",\"type\":\"PING\"}";
        handler.handleTextMessage(alice, new TextMessage(payload));

        verify(roomRepository, never()).findByName(any());
        verify(chatRepository, never()).save(any(ChatMessage.class));
        verify(alice, never()).sendMessage(any());
    }
}
