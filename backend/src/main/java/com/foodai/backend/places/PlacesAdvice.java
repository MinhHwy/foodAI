package com.foodai.backend.places;

import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@Order(Ordered.HIGHEST_PRECEDENCE)
@RestControllerAdvice(assignableTypes = {PlacesController.class, LocationSearchController.class})
public class PlacesAdvice {
    public record Error(boolean success, String code, String message) {}
    @ExceptionHandler(PlacesFailure.class)
    public ResponseEntity<Error> known(PlacesFailure ex) {
        return ResponseEntity.status(ex.status).header("Cache-Control","no-store")
                .body(new Error(false, ex.code, ex.getMessage()));
    }
    @ExceptionHandler({org.springframework.web.bind.MethodArgumentNotValidException.class,
        org.springframework.http.converter.HttpMessageNotReadableException.class})
    public ResponseEntity<Error> invalid(Exception ignored) {
        // Never expose rejected coordinate values, binding errors, request bodies or causes.
        return ResponseEntity.badRequest().header("Cache-Control","no-store")
                .body(new Error(false,"INVALID_SEARCH","Vị trí, bán kính, bộ lọc hoặc đồng ý chia sẻ chưa hợp lệ."));
    }
    @ExceptionHandler(Exception.class)
    public ResponseEntity<Error> unexpected(Exception ignored) {
        return ResponseEntity.internalServerError().header("Cache-Control","no-store")
                .body(new Error(false,"PLACES_UNAVAILABLE","Chưa thể tìm địa điểm. Hãy thử lại sau."));
    }
}
