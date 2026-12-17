package com.foodai.backend.chat;

import java.util.List;

public record FoodChatRequest(
        String message,
        List<ChatMessage> history,
        String contextDate
) {
    public FoodChatRequest(String message, List<ChatMessage> history) {
        this(message, history, null);
    }

    public record ChatMessage(String role, String content) {}
}
