package com.foodai.backend.security;

import com.foodai.backend.auth.CurrentUser;
import com.foodai.backend.common.error.ApiException;
import com.foodai.backend.entity.User;
import com.foodai.backend.exception.FoodApiException;
import com.foodai.backend.repository.DiaryItemRepository;
import com.foodai.backend.repository.DiaryMealRepository;
import com.foodai.backend.service.AuditLogService.HealthAction;
import com.foodai.backend.service.CurrentFoodUser;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.HandlerMapping;

/** Self-service enforcement using existing identity and ownership checks, before health handlers. */
@Component
@org.springframework.context.annotation.Lazy
public class HealthDataAccessGuard implements HandlerInterceptor {
    public static final class Failure extends ApiException {
        private final String code;
        public Failure(HttpStatus status, String code) { super(status, "Health data access unavailable or denied."); this.code = code; }
        public String code() { return code; }
    }
    private final CurrentFoodUser users;
    private final DiaryMealRepository meals;
    private final DiaryItemRepository items;
    private final HealthAccessAuditAdapter audit;
    public HealthDataAccessGuard(CurrentFoodUser users, DiaryMealRepository meals,
                                 DiaryItemRepository items, HealthAccessAuditAdapter audit) {
        this.users = users; this.meals = meals; this.items = items; this.audit = audit;
    }

    @Override public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if (!HealthDataAccessConfiguration.personalHandler(handler)&&!HealthDataAccessConfiguration.protects(request)) return true;
        response.setHeader("Cache-Control", "no-store");
        HealthDataAccessConfiguration.Route route = handler instanceof HandlerMethod method
                ? HealthDataAccessConfiguration.route(method, request.getMethod()) : null;
        Object pattern = request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE);
        if (route != null && !route.path().equals(String.valueOf(pattern))) route = null;
        HealthAction action = route == null ? HealthAction.UNKNOWN_ROUTE : route.action();
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        CurrentUser principal = auth != null && auth.isAuthenticated() && auth.getPrincipal() instanceof CurrentUser user ? user : null;
        if (principal == null || principal.userId() == null)
            return deny(request, null, action, null, HttpStatus.UNAUTHORIZED, "UNAUTHORIZED");
        User user;
        try { user = users.require(auth); }
        catch (FoodApiException inactive) {
            return deny(request, principal.userId(), action, null, inactive.getStatus(), "ACCESS_DENIED");
        } catch (RuntimeException unavailable) {
            return deny(request, principal.userId(), action, null, HttpStatus.SERVICE_UNAVAILABLE, "ACCESS_CHECK_UNAVAILABLE");
        }
        if (!principal.userId().equals(user.getId()))
            return deny(request, null, action, null, HttpStatus.UNAUTHORIZED, "UNAUTHORIZED");
        if (route == null)
            return deny(request, user.getId(), action, null, HttpStatus.NOT_FOUND, "HEALTH_ROUTE_NOT_REGISTERED");
        Long mealId, itemId;
        try { mealId = pathId(request, "mealId"); itemId = pathId(request, "itemId"); }
        catch (Failure invalid) { return deny(request, user.getId(), action, null, HttpStatus.BAD_REQUEST, "INVALID_REQUEST"); }
        boolean owned;
        try { owned = (mealId == null || meals.existsByIdAndUserId(mealId, user.getId()))
                    && (itemId == null || mealId != null && items.existsByIdAndMealId(itemId, mealId)); }
        catch (RuntimeException unavailable) {
            return deny(request, user.getId(), action, mealId, HttpStatus.SERVICE_UNAVAILABLE, "ACCESS_CHECK_UNAVAILABLE");
        }
        if (!owned) return deny(request, user.getId(), action, mealId, HttpStatus.NOT_FOUND, "DIARY_RESOURCE_NOT_FOUND");
        try { audit.record(request, user.getId(), action, itemId == null ? mealId : itemId, true); }
        catch (RuntimeException unavailable) { throw new Failure(HttpStatus.SERVICE_UNAVAILABLE, "ACCESS_AUDIT_UNAVAILABLE"); }
        return true;
    }

    private boolean deny(HttpServletRequest request, Long actor, HealthAction action, Long resource, HttpStatus status, String code) {
        try { audit.record(request, actor, action, resource, false); }
        catch (RuntimeException unavailable) { throw new Failure(HttpStatus.SERVICE_UNAVAILABLE, "ACCESS_AUDIT_UNAVAILABLE"); }
        throw new Failure(status, code);
    }
    private static Long pathId(HttpServletRequest request, String key) {
        Object attribute = request.getAttribute(HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE);
        if (!(attribute instanceof Map<?, ?> variables) || !variables.containsKey(key)) return null;
        try {
            long id = Long.parseLong(String.valueOf(variables.get(key)));
            if (id > 0) return id;
        } catch (NumberFormatException invalid) { throw new Failure(HttpStatus.BAD_REQUEST, "INVALID_REQUEST"); }
        throw new Failure(HttpStatus.BAD_REQUEST, "INVALID_REQUEST");
    }
}
