package com.foodai.backend.chat;

import java.util.List;

public record FoodChatResponse(
        boolean isFoodRelated,
        String reply,
        List<String> suggestedDishes,
        Integer estimatedCalories,
        String source
) {
    static FoodChatResponse fallback() {
        return new FoodChatResponse(true,
                "Trợ lý FoodAI hiện đang bận hoặc tạm quá tải, bạn vui lòng thử lại sau ít giây nhé!",
                List.of(), null, "FALLBACK");
    }

    static FoodChatResponse rateLimited() {
        return new FoodChatResponse(true,
                "Bạn đang gửi quá nhiều tin nhắn, vui lòng chờ một chút rồi thử lại nhé!",
                List.of(), null, "FALLBACK");
    }
}
