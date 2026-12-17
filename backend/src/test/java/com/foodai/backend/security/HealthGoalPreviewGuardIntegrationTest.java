package com.foodai.backend.security;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.foodai.backend.auth.CurrentUser;
import com.foodai.backend.common.error.ApiExceptionHandler;
import com.foodai.backend.entity.User;
import com.foodai.backend.profile.controller.UserController;
import com.foodai.backend.profile.dto.GoalPreviewResponse;
import com.foodai.backend.profile.service.UserService;
import com.foodai.backend.repository.DiaryItemRepository;
import com.foodai.backend.repository.DiaryMealRepository;
import com.foodai.backend.repository.UserRepository;
import com.foodai.backend.service.AuditLogService;
import com.foodai.backend.service.CurrentFoodUser;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockServletContext;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.method.annotation.AuthenticationPrincipalArgumentResolver;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.support.AnnotationConfigWebApplicationContext;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import tools.jackson.databind.ObjectMapper;

class HealthGoalPreviewGuardIntegrationTest {

    @Configuration
    @EnableWebMvc
    @Import({HealthDataAccessConfiguration.class, HealthDataAccessGuard.class, HealthAccessAuditAdapter.class})
    static class TestConfig {
        @Bean UserService userService() { return mock(UserService.class); }
        @Bean UserController userController(UserService service) { return new UserController(service); }
        @Bean ApiExceptionHandler errors() { return new ApiExceptionHandler(); }
        @Bean ObjectMapper mapper() { return new ObjectMapper(); }
        @Bean AuditLogService audit() { return mock(AuditLogService.class); }
        @Bean UserRepository users() {
            var repo = mock(UserRepository.class);
            var user = new User(42L);
            user.setEmail("phase39@example.invalid");
            when(repo.findByEmail("phase39@example.invalid")).thenReturn(Optional.of(user));
            return repo;
        }
        @Bean CurrentFoodUser current(UserRepository users) { return new CurrentFoodUser(users); }
        @Bean DiaryMealRepository meals() { return mock(DiaryMealRepository.class); }
        @Bean DiaryItemRepository items() { return mock(DiaryItemRepository.class); }
        @Bean WebMvcConfigurer principalResolver() {
            return new WebMvcConfigurer() {
                @Override public void addArgumentResolvers(List<HandlerMethodArgumentResolver> resolvers) {
                    resolvers.add(new AuthenticationPrincipalArgumentResolver());
                }
            };
        }
    }

    @Test
    void unauthenticatedPreviewIsRejectedWith401BeforeController() throws Exception {
        try (var context = new AnnotationConfigWebApplicationContext()) {
            context.setServletContext(new MockServletContext());
            context.register(TestConfig.class);
            context.refresh();
            MockMvc mvc = MockMvcBuilders.webAppContextSetup(context).build();

            mvc.perform(post("/api/v1/me/goals/preview")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"goalType\":\"MAINTAIN\"}"))
                    .andExpect(status().isUnauthorized())
                    .andExpect(header().string("Cache-Control", "no-store"));

            verifyNoInteractions(context.getBean(UserService.class));
        }
    }

    @Test
    void authenticatedPreviewPassesHealthGuardAndReturnsExactFixture() throws Exception {
        try (var context = new AnnotationConfigWebApplicationContext()) {
            context.setServletContext(new MockServletContext());
            context.register(TestConfig.class);
            context.refresh();

            UserService service = context.getBean(UserService.class);
            when(service.previewGoals(eq(42L), any())).thenReturn(new GoalPreviewResponse(
                    "MAINTAIN", null,
                    new BigDecimal("2491.63"),
                    new BigDecimal("186.87"),
                    new BigDecimal("280.31"),
                    new BigDecimal("69.21"),
                    new BigDecimal("1607.50"),
                    new BigDecimal("2491.63"),
                    "MIFFLIN_ST_JEOR", 30, 45, 25, 0, false,
                    "Tính theo Mifflin-St Jeor, duy trì năng lượng cân bằng bằng TDEE."));

            var principal = new CurrentUser(42L, "phase39@example.invalid", "Phase39", "USER", 0);
            var auth = new UsernamePasswordAuthenticationToken(principal, null, principal.authorities());
            SecurityContextHolder.getContext().setAuthentication(auth);
            try {
                MockMvc mvc = MockMvcBuilders.webAppContextSetup(context).build();
                mvc.perform(post("/api/v1/me/goals/preview")
                                .principal(auth)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"goalType\":\"MAINTAIN\"}"))
                        .andExpect(status().isOk())
                        .andExpect(header().string("Cache-Control", "no-store"))
                        .andExpect(jsonPath("$.estimatedBmrKcal").value(1607.50))
                        .andExpect(jsonPath("$.estimatedTdeeKcal").value(2491.63))
                        .andExpect(jsonPath("$.dailyCaloriesKcal").value(2491.63))
                        .andExpect(jsonPath("$.proteinTargetG").value(186.87))
                        .andExpect(jsonPath("$.carbsTargetG").value(280.31))
                        .andExpect(jsonPath("$.fatTargetG").value(69.21));

                verify(context.getBean(AuditLogService.class)).recordHealthAccess(
                        eq(42L), eq(AuditLogService.HealthAction.PROFILE_READ), eq(null), any(), eq(true));
            } finally {
                SecurityContextHolder.clearContext();
            }
        }
    }

    @Test
    void mismatchedPrincipalUserIdIsDeniedWith401() throws Exception {
        try (var context = new AnnotationConfigWebApplicationContext()) {
            context.setServletContext(new MockServletContext());
            context.register(TestConfig.class);
            context.refresh();

            var spoofed = new CurrentUser(999L, "phase39@example.invalid", "Spoof", "USER", 0);
            var auth = new UsernamePasswordAuthenticationToken(spoofed, null, spoofed.authorities());
            SecurityContextHolder.getContext().setAuthentication(auth);
            try {
                MockMvc mvc = MockMvcBuilders.webAppContextSetup(context).build();
                mvc.perform(post("/api/v1/me/goals/preview")
                                .principal(auth)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"goalType\":\"MAINTAIN\"}"))
                        .andExpect(status().isUnauthorized());
                verifyNoInteractions(context.getBean(UserService.class));
            } finally {
                SecurityContextHolder.clearContext();
            }
        }
    }
}
