package com.foodai.backend.chat;

import java.time.LocalDateTime;

public record ChatConsentResponse(boolean consented, LocalDateTime consentedAt) {}
