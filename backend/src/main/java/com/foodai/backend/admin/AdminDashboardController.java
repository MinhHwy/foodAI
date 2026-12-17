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
@RequestMapping("/api/v1/admin/dashboard")
public class AdminDashboardController {
    private final AdminDashboardService service;
    public AdminDashboardController(AdminDashboardService service) { this.service = service; }

    @GetMapping("/summary")
    public ResponseEntity<AdminResponse<AdminDashboardService.Summary>> summary(@AuthenticationPrincipal CurrentUser principal,HttpServletRequest request) {
        AdminAuthorization.require(principal);
        if(!request.getParameterMap().isEmpty())throw new AdminFailure(400,"INVALID_ADMIN_REQUEST");
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(AdminResponse.success("Admin summary loaded.",service.summary()));
    }

    @GetMapping("/trends")
    public ResponseEntity<AdminResponse<AdminDashboardService.Trends>> trends(
            @AuthenticationPrincipal CurrentUser principal, HttpServletRequest request) {
        AdminAuthorization.require(principal);
        var parameters = request.getParameterMap();
        if (parameters.keySet().stream().anyMatch(key -> !key.equals("days"))
                || parameters.values().stream().anyMatch(values -> values.length != 1))
            throw new AdminFailure(400, "INVALID_ADMIN_REQUEST");
        String value = request.getParameter("days");
        if (value != null && !value.matches("[1-9][0-9]?"))
            throw new AdminFailure(400, "INVALID_ADMIN_REQUEST");
        int days = value == null ? 30 : Integer.parseInt(value);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(AdminResponse.success("Admin trends loaded.", service.trends(days)));
    }
}
