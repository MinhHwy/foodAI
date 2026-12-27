package com.foodai.backend.chat;

import com.foodai.backend.auth.CurrentUser;
import com.foodai.backend.entity.UserSettings;
import com.foodai.backend.repository.UserSettingsRepository;
import java.time.LocalDateTime;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/chat")
public class ChatConsentController {

    private final UserSettingsRepository settingsRepository;

    public ChatConsentController(UserSettingsRepository settingsRepository) {
        this.settingsRepository = settingsRepository;
    }

    @GetMapping("/consent")
    public ResponseEntity<ChatConsentResponse> getConsent(@AuthenticationPrincipal CurrentUser principal) {
        UserSettings settings = settingsRepository.findById(principal.userId()).orElse(null);
        if (settings == null) {
            return ResponseEntity.ok(new ChatConsentResponse(false, null));
        }
        boolean consented = Boolean.TRUE.equals(settings.getChatAiConsent());
        return ResponseEntity.ok(new ChatConsentResponse(consented, consented ? settings.getChatAiConsentAt() : null));
    }

    @PutMapping("/consent")
    public ResponseEntity<ChatConsentResponse> updateConsent(
            @AuthenticationPrincipal CurrentUser principal,
            @RequestBody ChatConsentRequest request) {
        UserSettings settings = settingsRepository.findById(principal.userId()).orElse(null);
        if (settings == null) {
            return ResponseEntity.ok(new ChatConsentResponse(false, null));
        }
        boolean consented = Boolean.TRUE.equals(request.consented());
        settings.setChatAiConsent(consented);
        if (consented) {
            settings.setChatAiConsentAt(LocalDateTime.now());
        }
        settingsRepository.save(settings);
        return ResponseEntity.ok(new ChatConsentResponse(consented, consented ? settings.getChatAiConsentAt() : null));
    }
}
