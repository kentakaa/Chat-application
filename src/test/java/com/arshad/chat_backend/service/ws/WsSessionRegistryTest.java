package com.arshad.chat_backend.service.ws;

import org.junit.jupiter.api.Test;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.WebSocketSession;

import java.security.Principal;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.*;

class WsSessionRegistryTest {

    private final WsSessionRegistry registry = new WsSessionRegistry();

    private WebSocketSession rawSession() {
        WebSocketSession session = mock(WebSocketSession.class);
        when(session.getAttributes()).thenReturn(new ConcurrentHashMap<>());
        return session;
    }

    @Test
    void register_mapsSessionUnderUsername() {
        WebSocketSession raw = rawSession();

        registry.register("alice", raw);

        assertThat(registry.find("alice")).isPresent();
        assertThat(registry.onlineCount()).isEqualTo(1);
    }

    @Test
    void register_secondConnection_closesPreviousWithPolicyViolation() throws Exception {
        WebSocketSession first = rawSession();
        WebSocketSession second = rawSession();
        when(first.isOpen()).thenReturn(true);

        registry.register("alice", first);
        registry.register("alice", second);

        verify(first).close(argThat((CloseStatus status) -> status != null
                && status.getCode() == CloseStatus.POLICY_VIOLATION.getCode()));
        assertThat(registry.onlineCount()).isEqualTo(1);
    }

    @Test
    void unregister_currentConnection_removesMapping() {
        WebSocketSession raw = rawSession();
        registry.register("alice", raw);

        registry.unregister(raw);

        assertThat(registry.find("alice")).isEmpty();
    }

    @Test
    void unregister_oldConnection_keepsNewMapping() {
        WebSocketSession first = rawSession();
        WebSocketSession second = rawSession();
        when(first.isOpen()).thenReturn(true);
        registry.register("alice", first);
        registry.register("alice", second);

        registry.unregister(first);

        assertThat(registry.find("alice")).isPresent();
    }

    @Test
    void removeAndClose_removesAndClosesSession() throws Exception {
        WebSocketSession raw = rawSession();
        when(raw.isOpen()).thenReturn(true);
        registry.register("alice", raw);

        registry.removeAndClose("alice", CloseStatus.NOT_ACCEPTABLE.withReason("user logged out"));

        assertThat(registry.find("alice")).isEmpty();
        verify(raw).close(any(CloseStatus.class));
    }

    @Test
    void find_nullUsername_returnsEmpty() {
        assertThat(registry.find(null)).isEmpty();
    }

    @Test
    void resolveUsername_principalTrimmed() {
        WebSocketSession session = mock(WebSocketSession.class);
        Principal principal = mock(Principal.class);
        when(principal.getName()).thenReturn("  alice  ");
        when(session.getPrincipal()).thenReturn(principal);

        assertThat(registry.resolveUsername(session)).isEqualTo("alice");
    }

    @Test
    void resolveUsername_fallsBackToAttribute() {
        WebSocketSession session = mock(WebSocketSession.class);
        when(session.getPrincipal()).thenReturn(null);
        Map<String, Object> attrs = new ConcurrentHashMap<>();
        attrs.put("userId", "  bob ");
        when(session.getAttributes()).thenReturn(attrs);

        assertThat(registry.resolveUsername(session)).isEqualTo("bob");
    }

    @Test
    void resolveUsername_noIdentity_returnsNull() {
        WebSocketSession session = mock(WebSocketSession.class);
        when(session.getPrincipal()).thenReturn(null);
        when(session.getAttributes()).thenReturn(null);

        assertThat(registry.resolveUsername(session)).isNull();
    }
}
