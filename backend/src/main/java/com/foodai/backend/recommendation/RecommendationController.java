package com.foodai.backend.recommendation;

import com.foodai.backend.auth.CurrentUser;
import jakarta.validation.Valid;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import static com.foodai.backend.recommendation.RecommendationContract.*;

@RestController
@RequestMapping("/api/v1/recommendations")
public class RecommendationController {
    private final ObjectProvider<RecommendationService> services;
    private final ObjectProvider<NextMealRecommendationService> nextMealServices;
    private final ObjectProvider<HitlCatalogNextMealService> hitlFallbackServices;
    public RecommendationController(ObjectProvider<RecommendationService> services) {
        this(services, null, null);
    }
    public RecommendationController(ObjectProvider<RecommendationService> services,
                                    ObjectProvider<NextMealRecommendationService> nextMealServices) {
        this(services, nextMealServices, null);
    }
    @org.springframework.beans.factory.annotation.Autowired
    public RecommendationController(ObjectProvider<RecommendationService> services,
                                    ObjectProvider<NextMealRecommendationService> nextMealServices,
                                    ObjectProvider<HitlCatalogNextMealService> hitlFallbackServices) {
        this.services=services;
        this.nextMealServices=nextMealServices;
        this.hitlFallbackServices=hitlFallbackServices;
    }
    @PostMapping("/menus")
    public ResponseEntity<Response> menus(@AuthenticationPrincipal CurrentUser user,@Valid @RequestBody Request request) {
        if(user==null || user.userId()==null) throw new Failure(401,"UNAUTHORIZED");
        var service=services.getIfAvailable();
        if(service==null) throw new Failure(503,"RECOMMENDATIONS_NOT_CONFIGURED");
        Response body = service.recommend(request, user.userId());
        if (body == null) body = service.recommend(request);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(body);
    }
    private RecommendationService service(CurrentUser user){
        if(user==null||user.userId()==null)throw new Failure(401,"UNAUTHORIZED");
        var service=services.getIfAvailable();if(service==null)throw new Failure(503,"RECOMMENDATIONS_NOT_CONFIGURED");return service;
    }
    @GetMapping("/chains")
    public ResponseEntity<ChainPricingContract.ChainsResponse> chains(@AuthenticationPrincipal CurrentUser user,jakarta.servlet.http.HttpServletRequest request){
        var service=service(user);var parameters=request.getParameterMap();
        if(!parameters.keySet().equals(java.util.Set.of("region","priceChannel"))||parameters.values().stream().anyMatch(v->v.length!=1))throw new IllegalArgumentException("INVALID_RECOMMENDATION_REQUEST");
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(service.chains(request.getParameter("region"),request.getParameter("priceChannel")));
    }
    @PostMapping(value="/menus/compare-chains",consumes="application/json")
    public ResponseEntity<ChainPricingContract.CompareResponse> compare(@AuthenticationPrincipal CurrentUser user,jakarta.servlet.http.HttpServletRequest request)throws java.io.IOException{
        var service=service(user);
        if(!request.getParameterMap().isEmpty())throw new IllegalArgumentException("INVALID_RECOMMENDATION_REQUEST");
        byte[] bytes=request.getInputStream().readNBytes(65537);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(service.compare(ChainPricingContract.parse(bytes)));
    }
    @PostMapping(value="/next-meal",consumes="application/json")
    public ResponseEntity<NextMealContract.Response> nextMeal(
            @AuthenticationPrincipal CurrentUser user,
            @Valid @RequestBody(required = false) NextMealContract.Request request) {
        if(user==null || user.userId()==null) throw new Failure(401,"UNAUTHORIZED");
        var service=nextMealServices==null ? null : nextMealServices.getIfAvailable();
        if(service!=null) {
            return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(service.recommend(user.userId(), request));
        }
        var fallback=hitlFallbackServices==null ? null : hitlFallbackServices.getIfAvailable();
        if(fallback!=null) {
            return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(fallback.recommend(user.userId(), request));
        }
        throw new Failure(503,"RECOMMENDATIONS_UNAVAILABLE");
    }

    @PostMapping(value="/eat-out",consumes="application/json")
    public ResponseEntity<EatOutRecommendationContract.Response> eatOut(
            @AuthenticationPrincipal CurrentUser user,
            @Valid @RequestBody(required = false) EatOutRecommendationContract.Request request) {
        if(user==null || user.userId()==null) throw new Failure(401,"UNAUTHORIZED");
        var hitl=hitlFallbackServices==null ? null : hitlFallbackServices.getIfAvailable();
        if(hitl==null) throw new Failure(503,"RECOMMENDATIONS_UNAVAILABLE");
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(hitl.recommendEatOut(user.userId(), request));
    }

    static class Failure extends RuntimeException {
        final int status; final String code;
        Failure(int status,String code) { super(code);this.status=status;this.code=code; }
    }
}
