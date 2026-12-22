package com.arshad.chat_backend.service.ws;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.ConcurrentWebSocketSessionDecorator;

import java.io.IOException;
import java.security.Principal;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

@Slf4j
@Component
public class WsSessionRegistry {

    private static final int SEND_TIME_LIMIT_MS = 2000;
    private static final int SEND_BUFFER_SIZE_BYTES = 512 * 1024;
    private static final String USER_ID_ATTR = "userId";
    private static final String CONN_ID_ATTR = "connId";

    private final Map<String, WebSocketSession> sessions = new ConcurrentHashMap<>();

    public String resolveUsername(WebSocketSession session) {
        Principal principal = session.getPrincipal();
        if (principal != null && principal.getName() != null) {
            return principal.getName().trim();
        }
        Map<String, Object> attrs = session.getAttributes();
        if (attrs != null) {
            Object userId = attrs.get(USER_ID_ATTR);
            if (userId != null) {
                return userId.toString().trim();
            }
        }
        return null;
    }

    public WebSocketSession register(String username, WebSocketSession rawSession) {
        rawSession.getAttributes().put(USER_ID_ATTR, username);
        rawSession.getAttributes().put(CONN_ID_ATTR, UUID.randomUUID().toString());

        WebSocketSession decorated = new ConcurrentWebSocketSessionDecorator(
                rawSession, SEND_TIME_LIMIT_MS, SEND_BUFFER_SIZE_BYTES);

        WebSocketSession previous = sessions.put(username, decorated);
        if (previous != null && previous.isOpen()) {
            try {
                previous.close(CloseStatus.POLICY_VIOLATION.withReason("replaced by new connection"));
                log.info("SECURITY: closed previous WS session for user '{}'", username);
            } catch (IOException e) {
                log.warn("Failed to close previous WS session for user '{}'", username, e);
            }
        }
        log.info("new ws connection: user = {} | online = {}", username, sessions.size());
        return decorated;
    }

    public void unregister(WebSocketSession closedSession) {
        Map<String, Object> attrs = closedSession.getAttributes();
        if (attrs == null) {
            return;
        }
        String userId = (String) attrs.get(USER_ID_ATTR);
        if (userId == null) {
            return;
        }
        WebSocketSession current = sessions.get(userId);
        if (current == null) {
            return;
        }
        Map<String, Object> currentAttrs = current.getAttributes();
        if (currentAttrs != null && attrs.get(CONN_ID_ATTR) != null
                && attrs.get(CONN_ID_ATTR).equals(currentAttrs.get(CONN_ID_ATTR))) {
            sessions.remove(userId, current);
        }
    }

    public Optional<WebSocketSession> find(String username) {
        if (username == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(sessions.get(username));
    }

    public int onlineCount() {
        return sessions.size();
    }

    public void removeAndClose(String username, CloseStatus closeStatus) {
        if (username == null) {
            return;
        }
        WebSocketSession session = sessions.remove(username);
        if (session != null && session.isOpen()) {
            try {
                session.close(closeStatus);
            } catch (IOException e) {
                log.warn("Failed to close WebSocket session for user '{}'", username, e);
            }
        }
        log.info("User '{}' session cleaned up. Remaining online: {}", username, sessions.size());
    }
}
