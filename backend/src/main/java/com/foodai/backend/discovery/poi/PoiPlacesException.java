package com.foodai.backend.discovery.poi;

import com.foodai.backend.common.error.ApiException;
import org.springframework.http.HttpStatus;

/** Contract v2 errors, confined to Discovery Places; shared API errors stay unchanged. */
public final class PoiPlacesException extends ApiException {
    private final String code;

    public PoiPlacesException(HttpStatus status, String code, String message) {
        super(status, message);
        this.code = code;
    }

    public String getCode() { return code; }

    public static PoiPlacesException badRequest(String code, String message) {
        return new PoiPlacesException(HttpStatus.BAD_REQUEST, code, message);
    }

    public static PoiPlacesException unavailable() {
        return new PoiPlacesException(HttpStatus.SERVICE_UNAVAILABLE, "PROVIDER_UNAVAILABLE",
                "Dữ liệu địa điểm chưa sẵn sàng. Vui lòng thử lại sau.");
    }
}
