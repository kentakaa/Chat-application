package com.arshad.chat_backend.service.ws;

import com.arshad.chat_backend.entity.ChatMessage;
import com.arshad.chat_backend.repository.ChatRepository;
import com.arshad.chat_backend.service.RateLimitingService;
import org.springframework.stereotype.Component;

@Component
public class WsMessageValidator {

    private static final String WS_RATE_LIMIT_BUCKET = "ws:message";

    private final RateLimitingService rateLimitingService;
    private final RoomSnapshotCache roomSnapshotCache;
    private final ChatRepository chatRepository;

    public WsMessageValidator(RateLimitingService rateLimitingService,
                              RoomSnapshotCache roomSnapshotCache,
                              ChatRepository chatRepository) {
        this.rateLimitingService = rateLimitingService;
        this.roomSnapshotCache = roomSnapshotCache;
        this.chatRepository = chatRepository;
    }

    public WsValidationResult validate(ChatMessage message, String sessionUser) {
        if (!isValidSender(sessionUser, message.getSender())) {
            return WsValidationResult.rejected("SENDER_MISMATCH", "Sender does not match session", false);
        }
        if (!isValidType(message.getType())) {
            return WsValidationResult.rejected("INVALID_TYPE", "Unsupported message type", false);
        }
        if (!rateLimitingService.tryConsume(WS_RATE_LIMIT_BUCKET, sessionUser)) {
            return WsValidationResult.rejected("RATE_LIMITED", "Too many messages", false);
        }
        if (isPing(message.getType())) {
            return WsValidationResult.allowed();
        }

        String roomId = message.getRoomId();
        RoomSnapshot snapshot = roomSnapshotCache.getOrLoad(roomId).orElse(null);
        if (snapshot == null) {
            return WsValidationResult.rejected("ROOM_NOT_FOUND", "Room not found", true);
        }
        if (!snapshot.members().contains(sessionUser)) {
            return WsValidationResult.rejected("FORBIDDEN", "You are not a member of this room", true);
        }
        if (isClosedOrRejected(snapshot.status())) {
            return WsValidationResult.rejected("ROOM_CLOSED", "Room is closed", true);
        }

        boolean pending = isPending(snapshot.status());
        if (pending && !sessionUser.equals(snapshot.initiator())) {
            return WsValidationResult.rejected("PENDING", "Request not accepted yet", true);
        }
        if (pending && isChat(message.getType())
                && chatRepository.existsByRoomIdAndSender(roomId, sessionUser)) {
            return WsValidationResult.rejected("PENDING_LIMIT", "First message already sent", true);
        }
        return WsValidationResult.allowed();
    }

    private boolean isValidSender(String sessionUser, String claimedSender) {
        return sessionUser != null && sessionUser.equals(claimedSender);
    }

    private boolean isValidType(String messageType) {
        return isChat(messageType) || "TYPING".equals(messageType) || isPing(messageType);
    }

    private boolean isChat(String messageType) {
        return "CHAT".equals(messageType);
    }

    private boolean isPing(String messageType) {
        return "PING".equals(messageType);
    }

    private boolean isClosedOrRejected(String status) {
        return "REJECTED".equalsIgnoreCase(status) || "CLOSED".equalsIgnoreCase(status);
    }

    private boolean isPending(String status) {
        return "PENDING".equalsIgnoreCase(status);
    }
}
