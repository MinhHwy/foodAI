package com.foodai.backend.security;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.foodai.backend.auth.CurrentUser;
import com.foodai.backend.common.error.ApiExceptionHandler;
import com.foodai.backend.entity.User;
import com.foodai.backend.profile.controller.UserController;
import com.foodai.backend.profile.service.UserService;
import com.foodai.backend.repository.DiaryItemRepository;
import com.foodai.backend.repository.DiaryMealRepository;
import com.foodai.backend.repository.UserRepository;
import com.foodai.backend.service.AuditLogService;
import com.foodai.backend.service.CurrentFoodUser;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Configuration;
import org.springframework.mock.web.MockServletContext;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.method.annotation.AuthenticationPrincipalArgumentResolver;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.support.AnnotationConfigWebApplicationContext;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import tools.jackson.databind.ObjectMapper;

class HealthDataAccessRegistrationTest {
    @Configuration
    @EnableWebMvc
    static class MissingGuardConfig {
        @Bean HealthDataAccessConfiguration protection(
                org.springframework.beans.factory.ObjectProvider<HealthDataAccessGuard> guards) {
            return new HealthDataAccessConfiguration(guards);
        }
        @Bean UserService profiles() { return mock(UserService.class); }
        @Bean UserController userController(UserService service) { return new UserController(service); }
        @Bean ApiExceptionHandler errors() { return new ApiExceptionHandler(); }
        @Bean ObjectMapper mapper() { return new ObjectMapper(); }
    }

    @Test void missingGuardDependencyDeniesHealthAccessBeforeHandler() throws Exception {
        try (var context = new AnnotationConfigWebApplicationContext()) {
            context.setServletContext(new MockServletContext());
            context.register(MissingGuardConfig.class);
            context.refresh();
            MockMvcBuilders.webAppContextSetup(context).build().perform(get("/api/v1/me"))
                    .andExpect(status().isServiceUnavailable());
            verifyNoInteractions(context.getBean(UserService.class));
        }
    }

    @Configuration
    @EnableWebMvc
    @Import({HealthDataAccessConfiguration.class, HealthDataAccessGuard.class, HealthAccessAuditAdapter.class})
    static class Config {
        @Bean UserService profiles() { return mock(UserService.class); }
        @Bean UserController userController(UserService service) { return new UserController(service); }
        @Bean ApiExceptionHandler errors() { return new ApiExceptionHandler(); }
        @Bean ObjectMapper mapper() { return new ObjectMapper(); }
        @Bean AuditLogService audit() { return mock(AuditLogService.class, invocation -> {
            throw new IllegalStateException("TEST_ONLY audit outage");
        }); }
        @Bean UserRepository users() {
            var users = mock(UserRepository.class);
            var user = new User(7L); user.setEmail("test@example.invalid");
            when(users.findByEmail(user.getEmail())).thenReturn(Optional.of(user));
            return users;
        }
        @Bean CurrentFoodUser current(UserRepository users) { return new CurrentFoodUser(users); }
        @Bean DiaryMealRepository meals() { return mock(DiaryMealRepository.class); }
        @Bean DiaryItemRepository items() { return mock(DiaryItemRepository.class); }
        @Bean WebMvcConfigurer principalResolver() { return new WebMvcConfigurer() {
            @Override public void addArgumentResolvers(java.util.List<HandlerMethodArgumentResolver> resolvers) {
                resolvers.add(new AuthenticationPrincipalArgumentResolver());
            }
        }; }
    }

    @Test void registeredProfileGuardPreventsHandlerWhenAuditFails() throws Exception {
        try (var context = new AnnotationConfigWebApplicationContext()) {
            context.setServletContext(new MockServletContext());
            context.register(Config.class);
            context.refresh();
            var principal = new CurrentUser(7L, "test@example.invalid", "Synthetic", "USER", 0);
            var authentication = new UsernamePasswordAuthenticationToken(principal, null, principal.authorities());
            SecurityContextHolder.getContext().setAuthentication(authentication);
            try {
                MockMvcBuilders.webAppContextSetup(context).build().perform(get("/api/v1/me").principal(authentication))
                        .andExpect(status().isServiceUnavailable());
                verifyNoInteractions(context.getBean(UserService.class));
            } finally { SecurityContextHolder.clearContext(); }
        }
    }

    @Test void everyExistingPersonalHealthHandlerHasAnExplicitRegistryEntry() {
        for (Class<?> controller : java.util.List.of(UserController.class,
                com.foodai.backend.controller.FoodDiaryController.class,
                com.foodai.backend.recommendation.CookHomeController.class)) {
            for (var method : controller.getDeclaredMethods()) {
                String verb = method.isAnnotationPresent(org.springframework.web.bind.annotation.GetMapping.class) ? "GET"
                        : method.isAnnotationPresent(org.springframework.web.bind.annotation.PostMapping.class) ? "POST"
                        : method.isAnnotationPresent(org.springframework.web.bind.annotation.PutMapping.class) ? "PUT"
                        : method.isAnnotationPresent(org.springframework.web.bind.annotation.PatchMapping.class) ? "PATCH"
                        : method.isAnnotationPresent(org.springframework.web.bind.annotation.DeleteMapping.class) ? "DELETE" : null;
                if (verb != null) assertNotNull(HealthDataAccessConfiguration.routes().get(
                        controller.getName()+"#"+method.getName()+":"+verb), method.toString());
            }
        }
    }
}
