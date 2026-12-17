package com.foodai.backend.admin;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.LocalDateTime;
import java.time.ZoneOffset;

/** Explicit projection only. Never serialize persistence entities or arbitrary maps. */
public record AdminResponse<T>(boolean success, String message, T data, LocalDateTime timestamp,
                               @JsonInclude(JsonInclude.Include.NON_NULL) String code) {
    public static <T> AdminResponse<T> success(String message, T data) {
        return new AdminResponse<>(true, message, data, LocalDateTime.now(ZoneOffset.UTC), null);
    }
    public static AdminResponse<Void> error(String code, String message) {
        return new AdminResponse<>(false, message, null, LocalDateTime.now(ZoneOffset.UTC), code);
    }
}
