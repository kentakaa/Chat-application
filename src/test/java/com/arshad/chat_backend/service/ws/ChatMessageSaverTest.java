package com.arshad.chat_backend.service.ws;

import com.arshad.chat_backend.entity.ChatMessage;
import com.arshad.chat_backend.repository.ChatRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ChatMessageSaverTest {

    @Mock private ChatRepository chatRepository;

    @Test
    void save_stripsClientIdAndSetsServerTimestamp() {
        ChatMessageSaver saver = new ChatMessageSaver(chatRepository);
        ChatMessage incoming = new ChatMessage();
        incoming.setId("existing-id");
        incoming.setSender("alice");
        incoming.setContent("hi");
        incoming.setType("CHAT");
        incoming.setRoomId("r1");
        incoming.setTimestamp(LocalDateTime.of(1999, 1, 1, 0, 0));
        LocalDateTime before = LocalDateTime.now();

        saver.save(incoming);

        ArgumentCaptor<ChatMessage> captor = ArgumentCaptor.forClass(ChatMessage.class);
        verify(chatRepository).save(captor.capture());
        ChatMessage saved = captor.getValue();
        assertThat(saved.getId()).isNull();
        assertThat(saved.getTimestamp()).isAfterOrEqualTo(before);
    }

    @Test
    void save_returnsRepositoryResult() {
        ChatMessageSaver saver = new ChatMessageSaver(chatRepository);
        ChatMessage incoming = new ChatMessage();
        ChatMessage persisted = new ChatMessage();
        persisted.setId("generated-id");
        when(chatRepository.save(any(ChatMessage.class))).thenReturn(persisted);

        assertThat(saver.save(incoming)).isSameAs(persisted);
    }
}
