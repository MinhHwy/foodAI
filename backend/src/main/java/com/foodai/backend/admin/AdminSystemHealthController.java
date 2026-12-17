package com.foodai.backend.admin;

import com.foodai.backend.auth.CurrentUser;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/admin")
public class AdminSystemHealthController {
    private final AdminSystemHealthService healthService;
    private final AdminDashboardService dashboardService;

    public AdminSystemHealthController(AdminSystemHealthService healthService, AdminDashboardService dashboardService) {
        this.healthService = healthService;
        this.dashboardService = dashboardService;
    }

    @GetMapping("/system-health")
    public ResponseEntity<AdminResponse<AdminSystemHealthService.HealthReport>> systemHealth(
            @AuthenticationPrincipal CurrentUser principal, HttpServletRequest request) {
        AdminAuthorization.require(principal);
        if (!request.getParameterMap().isEmpty()) throw new AdminFailure(400, "INVALID_ADMIN_REQUEST");
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(AdminResponse.success("Admin system health loaded.", healthService.inspect()));
    }

    @GetMapping("/dashboard/hitl-overview")
    public ResponseEntity<AdminResponse<AdminDashboardService.HitlOverview>> hitlOverview(
            @AuthenticationPrincipal CurrentUser principal, HttpServletRequest request) {
        AdminAuthorization.require(principal);
        if (!request.getParameterMap().isEmpty()) throw new AdminFailure(400, "INVALID_ADMIN_REQUEST");
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(AdminResponse.success("Admin HITL overview loaded.", dashboardService.hitlOverview()));
    }
}
