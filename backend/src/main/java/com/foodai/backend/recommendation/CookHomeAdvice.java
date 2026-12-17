package com.foodai.backend.recommendation;

import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@Order(Ordered.HIGHEST_PRECEDENCE)
@RestControllerAdvice(assignableTypes=CookHomeController.class)
public class CookHomeAdvice {
    @ExceptionHandler(com.foodai.backend.security.HealthDataAccessGuard.Failure.class)
    public ResponseEntity<?> healthAccess(com.foodai.backend.security.HealthDataAccessGuard.Failure failure) {
        return error(failure.getStatus().value(), failure.getStatus().value() == 503 ? "RECOMMENDATIONS_UNAVAILABLE" : failure.code());
    }
    private ResponseEntity<RecommendationAdvice.Error> error(int status,String code){return ResponseEntity.status(status)
            .header("Cache-Control","no-store").body(new RecommendationAdvice.Error(false,code,code));}
    @ExceptionHandler(RecommendationController.Failure.class)
    public ResponseEntity<?> known(RecommendationController.Failure failure){return error(failure.status,failure.code);}
    @ExceptionHandler({IllegalArgumentException.class,
            org.springframework.http.converter.HttpMessageNotReadableException.class,
            org.springframework.web.bind.MethodArgumentNotValidException.class})
    public ResponseEntity<?> invalid(Exception ignored){return error(400,"INVALID_RECOMMENDATION_REQUEST");}
    @ExceptionHandler(Exception.class)
    public ResponseEntity<?> unavailable(Exception ignored){return error(503,"RECOMMENDATIONS_UNAVAILABLE");}
}
