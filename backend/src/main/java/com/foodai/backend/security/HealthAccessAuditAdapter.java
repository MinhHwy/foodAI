package com.foodai.backend.security;

import com.foodai.backend.service.AuditLogService;
import com.foodai.backend.service.AuditLogService.HealthAction;
import jakarta.servlet.http.HttpServletRequest;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** Reuses the internal audit service. No body, query, token, email or health-value logging. */
@Component
public class HealthAccessAuditAdapter {
    private static final String REQUEST_ID = HealthAccessAuditAdapter.class.getName() + ".requestId";
    private final AuditLogService audit;
    public HealthAccessAuditAdapter(AuditLogService audit) { this.audit = audit; }

    public void record(HttpServletRequest request, Long actorId, HealthAction action, Long objectId, boolean allowed) {
        Object existing = request.getAttribute(REQUEST_ID);
        String requestId = existing instanceof String id ? id : UUID.randomUUID().toString();
        request.setAttribute(REQUEST_ID, requestId);
        // No fallback to success: every exception propagates to the guard/security entry point.
        audit.recordHealthAccess(actorId, action, objectId, requestId, allowed);
    }
}
