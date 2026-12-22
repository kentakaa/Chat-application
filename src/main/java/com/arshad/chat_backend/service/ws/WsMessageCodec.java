package com.arshad.chat_backend.service.ws;

import com.arshad.chat_backend.entity.ChatMessage;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Optional;

@Component
@Slf4j
public class WsMessageCodec {

    private final ObjectMapper objectMapper = new ObjectMapper().registerModule(new JavaTimeModule());

    public Optional<ChatMessage> parseChatMessage(String payload) {
        try {
            return Optional.ofNullable(objectMapper.readValue(payload, ChatMessage.class));
        } catch (Exception e) {
            log.warn("SECURITY BLOCK: unparseable payload dropped: {}", e.getMessage());
            return Optional.empty();
        }
    }

    public String toJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception e) {
            throw new IllegalStateException("Failed to serialize WS payload", e);
        }
    }
}
