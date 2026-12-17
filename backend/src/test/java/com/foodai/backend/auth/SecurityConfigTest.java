package com.foodai.backend.auth;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.cors.CorsConfiguration;
import tools.jackson.databind.ObjectMapper;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.data.domain.Page;
import com.foodai.backend.controller.AuditLogController;
import com.foodai.backend.controller.FoodImageUploadController;
import com.foodai.backend.entity.User;
import com.foodai.backend.repository.UserRepository;
import com.foodai.backend.service.AuditLogService;
import com.foodai.backend.service.CloudinaryService;
import com.foodai.backend.admin.*;

@WebMvcTest(controllers={AuditLogController.class,AdminResourceController.class,FoodImageUploadController.class})
@Import(SecurityConfig.class)
class SecurityConfigTest {
    @Autowired MockMvc mvc;
    @Autowired org.springframework.web.context.WebApplicationContext context;
    @MockitoBean JwtTokenService tokens;
    @MockitoBean UserRepository users;
    @MockitoBean AuditLogService audit;
    @MockitoBean AdminReadService reads;
    @MockitoBean AdminMutationService mutations;
    @MockitoBean CloudinaryService cloudinaryService;

    @org.junit.jupiter.api.BeforeEach void useActualSecurityChainWithoutDuplicateServletJwtRegistration() {
        // Exercise the production chain, including its JWT filter once. A standalone
        // servlet registration of the same filter before this chain would be cleared
        // by SecurityContextHolderFilter and would not represent production ordering.
        mvc=org.springframework.test.web.servlet.setup.MockMvcBuilders.webAppContextSetup(context)
                .addFilters(context.getBean("springSecurityFilterChain",jakarta.servlet.Filter.class)).build();
    }

    private void authenticate(User.Role role) {
        var claims=mock(io.jsonwebtoken.Claims.class);
        when(claims.getSubject()).thenReturn("7");when(claims.get("ver")).thenReturn(0);
        when(tokens.parse("synthetic")).thenReturn(claims);
        var user=new User(7L);user.setEmail("synthetic@example.invalid");user.setRole(role);user.setTokenVersion(0);
        when(users.findById(7L)).thenReturn(java.util.Optional.of(user));
    }

    @Test void legacyAuditReadsRequireDatabaseAdminAndDemotionTakesEffectNextRequest() throws Exception {
        authenticate(User.Role.ADMIN);
        when(audit.getAllAuditLogs(any())).thenReturn(Page.empty());
        mvc.perform(get("/api/v1/audit-logs").header("Authorization","Bearer synthetic")).andExpect(status().isOk());
        authenticate(User.Role.USER);
        mvc.perform(get("/api/v1/audit-logs").header("Authorization","Bearer synthetic")).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/audit-logs/actions").header("Authorization","Bearer synthetic")).andExpect(status().isForbidden());
        verify(audit,times(1)).getAllAuditLogs(any());
    }

    @Test void publicAuditPostNeverInvokesInternalWriterForAnyRole() throws Exception {
        for(var role:User.Role.values()){
            authenticate(role);
            mvc.perform(post("/api/v1/audit-logs").header("Authorization","Bearer synthetic")
                    .contentType("application/json").content("{}"))
                    .andExpect(status().isForbidden());
        }
        mvc.perform(post("/api/v1/audit-logs").contentType("application/json").content("{}"))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(audit);
    }

    @Test void agreedAdminAuditApiKeepsEnvelopePaginationAndReadOnlyPolicy() throws Exception {
        authenticate(User.Role.ADMIN);
        when(reads.list(eq(AdminResourcePolicy.Resource.audit_logs),any())).thenReturn(
                new AdminReadService.Page(List.of(),0,20,0,0));
        mvc.perform(get("/api/v1/admin/audit-logs").header("Authorization","Bearer synthetic"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.totalElements").value(0));
        authenticate(User.Role.USER);
        mvc.perform(get("/api/v1/admin/audit-logs").header("Authorization","Bearer synthetic"))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("ADMIN_REQUIRED"));
        verifyNoInteractions(mutations);
    }

    @Test void unavailableAuditReadDoesNotReturnFakeSuccess() throws Exception {
        authenticate(User.Role.ADMIN);
        when(reads.list(eq(AdminResourcePolicy.Resource.audit_logs),any())).thenThrow(new AdminFailure(503,"ADMIN_DATA_UNAVAILABLE"));
        mvc.perform(get("/api/v1/admin/audit-logs").header("Authorization","Bearer synthetic"))
                .andExpect(status().isServiceUnavailable()).andExpect(jsonPath("$.success").value(false));
    }
    @Test
    void corsUsesOnlyEnvironmentConfiguredOrigins() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/diary/daily");
        CorsConfiguration cors = new SecurityConfig(new ObjectMapper())
                .corsConfigurationSource("https://foodai.example, https://admin.foodai.example")
                .getCorsConfiguration(request);

        assertNotNull(cors);
        assertEquals(List.of("https://foodai.example", "https://admin.foodai.example"),
                cors.getAllowedOrigins());
        assertFalse(cors.getAllowedOrigins().contains("*"));
    }

    @Test
    void corsExposesEtagHeaderForAllowedOriginWithoutWildcard() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/admin/users/131");
        CorsConfiguration cors = new SecurityConfig(new ObjectMapper())
                .corsConfigurationSource("http://localhost:3000,http://127.0.0.1:5500")
                .getCorsConfiguration(request);

        assertNotNull(cors);
        assertEquals(List.of("http://localhost:3000", "http://127.0.0.1:5500"), cors.getAllowedOrigins());
        assertFalse(cors.getAllowedOrigins().contains("*"));
        assertNotNull(cors.getExposedHeaders());
        org.junit.jupiter.api.Assertions.assertTrue(cors.getExposedHeaders().contains("ETag"));

        authenticate(User.Role.ADMIN);
        when(reads.list(eq(AdminResourcePolicy.Resource.users), any()))
                .thenReturn(org.mockito.Mockito.mock(com.foodai.backend.admin.AdminReadService.Page.class));
        mvc.perform(get("/api/v1/admin/users")
                        .header("Origin", "http://127.0.0.1:5500")
                        .header("Authorization", "Bearer synthetic"))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header()
                        .string("Access-Control-Allow-Origin", "http://127.0.0.1:5500"))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header()
                        .string("Access-Control-Expose-Headers", org.hamcrest.Matchers.containsString("ETag")));
    }

    @Test
    void securityConfigPermitsGetLocalImagesAndProtectsUploadAndRecognition() throws Exception {
        when(cloudinaryService.resolveLocalImage("food_1734420000000_0123456789abcdef0123456789abcdef.jpg")).thenReturn(null);
        mvc.perform(get("/api/v1/images/local/food_1734420000000_0123456789abcdef0123456789abcdef.jpg"))
                .andExpect(status().isNotFound());
        mvc.perform(post("/api/v1/images/upload"))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/api/v1/recognitions/sessions").contentType("application/json").content("{}"))
                .andExpect(status().isUnauthorized());
    }
}
