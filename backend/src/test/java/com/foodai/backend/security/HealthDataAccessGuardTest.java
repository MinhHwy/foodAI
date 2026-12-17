package com.foodai.backend.security;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import com.foodai.backend.auth.CurrentUser;
import com.foodai.backend.controller.FoodDiaryController;
import com.foodai.backend.entity.User;
import com.foodai.backend.exception.FoodApiException;
import com.foodai.backend.profile.controller.UserController;
import com.foodai.backend.repository.DiaryItemRepository;
import com.foodai.backend.repository.DiaryMealRepository;
import com.foodai.backend.service.AuditLogService.HealthAction;
import com.foodai.backend.service.CurrentFoodUser;
import java.util.Arrays;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerMapping;

class HealthDataAccessGuardTest {
    final CurrentFoodUser users = mock(CurrentFoodUser.class);
    final DiaryMealRepository meals = mock(DiaryMealRepository.class);
    final DiaryItemRepository items = mock(DiaryItemRepository.class);
    final HealthAccessAuditAdapter audit = mock(HealthAccessAuditAdapter.class);
    final HealthDataAccessGuard guard = new HealthDataAccessGuard(users, meals, items, audit);
    final MockHttpServletResponse response = new MockHttpServletResponse();
    @AfterEach void clear() { SecurityContextHolder.clearContext(); }

    private void login(String role) {
        var principal = new CurrentUser(7L, "test@example.invalid", "Synthetic", role, 0);
        var auth = new UsernamePasswordAuthenticationToken(principal, null, principal.authorities());
        SecurityContextHolder.getContext().setAuthentication(auth);
        when(users.require(auth)).thenReturn(new User(7L));
    }
    private static HandlerMethod handler(Class<?> type, String name) {
        return new HandlerMethod(mock(type), Arrays.stream(type.getDeclaredMethods()).filter(m -> m.getName().equals(name)).findFirst().orElseThrow());
    }
    private static MockHttpServletRequest request(String pattern, Map<String,String> ids) {
        var request = new MockHttpServletRequest("GET", pattern.replace("{mealId}", "12"));
        request.setAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE, pattern);
        request.setAttribute(HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE, ids);
        return request;
    }
    private static void status(int expected, Runnable action) {
        assertEquals(expected, assertThrows(HealthDataAccessGuard.Failure.class, action::run).getStatus().value());
    }
    @Test void anonymousDeniedBeforeIdentityOrDataQueries() {
        var request = request("/api/v1/me", Map.of());
        status(401, () -> guard.preHandle(request, response, handler(UserController.class,"me")));
        verify(audit).record(request, null, HealthAction.PROFILE_READ, null, false);
        verifyNoInteractions(users, meals, items);
    }
    @Test void profileSelfAccessRequiresSuccessfulAudit() {
        login("USER"); var request = request("/api/v1/me", Map.of());
        assertTrue(guard.preHandle(request, response, handler(UserController.class,"me")));
        verify(audit).record(request, 7L, HealthAction.PROFILE_READ, null, true);
        assertEquals("no-store", response.getHeader("Cache-Control"));
    }
    @Test void auditOutagePreventsAllowedAccess() {
        login("USER");
        doThrow(new IllegalStateException("TEST_ONLY")).when(audit).record(any(), any(), any(), any(), eq(true));
        status(503, () -> guard.preHandle(request("/api/v1/me", Map.of()), response, handler(UserController.class,"me")));
    }
    @Test void foreignDiaryOwnerDeniedForUserAndAdmin() {
        for (String role : new String[]{"USER","ADMIN"}) {
            login(role); var request = request("/api/v1/diary/meals/{mealId}", Map.of("mealId","12"));
            status(404, () -> guard.preHandle(request, response, handler(FoodDiaryController.class,"get")));
        }
        verify(meals, times(2)).existsByIdAndUserId(12L,7L);
        verify(audit, times(2)).record(any(), eq(7L), eq(HealthAction.DIARY_READ), eq(12L), eq(false));
    }
    @Test void ownershipLookupFailureFailsClosedAndIsDeniedAudited() {
        login("USER"); when(meals.existsByIdAndUserId(any(),any())).thenThrow(new IllegalStateException("TEST_ONLY"));
        status(503, () -> guard.preHandle(request("/api/v1/diary/meals/{mealId}",Map.of("mealId","12")), response,handler(FoodDiaryController.class,"get")));
        verify(audit).record(any(),eq(7L),eq(HealthAction.DIARY_READ),eq(12L),eq(false));
    }
    @Test void disabledOrIdentityMismatchCannotReadHealth() {
        login("USER"); when(users.require(any())).thenThrow(new FoodApiException(HttpStatus.FORBIDDEN,"Inactive"));
        status(403, () -> guard.preHandle(request("/api/v1/me",Map.of()),response,handler(UserController.class,"me")));
        doReturn(new User(99L)).when(users).require(any());
        status(401, () -> guard.preHandle(request("/api/v1/me",Map.of()),response,handler(UserController.class,"me")));
    }
    @Test void unknownHealthHandlerOrAliasCannotBypassRegistry() {
        login("ADMIN");
        status(404, () -> guard.preHandle(request("/api/v1/me/unknown",Map.of()),response,handler(UserController.class,"me")));
        status(404, () -> guard.preHandle(request("/api/v1/me",Map.of()),response,new Object()));
    }
    @Test void deniedAuditFailureStillPreventsAccess() {
        login("USER"); doThrow(new IllegalStateException("TEST_ONLY")).when(audit).record(any(),any(),any(),any(),eq(false));
        status(503, () -> guard.preHandle(request("/api/v1/diary/meals/{mealId}",Map.of("mealId","12")),response,handler(FoodDiaryController.class,"get")));
    }
    @Test void nonHealthOperationalRouteDoesNotReadPersonalDataOrAudit() {
        assertTrue(guard.preHandle(request("/api/v1/admin/dashboard/trends",Map.of()),response,new Object()));
        verifyNoInteractions(users,meals,items,audit);
    }
    @Test void encodedPathCannotBypassAuditAndHandlerIdentityStillEnforcesPolicy(){
        login("USER");var request=request("/api/v1/me",Map.of());request.setRequestURI("/api/v1/%6de");
        doThrow(new IllegalStateException("TEST_ONLY")).when(audit).record(any(),any(),any(),any(),eq(true));
        status(503,()->guard.preHandle(request,response,handler(UserController.class,"me")));
        assertTrue(HealthDataAccessConfiguration.protects(new MockHttpServletRequest("GET","/api/v1/%6de")));
    }
}
