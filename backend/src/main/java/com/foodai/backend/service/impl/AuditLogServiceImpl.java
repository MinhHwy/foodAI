package com.foodai.backend.service.impl;

import com.foodai.backend.dto.request.CreateAuditLogRequest;
import com.foodai.backend.dto.response.AuditLogResponse;
import com.foodai.backend.entity.AuditLog;
import com.foodai.backend.entity.User;
import com.foodai.backend.repository.AuditLogRepository;
import com.foodai.backend.service.AuditLogService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Propagation;

import java.util.*;

/**
 * [BE-11] Triển khai ghi nhật ký kiểm toán và khử trùng dữ liệu nhạy cảm (NFR08)
 */
@Service
public class AuditLogServiceImpl implements AuditLogService {

    private static final Logger log = LoggerFactory.getLogger(AuditLogServiceImpl.class);

    // Danh sách các từ khóa dữ liệu bí mật cần khử trùng (Masking/Removal) theo tiêu chuẩn OWASP / Proposal NFR08
    private static String actionIdentifier(String value) {
        if (value == null || !value.matches("[A-Z][A-Z0-9_]{0,79}"))
            throw new IllegalArgumentException("Invalid audit action identifier");
        return value;
    }

    private final AuditLogRepository auditLogRepository;

    public AuditLogServiceImpl(AuditLogRepository auditLogRepository) {
        this.auditLogRepository = auditLogRepository;
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void recordHealthAccess(Long actorId, HealthAction action, Long objectId, String requestId, boolean allowed) {
        if (action == null || allowed && actorId == null || actorId != null && actorId <= 0
                || objectId != null && objectId <= 0 || requestId == null)
            throw new IllegalArgumentException("Invalid access audit metadata");
        UUID id = UUID.fromString(requestId);
        if (id.version() != 4 || !id.toString().equals(requestId))
            throw new IllegalArgumentException("Invalid request identifier");
        AuditLog access = new AuditLog(actorId == null ? null : new User(actorId), null,
                allowed ? "HEALTH_ACCESS_ALLOWED" : "HEALTH_ACCESS_DENIED", "HEALTH_" + action.name(), objectId,
                allowed ? AuditLog.Outcome.SUCCESS : AuditLog.Outcome.FAILURE,
                Map.of("requestId", requestId, "purpose", "SELF_SERVICE", "outcomeKind", allowed ? "SUCCESS" : "DENIED","clockBasis","UTC"));
        access.setCreatedAt(java.time.LocalDateTime.now(java.time.ZoneOffset.UTC));
        // Flush now; the REQUIRES_NEW proxy commits before the guard invokes the health handler.
        auditLogRepository.saveAndFlush(access);
    }

    @Override
    @Transactional
    public AuditLogResponse recordAuditLog(Long actorUserId, String actorEmail, String actionCode,
                                           String objectType, Long objectId, AuditLog.Outcome outcome,
                                           Map<String, Object> details) {

        // Khử trùng các trường nhạy cảm để đảm bảo NFR08 không ghi lọt mật khẩu hay token vào log
        actionIdentifier(actionCode);
        if (objectType != null && !objectType.matches("[A-Za-z][A-Za-z0-9_]{0,79}"))
            throw new IllegalArgumentException("Invalid audit resource identifier");
        Map<String, Object> sanitizedDetails = sanitizeDetails(details);

        User actor = null;
        if (actorUserId != null) {
            actor = new User(actorUserId);
        }

        AuditLog auditLog = new AuditLog(
                actor,
                null,
                actionCode,
                objectType,
                objectId,
                outcome != null ? outcome : AuditLog.Outcome.SUCCESS,
                sanitizedDetails
        );

        AuditLog saved = auditLogRepository.save(auditLog);
        log.info("[AUDIT] Action: {} | Outcome: {}", actionCode, auditLog.getOutcome());

        return safeResponse(saved);
    }

    @Override
    @Transactional
    public AuditLogResponse recordAuditLog(CreateAuditLogRequest request) {
        return recordAuditLog(
                request.getActorUserId(),
                request.getActorEmail(),
                request.getActionCode(),
                request.getObjectType(),
                request.getObjectId(),
                request.getOutcome(),
                request.getDetails()
        );
    }

    @Override
    @Transactional(readOnly = true)
    public Page<AuditLogResponse> getAllAuditLogs(Pageable pageable) {
        return auditLogRepository.findAllByOrderByCreatedAtDesc(pageable)
                .map(this::safeResponse);
    }

    @Override
    @Transactional(readOnly = true)
    public Page<AuditLogResponse> getAuditLogsByAction(String actionCode, Pageable pageable) {
        return auditLogRepository.findByActionCodeOrderByCreatedAtDesc(actionCode, pageable)
                .map(this::safeResponse);
    }

    @Override
    @Transactional(readOnly = true)
    public Page<AuditLogResponse> getAuditLogsByUser(Long userId, Pageable pageable) {
        return auditLogRepository.findByActorIdOrderByCreatedAtDesc(userId, pageable)
                .map(this::safeResponse);
    }

    /**
     * Khử trùng dữ liệu chi tiết nhằm chống rò rỉ dữ liệu nhạy cảm (NFR08 & OWASP Top 10)
     */
    private Map<String, Object> sanitizeDetails(Map<String, Object> rawDetails) {
        if (rawDetails == null || rawDetails.isEmpty()) {
            return Collections.emptyMap();
        }
        // Positive allowlist: nested maps, arbitrary text and old health/secret payloads
        // are never persisted or exposed through the legacy read projection.
        Map<String, Object> cleanMap = new HashMap<>();
        Object requestId = rawDetails.get("requestId");
        if (requestId instanceof String text) {
            try {
                UUID id = UUID.fromString(text);
                if (id.version() == 4 && id.toString().equals(text)) cleanMap.put("requestId", text);
            } catch (IllegalArgumentException invalid) { /* Omit untrusted metadata. */ }
        }
        Object outcome = rawDetails.get("outcomeKind");
        if (outcome instanceof String text && Set.of("SUCCESS", "DENIED", "FAILED").contains(text))
            cleanMap.put("outcomeKind", text);
        if ("SELF_SERVICE".equals(rawDetails.get("purpose"))) cleanMap.put("purpose", "SELF_SERVICE");
        if ("UTC".equals(rawDetails.get("clockBasis"))) cleanMap.put("clockBasis", "UTC");
        return cleanMap;
    }

    private AuditLogResponse safeResponse(AuditLog entity) {
        AuditLogResponse response = AuditLogResponse.fromEntity(entity);
        response.setActorEmail(null);
        response.setActionCode(entity.getActionCode() != null
                && entity.getActionCode().matches("[A-Z][A-Z0-9_]{0,79}") ? entity.getActionCode() : "LEGACY_EVENT");
        response.setObjectType(entity.getObjectType() != null
                && entity.getObjectType().matches("[A-Za-z][A-Za-z0-9_]{0,79}") ? entity.getObjectType() : null);
        response.setDetails(sanitizeDetails(entity.getDetailsJson()));
        return response;
    }
}
