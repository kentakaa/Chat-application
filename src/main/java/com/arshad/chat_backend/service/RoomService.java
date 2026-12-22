package com.arshad.chat_backend.service;

import com.arshad.chat_backend.entity.ChatMessage;
import com.arshad.chat_backend.entity.ChatRoom;
import com.arshad.chat_backend.repository.ChatRepository;
import com.arshad.chat_backend.repository.RoomRepository;
import com.arshad.chat_backend.dto.RoomLeaveEvent;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JSR310Module;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.arshad.chat_backend.entity.User;
import java.util.NoSuchElementException;
import com.arshad.chat_backend.entity.UserStatus;
import com.arshad.chat_backend.repository.UserRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.time.LocalDateTime;
import com.arshad.chat_backend.service.ws.RoomSnapshotCache;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@Service
public class RoomService {

    @Autowired
    private RoomRepository roomRepository;

    @Autowired
    private ChatRepository chatRepository;

    @Autowired
    private ApplicationEventPublisher eventPublisher;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private RoomSnapshotCache roomSnapshotCache;

    private final ObjectMapper objectMapper = new ObjectMapper()
            .registerModule(new JavaTimeModule());

    // ==========================================
    // 1. MAIN ROUTER (Controller isko call karega)
    // ==========================================
    public ChatRoom createRoomAndBroadcast(ChatRoom room, String creator) {
        if (room == null || creator == null) {
            throw new IllegalArgumentException("Room payload or creator cannot be null");
        }

        // Traffic Police: Decide karo ki DM hai ya Group Chat
        if (room.isGroupChat()) {
            return createGroupChatRoom(room, creator);
        } else {
            return createDirectMessageRoom(room, creator);
        }
    }

    private ChatRoom createDirectMessageRoom(ChatRoom room, String creator) {
        if (room.getMembers() == null)
            room.setMembers(new ArrayList<>());

        List<String> members = room.getMembers();
        if (members.size() != 2) {
            throw new IllegalArgumentException("Direct message requires 2 members");
        }
        if (members.get(0).equals(members.get(1))) {
            throw new IllegalArgumentException("cannot create dn with yourself");
        }
        
        Collections.sort(members);

        String uniqueRoomName = "DM-" + members.get(0) + "-AND-" + members.get(1);

        var existingRoom = roomRepository.findByName(uniqueRoomName);
        if (existingRoom.isPresent()) {
            log.info("DM Room '{}' already exists.", uniqueRoomName);
            return existingRoom.get();
        }
        for (String member : members) {
            if (member.equals(creator))
                continue;
            User targetUser = userRepository.findByUsername(member)
            .orElseThrow(() -> new NoSuchElementException("user not found "+member));
            if (targetUser.getStatus() == UserStatus.SLEEPING) {
                throw new SecurityException(member + " is in sleeping mode right now");
            }
        }
        
        room.setName(uniqueRoomName);
        room.setRequestStatus("PENDING");
        room.setInitiator(creator);
        room.setGroupChat(false);

        ChatRoom savedRoom;
        try {
            savedRoom = roomRepository.save(room);
        } catch (DuplicateKeyException e) {
            log.info("DM Room '{}' created concurrently — returning existing.", uniqueRoomName);
            return roomRepository.findByName(uniqueRoomName).orElseThrow(() -> e);
        }

        // Naye helper method ka use kiya
        broadcastSystemMessage(savedRoom.getName(), "Room initialized by " + creator);

        return savedRoom;
    }

    private ChatRoom createGroupChatRoom(ChatRoom room, String creator) {
        if (room.getMembers() == null)
            room.setMembers(new ArrayList<>());

        String groupUuid = "GROUP-" + java.util.UUID.randomUUID().toString();
        String requestedName = (room.getDisplayName() != null && !room.getDisplayName().isBlank())
                ? room.getDisplayName().trim()
                : (room.getName() != null && !room.getName().isBlank())
                        ? room.getName()
                        : null;
        room.setName(groupUuid);
        room.setDisplayName(requestedName);

        if (!room.getMembers().contains(creator)) {
            room.getMembers().add(creator);
        }

        room.setAdmin(creator);
        room.setRequestStatus("ACCEPTED");
        room.setGroupChat(true);

        ChatRoom savedRoom = roomRepository.save(room);

        broadcastSystemMessage(savedRoom.getName(), "Group initialized by " + creator);

        return savedRoom;
    }

    public boolean addMemberToGroup(String roomId, String newMember, String requester) {
        if (roomId == null || roomId.trim().isEmpty()) {
            throw new IllegalArgumentException("Room ID cannot be null or empty!");
        }
        ChatRoom room = roomRepository.findById(roomId)
                .orElseThrow(() -> new RuntimeException("Room not found"));

        if (!room.getAdmin().equals(requester)) {
            log.warn("Security Alert: User {} unauthorized add attempt in {}", requester, roomId);
            return false;
        }

        room.getMembers().add(newMember);
        roomRepository.save(room);
        return true;
    }

    public ChatRoom updateRoomStatus(String roomName, String newRequestStatus, String currentUser) {
        ChatRoom room = roomRepository.findByName(roomName)
                .orElseThrow(() -> new NoSuchElementException("Room not found!"));

       
        if (!room.getMembers().contains(currentUser)) {
            throw new SecurityException("you are not a member of this chat");
        }
        if (!"PENDING".equals(room.getRequestStatus())){
            throw new IllegalArgumentException("request no longer pending");
        }
        if (currentUser.equalsIgnoreCase(room.getInitiator())){
            throw new SecurityException("initiator can't update chat status itself");
        }
        if (!"ACCEPTED".equals(newRequestStatus) && !"REJECTED".equals(newRequestStatus)){
            throw new IllegalArgumentException("invalid status value");
        }

            room.setRequestStatus(newRequestStatus);
        ChatRoom updatedRoom = roomRepository.save(room);

        String broadcastText = "";
        if ("ACCEPTED".equalsIgnoreCase(newRequestStatus)) {
            String currentDate = new java.text.SimpleDateFormat("dd MMM yyyy").format(new java.util.Date());
            broadcastText = currentUser + " accepted the request on " + currentDate;
        } else if ("REJECTED".equalsIgnoreCase(newRequestStatus)) {
            broadcastText = "Your request is rejected";
        }

        
        if (!broadcastText.isEmpty()) {
            broadcastSystemMessage(roomName, broadcastText);
        }

        return updatedRoom;
    }

    public enum LeaveOutcome {
        DELETED_FROM_VIEW,
        LEFT
    }

    public LeaveOutcome leaveRoom(String roomName, String currentUser) {
        ChatRoom room = roomRepository.findByName(roomName)
                .orElseThrow(() -> new NoSuchElementException("Room not found!"));

        if (room.getMembers() == null || !room.getMembers().contains(currentUser)) {
            throw new SecurityException("you are not a member of this chat");
        }
        if (room.isGroupChat()) {
            throw new UnsupportedOperationException("Group chat leave logic will be implemented later.");
        }
        if (isClosedOrRejected(room)) {
            return handleClosedDmLeave(room, currentUser);
        }
        return closeLiveDm(room, currentUser);
    }

    private LeaveOutcome handleClosedDmLeave(ChatRoom room, String currentUser) {
        if (room.getDeletedBy() == null) {
            room.setDeletedBy(new ArrayList<>());
        }
        if (!room.getDeletedBy().contains(currentUser)) {
            room.getDeletedBy().add(currentUser);
        }

        boolean bothDeleted = room.getMembers().stream()
                .allMatch(member -> room.getDeletedBy().contains(member));

        if (bothDeleted) {
            chatRepository.deleteByRoomId(room.getName());
            roomRepository.deleteByName(room.getName());
            roomSnapshotCache.evict(room.getName());
            log.info("MUTUAL CONSENT MET: DM '{}' permanently wiped.", room.getName());
        } else {
            roomRepository.save(room);
        }
        return LeaveOutcome.DELETED_FROM_VIEW;
    }

    private LeaveOutcome closeLiveDm(ChatRoom room, String currentUser) {
        room.setRequestStatus("CLOSED");
        if (room.getClosedAt() == null) {
            room.setClosedAt(LocalDateTime.now());
        }
        roomRepository.save(room);
        roomSnapshotCache.evict(room.getName());
        broadcastSystemMessage(room.getName(), currentUser + " has left the chat.", "LEAVE_EVENT");
        return LeaveOutcome.LEFT;
    }

    private boolean isClosedOrRejected(ChatRoom room) {
        return "REJECTED".equalsIgnoreCase(room.getRequestStatus())
                || "CLOSED".equalsIgnoreCase(room.getRequestStatus());
    }

    private List<ChatRoom> getMyDms(String user) {
        return roomRepository.findByMembersContaining(user).stream()
                .filter(room -> !room.isGroupChat())
                .filter(room -> room.getDeletedBy() == null || !room.getDeletedBy().contains(user))
                .toList();
    }

    public List<ChatRoom> getFriendDms(String user) {
        return getMyDms(user).stream()
                .filter(room -> "ACCEPTED".equals(room.getRequestStatus()))
                .toList();
    }

    public List<ChatRoom> getPendingRequests(String user) {
        return getMyDms(user).stream()
                .filter(room -> "PENDING".equals(room.getRequestStatus()))
                .filter(room -> !user.equals(room.getInitiator()))
                .toList();
    }

    public List<ChatRoom> getPendingSent(String user) {
        return getMyDms(user).stream()
                .filter(room -> "PENDING".equals(room.getRequestStatus()))
                .filter(room -> user.equals(room.getInitiator()))
                .toList();

    }

    private void broadcastSystemMessage(String roomName, String messageContent) {
        broadcastSystemMessage(roomName, messageContent, "SYSTEM");
    }

    private void broadcastSystemMessage(String roomName, String messageContent, String messageType) {
        ChatMessage systemMsg = new ChatMessage();
        systemMsg.setRoomId(roomName);
        systemMsg.setSender("SYSTEM");
        systemMsg.setContent(messageContent);
        systemMsg.setType(messageType);

        try {
            chatRepository.save(systemMsg);
            String jsonPayload = objectMapper.writeValueAsString(systemMsg);
            eventPublisher.publishEvent(new RoomLeaveEvent(roomName, jsonPayload));
        } catch (Exception e) {
            log.error("Failed to broadcast system message for room: {}", roomName, e);
        }
    }
}