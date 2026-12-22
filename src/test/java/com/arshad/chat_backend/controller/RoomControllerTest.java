package com.arshad.chat_backend.controller;

import com.arshad.chat_backend.repository.RoomRepository;
import com.arshad.chat_backend.service.RoomService;
import com.arshad.chat_backend.service.RateLimitingService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.security.Principal;
import java.util.Map;
import java.util.NoSuchElementException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
public class RoomControllerTest {

    @Mock private RoomRepository roomRepository;
    @Mock private RoomService roomService;
    @Mock private RateLimitingService rateLimitingService;

    @InjectMocks private RoomController roomController;

    private Principal user(String name) {
        Principal p = mock(Principal.class);
        when(p.getName()).thenReturn(name);
        return p;
    }

    private void allowRateLimit() {
        when(rateLimitingService.tryConsume(anyString(), anyString())).thenReturn(true);
    }

    @Test
    void leaveRoom_noPrincipal_returns401AndSkipsService() {
        var result = roomController.leaveRoom("DM-alice-AND-bob", null);

        assertThat(result.getStatusCode().value()).isEqualTo(401);
        verifyNoInteractions(roomService, rateLimitingService);
    }

    @Test
    void leaveRoom_rateLimited_returns429AndSkipsService() {
        when(rateLimitingService.tryConsume("rooms:leave", "alice")).thenReturn(false);

        var result = roomController.leaveRoom("DM-alice-AND-bob", user("alice"));

        assertThat(result.getStatusCode().value()).isEqualTo(429);
        assertThat(((Map<?, ?>) result.getBody()).get("retryAfter")).isEqualTo("60");
        verifyNoInteractions(roomService);
    }

    @Test
    void leaveRoom_leftOutcome_returnsLeftMessage() {
        allowRateLimit();
        when(roomService.leaveRoom("DM-alice-AND-bob", "alice"))
                .thenReturn(RoomService.LeaveOutcome.LEFT);

        var result = roomController.leaveRoom("DM-alice-AND-bob", user("alice"));

        assertThat(result.getStatusCode().value()).isEqualTo(200);
        assertThat(result.getBody()).isEqualTo("Chat left successfully");
    }

    @Test
    void leaveRoom_deletedOutcome_returnsDeletedMessage() {
        allowRateLimit();
        when(roomService.leaveRoom("DM-alice-AND-bob", "alice"))
                .thenReturn(RoomService.LeaveOutcome.DELETED_FROM_VIEW);

        var result = roomController.leaveRoom("DM-alice-AND-bob", user("alice"));

        assertThat(result.getStatusCode().value()).isEqualTo(200);
        assertThat(result.getBody()).isEqualTo("DM deleted from your view.");
    }

    @Test
    void leaveRoom_nonMember_returns403WithMessage() {
        allowRateLimit();
        when(roomService.leaveRoom("DM-alice-AND-bob", "mallory"))
                .thenThrow(new SecurityException("you are not a member of this chat"));

        var result = roomController.leaveRoom("DM-alice-AND-bob", user("mallory"));

        assertThat(result.getStatusCode().value()).isEqualTo(403);
        assertThat(((Map<?, ?>) result.getBody()).get("message"))
                .isEqualTo("you are not a member of this chat");
    }

    @Test
    void leaveRoom_unknownRoom_returns404() {
        allowRateLimit();
        when(roomService.leaveRoom("DM-nope", "alice"))
                .thenThrow(new NoSuchElementException("Room not found!"));

        var result = roomController.leaveRoom("DM-nope", user("alice"));

        assertThat(result.getStatusCode().value()).isEqualTo(404);
        assertThat(((Map<?, ?>) result.getBody()).get("message")).isEqualTo("Room not found!");
    }

    @Test
    void leaveRoom_groupChat_returns501() {
        allowRateLimit();
        when(roomService.leaveRoom("GROUP-xyz", "alice"))
                .thenThrow(new UnsupportedOperationException("Group chat leave logic will be implemented later."));

        var result = roomController.leaveRoom("GROUP-xyz", user("alice"));

        assertThat(result.getStatusCode().value()).isEqualTo(501);
        assertThat(result.getBody()).isEqualTo("Group chat leave logic will be implemented later.");
    }

    @Test
    void leaveRoom_unexpectedError_returns500() {
        allowRateLimit();
        when(roomService.leaveRoom("DM-alice-AND-bob", "alice"))
                .thenThrow(new RuntimeException("boom"));

        var result = roomController.leaveRoom("DM-alice-AND-bob", user("alice"));

        assertThat(result.getStatusCode().value()).isEqualTo(500);
        assertThat(((Map<?, ?>) result.getBody()).get("message")).isEqualTo("leave failed");
    }
}
