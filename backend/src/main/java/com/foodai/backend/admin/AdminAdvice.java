package com.foodai.backend.admin;

import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@Order(Ordered.HIGHEST_PRECEDENCE)
@RestControllerAdvice(basePackageClasses = AdminDashboardController.class)
public class AdminAdvice {
    @ExceptionHandler(AdminFailure.class)
    public ResponseEntity<?> known(AdminFailure failure) {
        if (failure.status() == 401) {
            return ResponseEntity.status(401).cacheControl(CacheControl.noStore()).body(java.util.Map.of(
                    "type", "about:blank", "title", "Unauthorized", "status", 401,
                    "detail", "Authentication required.", "timestamp", java.time.Instant.now().toString()));
        }
        String message = failure.status() == 403 ? "Admin access required." : failure.getMessage();
        var response=ResponseEntity.status(failure.status()).cacheControl(CacheControl.noStore());
        if(failure.code().equals("REQUEST_IN_PROGRESS"))response.header("Retry-After","1");
        return response
                .body(AdminResponse.error(failure.code(), message));
    }
    @ExceptionHandler({org.springframework.http.converter.HttpMessageNotReadableException.class,org.springframework.web.method.annotation.MethodArgumentTypeMismatchException.class})
    public ResponseEntity<?> invalid(Exception failure){return ResponseEntity.badRequest().cacheControl(CacheControl.noStore()).body(AdminResponse.error("INVALID_ADMIN_REQUEST","Invalid admin request."));}
    @ExceptionHandler(org.springframework.dao.DataIntegrityViolationException.class)
    public ResponseEntity<?> conflict(Exception failure){return ResponseEntity.status(409).cacheControl(CacheControl.noStore()).body(AdminResponse.error("RESOURCE_CONFLICT","Resource is referenced or conflicts with existing data."));}
    @ExceptionHandler(Exception.class)
    public ResponseEntity<?> unavailable(Exception failure) {
        org.slf4j.LoggerFactory.getLogger(AdminAdvice.class)
                .warn("Admin endpoint error: {}", failure.getClass().getName());
        // No exception/SQL details or sensitive row values in the response.
        return ResponseEntity.status(503).cacheControl(CacheControl.noStore())
                .body(AdminResponse.error("ADMIN_DATA_UNAVAILABLE", "Admin data unavailable."));
    }
}
