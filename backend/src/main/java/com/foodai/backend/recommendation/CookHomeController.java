package com.foodai.backend.recommendation;

import com.foodai.backend.auth.CurrentUser;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.JsonNode;

@RestController
@RequestMapping("/api/v1/recommendations/cook-home")
public class CookHomeController {
    private final ObjectProvider<CookHomeService> services;
    public CookHomeController(ObjectProvider<CookHomeService> services){this.services=services;}
    @PostMapping(value="/menus",consumes="application/json")
    public ResponseEntity<?> menus(@AuthenticationPrincipal CurrentUser user,@RequestBody JsonNode body,
                                   jakarta.servlet.http.HttpServletRequest request){
        if(user==null||user.userId()==null)throw new RecommendationController.Failure(401,"UNAUTHORIZED");
        if(!request.getParameterMap().isEmpty())throw new IllegalArgumentException("INVALID_RECOMMENDATION_REQUEST");
        var parsed=CookHomeContract.parse(body);var service=services.getIfAvailable();
        if(service==null)throw new RecommendationController.Failure(503,"RECOMMENDATIONS_NOT_CONFIGURED");
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(service.recommend(user.userId(), parsed));
    }

    @PostMapping(value="/dish",consumes="application/json")
    public ResponseEntity<?> dish(
            @AuthenticationPrincipal CurrentUser user,
            @jakarta.validation.Valid @RequestBody CookHomeDishContract.Request request){
        if(user==null||user.userId()==null)throw new RecommendationController.Failure(401,"UNAUTHORIZED");
        if(request==null || (request.foodId()==null && request.recipeId()==null))
            throw new IllegalArgumentException("INVALID_RECOMMENDATION_REQUEST");
        var service=services.getIfAvailable();
        if(service==null)throw new RecommendationController.Failure(503,"RECOMMENDATIONS_NOT_CONFIGURED");
        var result=service.dish(user.userId(),request);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(request.optIn()?result.metadata().present(result):result);
    }
}
