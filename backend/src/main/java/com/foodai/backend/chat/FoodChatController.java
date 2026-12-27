package com.foodai.backend.chat;

import com.foodai.backend.auth.CurrentUser;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/chat")
public class FoodChatController {

    private final FoodChatService chatService;

    public FoodChatController(FoodChatService chatService) {
        this.chatService = chatService;
    }

    @PostMapping("/food-assistant")
    public ResponseEntity<FoodChatResponse> chat(
            @RequestBody FoodChatRequest request,
            @AuthenticationPrincipal CurrentUser principal,
            Authentication auth) {
        String userKey = auth != null ? auth.getName() : "anonymous";
        Long userId = principal != null ? principal.userId() : null;
        FoodChatResponse response = chatService.chat(userKey, userId, request);
        return ResponseEntity.ok(response);
    }
}
