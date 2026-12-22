package com.arshad.chat_backend.service.ws;

import java.util.List;

public record RoomSnapshot(String status, String initiator, List<String> members) {
}
