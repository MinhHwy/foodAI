package com.foodai.backend.security;

import com.foodai.backend.service.AuditLogService.HealthAction;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Map;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/** Fixed handler/method registry; new health handlers are denied until explicitly reviewed. */
@Configuration
public class HealthDataAccessConfiguration implements WebMvcConfigurer {
    public record Route(String controller, String handler, String method, String path, HealthAction action) {}
    private static final String PROFILE = "com.foodai.backend.profile.controller.UserController";
    private static final String DIARY = "com.foodai.backend.controller.FoodDiaryController";
    private static final String RECOMMEND = "com.foodai.backend.recommendation.RecommendationController";
    private static final String COOK = "com.foodai.backend.recommendation.CookHomeController";
    private static final Map<String, Route> ROUTES = Map.ofEntries(
            entry(PROFILE, "me", "GET", HealthAction.PROFILE_READ),
            entry(PROFILE, "patchProfile", "PATCH", HealthAction.PROFILE_WRITE),
            entry(PROFILE, "patchSettings", "PATCH", HealthAction.SETTINGS_WRITE),
            entry(PROFILE, "putGoals", "PUT", HealthAction.GOALS_WRITE),
            entry(PROFILE, "previewGoals", "POST", HealthAction.PROFILE_READ),
            entry(DIARY, "create", "POST", HealthAction.DIARY_CREATE),
            entry(DIARY, "get", "GET", HealthAction.DIARY_READ),
            entry(DIARY, "daily", "GET", HealthAction.DIARY_HISTORY),
            entry(DIARY, "dailySummary", "GET", HealthAction.DIARY_HISTORY),
            entry(DIARY, "history", "GET", HealthAction.DIARY_HISTORY),
            entry(DIARY, "updateMeal", "PATCH", HealthAction.DIARY_UPDATE),
            entry(DIARY, "updateItem", "PUT", HealthAction.DIARY_ITEM_UPDATE),
            entry(DIARY, "delete", "DELETE", HealthAction.DIARY_DELETE),
            entry(DIARY, "deleteItem", "DELETE", HealthAction.DIARY_ITEM_DELETE),
            entry(RECOMMEND, "nextMeal", "POST", HealthAction.NEXT_MEAL),
            entry(RECOMMEND, "eatOut", "POST", HealthAction.NEXT_MEAL),
            entry(COOK, "menus", "POST", HealthAction.COOK_HOME),
            entry(COOK, "dish", "POST", HealthAction.COOK_HOME),
            entry(COOK, "catalog", "GET", HealthAction.COOK_HOME));
    private final org.springframework.beans.factory.ObjectProvider<HealthDataAccessGuard> guards;
    public HealthDataAccessConfiguration(org.springframework.beans.factory.ObjectProvider<HealthDataAccessGuard> guards) {
        this.guards = guards;
    }

    private static Map.Entry<String, Route> entry(String controller, String handler, String method, HealthAction action) {
        String path;
        if (controller.equals(PROFILE)) path = "/api/v1/me" + switch (handler) {
            case "me" -> ""; case "patchProfile" -> "/profile"; case "patchSettings" -> "/settings";
            case "putGoals" -> "/goals"; case "previewGoals" -> "/goals/preview";
            default -> throw new IllegalArgumentException("Unregistered profile handler");
        };
        else if (controller.equals(DIARY)) path = "/api/v1/diary" + switch (handler) {
            case "create" -> "/meals"; case "get", "updateMeal", "delete" -> "/meals/{mealId}";
            case "updateItem", "deleteItem" -> "/meals/{mealId}/items/{itemId}";
            case "daily" -> "/daily"; case "dailySummary" -> "/daily-summary"; case "history" -> "/history";
            default -> throw new IllegalArgumentException("Unregistered diary handler");
        };
        else if (controller.equals(RECOMMEND)) path = switch (handler) {
            case "nextMeal" -> "/api/v1/recommendations/next-meal";
            case "eatOut" -> "/api/v1/recommendations/eat-out";
            default -> throw new IllegalArgumentException("Unregistered recommendation handler");
        };
        else path = "/api/v1/recommendations/cook-home/" + handler;
        return Map.entry(controller + "#" + handler + ":" + method, new Route(controller, handler, method, path, action));
    }
    public static Map<String, Route> routes() { return ROUTES; }
    public static Route route(HandlerMethod handler, String method) {
        return ROUTES.get(handler.getMethod().getDeclaringClass().getName() + "#" + handler.getMethod().getName() + ":" + method);
    }
    public static boolean protects(HttpServletRequest request) {
        Object pattern=request.getAttribute(org.springframework.web.servlet.HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE);
        String path=pattern!=null?pattern.toString():org.springframework.web.util.UriUtils.decode(
                request.getRequestURI().substring(request.getContextPath().length()),java.nio.charset.StandardCharsets.UTF_8);
        return path.equals("/api/v1/me") || path.startsWith("/api/v1/me/")
                || path.equals("/api/v1/diary") || path.startsWith("/api/v1/diary/")
                || path.equals("/api/v1/recommendations/next-meal")
                || path.equals("/api/v1/recommendations/eat-out")
                || path.equals("/api/v1/recommendations/cook-home") || path.startsWith("/api/v1/recommendations/cook-home/");
    }
    public static boolean personalHandler(Object handler){
        if(!(handler instanceof HandlerMethod method))return false;
        String type=method.getMethod().getDeclaringClass().getName();
        return java.util.Set.of(PROFILE,DIARY,COOK).contains(type)
                ||type.equals(RECOMMEND)&&!java.util.Set.of("menus","chains","compare").contains(method.getMethod().getName());
    }
    @Override public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new org.springframework.web.servlet.HandlerInterceptor() {
            @Override public boolean preHandle(HttpServletRequest request,
                    jakarta.servlet.http.HttpServletResponse response, Object handler) {
                if (!personalHandler(handler) && !protects(request)) return true;
                response.setHeader("Cache-Control", "no-store");
                HealthDataAccessGuard guard;
                try { guard = guards.getObject(); }
                catch (org.springframework.beans.BeansException unavailable) {
                    throw new HealthDataAccessGuard.Failure(org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE,
                            "ACCESS_CHECK_UNAVAILABLE");
                }
                return guard.preHandle(request, response, handler);
            }
        });
    }
}
