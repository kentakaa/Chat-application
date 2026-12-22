package com.arshad.chat_backend.controller;

import org.springframework.http.ResponseEntity;
import org.springframework.beans.factory.annotation.Autowired;
import java.util.NoSuchElementException;
import org.springframework.web.bind.annotation.*;
import java.security.Principal;
import java.util.List;
import java.util.stream.Collectors;
import java.util.Map;
import com.arshad.chat_backend.entity.ChatRoom;
import com.arshad.chat_backend.repository.RoomRepository;
import com.arshad.chat_backend.service.RoomService;
import com.arshad.chat_backend.service.RateLimitingService;

import lombok.extern.slf4j.Slf4j;

@Slf4j
@RestController
@RequestMapping("/api/rooms")
public class RoomController {

    @Autowired
    private RateLimitingService rateLimitingService;

    @Autowired
    private RoomRepository roomRepository;

    @Autowired
    private RoomService roomService;

    @GetMapping
    public ResponseEntity<?> getUserRooms(Principal principal) {
        if (principal == null)
            return ResponseEntity.status(401).body("Unauthorized access.");
        // rate limit handle
        if (!rateLimitingService.tryConsume("rooms:list", principal.getName())) {
            return ResponseEntity.status(429)
                    .body(Map.of("message", "Too many requests. Please try again later.", "retryAfter", "60"));
        }
        String loggedInUser = principal.getName();
        try {
            List<ChatRoom> allMyRooms = roomRepository.findByMembersContaining(loggedInUser);
            List<ChatRoom> visibleRooms = allMyRooms.stream()
                    .filter(room -> {

                        if (room.getDeletedBy() != null && room.getDeletedBy().contains(loggedInUser)) {
                            return false;
                        }
                        return true;
                    })
                    .collect(Collectors.toList());
            return ResponseEntity.ok(visibleRooms);
        } catch (Exception e) {
            log.error("CRITICAL: Failed to fetch rooms for user: {}", loggedInUser, e);
            return ResponseEntity.status(500).body("Internal Server Error");
        }
    }

    @PostMapping
    public ResponseEntity<?> createRoom(@RequestBody ChatRoom room, Principal principal) {
        if (principal == null)
            return ResponseEntity.status(401).body("Unauthorized access.");
        // rate limit handle
           if (!rateLimitingService.tryConsume("rooms:create", principal.getName())) {
        return ResponseEntity.status(429)
                .body(Map.of("message", "Too many room creation requests. Please try again later.", "retryAfter", "60"));
            }

        try {

            room.setId(null);
            room.setDeletedBy(null);
            room.setClosedAt(null);
            room.setVanishMode(false);
            room.setRequestStatus(null);
            room.setInitiator(null);
            room.setAdmin(null);
            room.setCreatedAt(null);
            room.setUpdatedAt(null);



            ChatRoom savedRoom = roomService.createRoomAndBroadcast(room, principal.getName());
            return ResponseEntity.ok(savedRoom);
        } catch (IllegalArgumentException e) {
            log.warn("Room creation rejected by user {}: {}", principal.getName(), e.getMessage());
            return ResponseEntity.badRequest()
                    .body(Map.of("message", e.getMessage() != null ? e.getMessage() : "invalid room request"));
        } catch (SecurityException e) {
            log.warn("Room creation for user {}: {}", principal.getName(), e.getMessage());
            return ResponseEntity.status(403)
                    .body(Map.of("message", e.getMessage() != null ? e.getMessage() : "request blocked"));

        } catch (NoSuchElementException e) {
            log.warn("room creation for unknown user by {}: {}", principal.getName(), e.getMessage());
            return ResponseEntity.status(404)
                    .body(Map.of("message", e.getMessage() != null ? e.getMessage() : "user not found"));
        } catch (Exception e) {
            log.error("Room creation failed", e);
            return ResponseEntity.internalServerError().body(Map.of("message", "creation failed"));
        }
    }

    @PutMapping("/{roomName}/status")
    public ResponseEntity<?> updateStatus(
            @PathVariable String roomName,
            @RequestBody com.arshad.chat_backend.dto.StatusUpdateRequest request,
            Principal principal) {
        if (principal == null)
            return ResponseEntity.status(401).body("Unauthorized");
        // rate limit handle
        if (!rateLimitingService.tryConsume("rooms:status", principal.getName())) {
            return ResponseEntity.status(429)
                    .body(Map.of("message", "Too many requests. Please try again later.", "retryAfter", "60"));
        }
        try {
            var updatedRoom = roomService.updateRoomStatus(roomName, request.getRequestStatus(), principal.getName());
            return ResponseEntity.ok(updatedRoom);
        } catch (NoSuchElementException e) {
            return ResponseEntity.status(404)
                    .body(Map.of("message", e.getMessage() != null ? e.getMessage() : "Room not found"));
        } catch (SecurityException e) {
            log.warn("Status update blocked for user {}: {}", principal.getName(), e.getMessage());
            return ResponseEntity.status(403)
                    .body(Map.of("message", e.getMessage() != null ? e.getMessage() : "Not allowed"));
        } catch (IllegalArgumentException e) {
            log.warn("Invalid status update from user {}: {}", principal.getName(), e.getMessage());
            return ResponseEntity.badRequest()
                    .body(Map.of("message", e.getMessage() != null ? e.getMessage() : "Invalid request"));
        } catch (Exception e) {
            log.error("Status update failed for room {}", roomName, e);
            return ResponseEntity.status(500)
                    .body(Map.of("message", "status update failed"));
        }
    }

    @PutMapping("/{roomName}/leave")
    public ResponseEntity<?> leaveRoom(@PathVariable String roomName, Principal principal) {
        if (principal == null)
            return ResponseEntity.status(401).body("Unauthorized");
        // rate limit handle
        if (!rateLimitingService.tryConsume("rooms:leave", principal.getName())) {
            return ResponseEntity.status(429)
                    .body(Map.of("message", "Too many requests. Please try again later.", "retryAfter", "60"));
        }

        try {
            RoomService.LeaveOutcome outcome = roomService.leaveRoom(roomName, principal.getName());
            return ResponseEntity.ok(outcome == RoomService.LeaveOutcome.LEFT
                    ? "Chat left successfully"
                    : "DM deleted from your view.");
        } catch (NoSuchElementException e) {
            return ResponseEntity.status(404)
                    .body(Map.of("message", e.getMessage() != null ? e.getMessage() : "Room not found"));
        } catch (SecurityException e) {
            log.warn("Leave blocked for user {}: {}", principal.getName(), e.getMessage());
            return ResponseEntity.status(403)
                    .body(Map.of("message", e.getMessage() != null ? e.getMessage() : "Not allowed"));
        } catch (UnsupportedOperationException e) {
            return ResponseEntity.status(501).body(e.getMessage());
        } catch (Exception e) {
            log.error("Leave failed for room {}", roomName, e);
            return ResponseEntity.status(500)
                    .body(Map.of("message", "leave failed"));
        }
    }
}
