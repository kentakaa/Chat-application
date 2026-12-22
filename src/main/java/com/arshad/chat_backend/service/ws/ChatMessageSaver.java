package com.arshad.chat_backend.service.ws;

import com.arshad.chat_backend.entity.ChatMessage;
import com.arshad.chat_backend.repository.ChatRepository;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

@Component
public class ChatMessageSaver {

    private final ChatRepository chatRepository;

    public ChatMessageSaver(ChatRepository chatRepository) {
        this.chatRepository = chatRepository;
    }

    public ChatMessage save(ChatMessage incoming) {
        incoming.setId(null);
        incoming.setTimestamp(LocalDateTime.now());
        return chatRepository.save(incoming);
    }
}
