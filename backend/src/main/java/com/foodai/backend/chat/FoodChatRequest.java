package com.foodai.backend.chat;

import java.util.List;

public record FoodChatRequest(
        String message,
        List<ChatMessage> history
) {
    public record ChatMessage(String role, String content) {}
}
