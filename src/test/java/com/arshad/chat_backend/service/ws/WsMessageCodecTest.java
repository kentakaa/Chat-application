package com.arshad.chat_backend.service.ws;

import com.arshad.chat_backend.entity.ChatMessage;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

class WsMessageCodecTest {

    private final WsMessageCodec codec = new WsMessageCodec();

    @Test
    void parseChatMessage_validJson_returnsMessage() {
        String payload = "{\"sender\":\"alice\",\"content\":\"hi\",\"type\":\"CHAT\",\"roomId\":\"r1\"}";

        Optional<ChatMessage> parsed = codec.parseChatMessage(payload);

        assertThat(parsed).isPresent();
        assertThat(parsed.get().getSender()).isEqualTo("alice");
        assertThat(parsed.get().getRoomId()).isEqualTo("r1");
        assertThat(parsed.get().getContent()).isEqualTo("hi");
    }

    @Test
    void parseChatMessage_isoTimestamp_parsed() {
        String payload = "{\"sender\":\"alice\",\"content\":\"hi\",\"type\":\"CHAT\",\"roomId\":\"r1\",\"timestamp\":\"1999-01-01T00:00:00\"}";

        Optional<ChatMessage> parsed = codec.parseChatMessage(payload);

        assertThat(parsed).isPresent();
        assertThat(parsed.get().getTimestamp()).isEqualTo(LocalDateTime.of(1999, 1, 1, 0, 0));
    }

    @Test
    void parseChatMessage_invalidJson_returnsEmpty() {
        assertThat(codec.parseChatMessage("not-json")).isEmpty();
    }

    @Test
    void toJson_serializesValue() {
        String json = codec.toJson(Map.of("type", "ERROR", "code", "X"));

        assertThat(json).contains("\"type\":\"ERROR\"", "\"code\":\"X\"");
    }
}
