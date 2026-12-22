package com.arshad.chat_backend.service.ws;

import com.arshad.chat_backend.entity.ChatMessage;
import com.arshad.chat_backend.entity.ChatRoom;
import com.arshad.chat_backend.repository.ChatRepository;
import com.arshad.chat_backend.repository.RoomRepository;
import com.arshad.chat_backend.service.RateLimitingService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class WsMessageValidatorTest {

    private static final String WS_BUCKET = "ws:message";

    @Mock private RateLimitingService rateLimitingService;
    @Mock private RoomRepository roomRepository;
    @Mock private ChatRepository chatRepository;

    private WsMessageValidator validator;

    @BeforeEach
    void setUp() {
        validator = new WsMessageValidator(rateLimitingService, new RoomSnapshotCache(roomRepository), chatRepository);
    }

    private ChatMessage message(String sender, String type, String roomId) {
        ChatMessage message = new ChatMessage();
        message.setSender(sender);
        message.setContent("hi");
        message.setType(type);
        message.setRoomId(roomId);
        return message;
    }

    private ChatRoom room(String name, String status, String initiator, String... members) {
        ChatRoom room = new ChatRoom();
        room.setName(name);
        room.setRequestStatus(status);
        room.setInitiator(initiator);
        room.setMembers(new ArrayList<>(List.of(members)));
        return room;
    }

    private void allowRateLimit(String user) {
        when(rateLimitingService.tryConsume(WS_BUCKET, user)).thenReturn(true);
    }

    private void assertRejected(WsValidationResult result, String code, boolean notifyClient) {
        assertThat(result).isInstanceOf(WsValidationResult.Rejected.class);
        WsValidationResult.Rejected rejected = (WsValidationResult.Rejected) result;
        assertThat(rejected.code()).isEqualTo(code);
        assertThat(rejected.notifyClient()).isEqualTo(notifyClient);
    }

    @Test
    void senderMismatch_rejectedSilent() {
        WsValidationResult result = validator.validate(message("mallory", "CHAT", "r1"), "alice");

        assertRejected(result, "SENDER_MISMATCH", false);
        verifyNoInteractions(roomRepository, chatRepository, rateLimitingService);
    }

    @Test
    void nullSessionUser_rejectedSilent() {
        assertRejected(validator.validate(message("alice", "CHAT", "r1"), null), "SENDER_MISMATCH", false);
    }

    @Test
    void serverType_rejectedSilent() {
        WsValidationResult result = validator.validate(message("alice", "SYSTEM", "r1"), "alice");

        assertRejected(result, "INVALID_TYPE", false);
        verifyNoInteractions(roomRepository, chatRepository, rateLimitingService);
    }

    @Test
    void nullType_rejectedSilent() {
        assertRejected(validator.validate(message("alice", null, "r1"), "alice"), "INVALID_TYPE", false);
    }

    @Test
    void rateLimitExceeded_rejectedSilent() {
        when(rateLimitingService.tryConsume(WS_BUCKET, "alice")).thenReturn(false);

        assertRejected(validator.validate(message("alice", "CHAT", "r1"), "alice"), "RATE_LIMITED", false);
        verifyNoInteractions(roomRepository, chatRepository);
    }

    @Test
    void roomNotFound_rejectedNotify() {
        allowRateLimit("alice");
        when(roomRepository.findByName("r1")).thenReturn(Optional.empty());

        assertRejected(validator.validate(message("alice", "CHAT", "r1"), "alice"), "ROOM_NOT_FOUND", true);
        verifyNoInteractions(chatRepository);
    }

    @Test
    void nonMember_rejectedNotify() {
        allowRateLimit("mallory");
        when(roomRepository.findByName("DM-alice-AND-bob"))
                .thenReturn(Optional.of(room("DM-alice-AND-bob", "ACCEPTED", "alice", "alice", "bob")));

        assertRejected(validator.validate(message("mallory", "CHAT", "DM-alice-AND-bob"), "mallory"),
                "FORBIDDEN", true);
    }

    @Test
    void caseVariantMember_rejectedNotify() {
        allowRateLimit("Alice");
        when(roomRepository.findByName("r1"))
                .thenReturn(Optional.of(room("r1", "ACCEPTED", "alice", "alice", "bob")));

        assertRejected(validator.validate(message("Alice", "CHAT", "r1"), "Alice"), "FORBIDDEN", true);
    }

    @Test
    void closedRoom_rejectedNotify() {
        allowRateLimit("alice");
        when(roomRepository.findByName("r1"))
                .thenReturn(Optional.of(room("r1", "CLOSED", "alice", "alice", "bob")));

        assertRejected(validator.validate(message("alice", "CHAT", "r1"), "alice"), "ROOM_CLOSED", true);
    }

    @Test
    void rejectedRoom_rejectedNotify() {
        allowRateLimit("alice");
        when(roomRepository.findByName("r1"))
                .thenReturn(Optional.of(room("r1", "REJECTED", "alice", "alice", "bob")));

        assertRejected(validator.validate(message("alice", "CHAT", "r1"), "alice"), "ROOM_CLOSED", true);
    }

    @Test
    void typingInClosedRoom_rejectedNotify() {
        allowRateLimit("alice");
        when(roomRepository.findByName("r1"))
                .thenReturn(Optional.of(room("r1", "CLOSED", "alice", "alice", "bob")));

        assertRejected(validator.validate(message("alice", "TYPING", "r1"), "alice"), "ROOM_CLOSED", true);
    }

    @Test
    void pendingNonInitiator_rejectedNotify() {
        allowRateLimit("bob");
        when(roomRepository.findByName("r1"))
                .thenReturn(Optional.of(room("r1", "PENDING", "alice", "alice", "bob")));

        assertRejected(validator.validate(message("bob", "CHAT", "r1"), "bob"), "PENDING", true);
        verifyNoInteractions(chatRepository);
    }

    @Test
    void pendingInitiatorFirstChat_allowed() {
        allowRateLimit("alice");
        when(roomRepository.findByName("r1"))
                .thenReturn(Optional.of(room("r1", "PENDING", "alice", "alice", "bob")));
        when(chatRepository.existsByRoomIdAndSender("r1", "alice")).thenReturn(false);

        WsValidationResult result = validator.validate(message("alice", "CHAT", "r1"), "alice");

        assertThat(result).isInstanceOf(WsValidationResult.Allowed.class);
    }

    @Test
    void pendingInitiatorSecondChat_rejectedNotify() {
        allowRateLimit("alice");
        when(roomRepository.findByName("r1"))
                .thenReturn(Optional.of(room("r1", "PENDING", "alice", "alice", "bob")));
        when(chatRepository.existsByRoomIdAndSender("r1", "alice")).thenReturn(true);

        assertRejected(validator.validate(message("alice", "CHAT", "r1"), "alice"), "PENDING_LIMIT", true);
    }

    @Test
    void pendingInitiatorTyping_allowedWithoutExistsBy() {
        allowRateLimit("alice");
        when(roomRepository.findByName("r1"))
                .thenReturn(Optional.of(room("r1", "PENDING", "alice", "alice", "bob")));

        WsValidationResult result = validator.validate(message("alice", "TYPING", "r1"), "alice");

        assertThat(result).isInstanceOf(WsValidationResult.Allowed.class);
        verifyNoInteractions(chatRepository);
    }

    @Test
    void acceptedRoomChat_allowed() {
        allowRateLimit("alice");
        when(roomRepository.findByName("r1"))
                .thenReturn(Optional.of(room("r1", "ACCEPTED", "alice", "alice", "bob")));

        assertThat(validator.validate(message("alice", "CHAT", "r1"), "alice"))
                .isInstanceOf(WsValidationResult.Allowed.class);
    }

    @Test
    void acceptedRoomTyping_allowed() {
        allowRateLimit("alice");
        when(roomRepository.findByName("r1"))
                .thenReturn(Optional.of(room("r1", "ACCEPTED", "alice", "alice", "bob")));

        assertThat(validator.validate(message("alice", "TYPING", "r1"), "alice"))
                .isInstanceOf(WsValidationResult.Allowed.class);
    }

    @Test
    void pingAllowedWithoutRoomLookup() {
        allowRateLimit("alice");

        WsValidationResult result = validator.validate(message("alice", "PING", null), "alice");

        assertThat(result).isInstanceOf(WsValidationResult.Allowed.class);
        verifyNoInteractions(roomRepository, chatRepository);
    }

    @Test
    void pingRateLimited_rejectedSilent() {
        when(rateLimitingService.tryConsume(WS_BUCKET, "alice")).thenReturn(false);

        assertRejected(validator.validate(message("alice", "PING", null), "alice"), "RATE_LIMITED", false);
        verifyNoInteractions(roomRepository, chatRepository);
    }
}
