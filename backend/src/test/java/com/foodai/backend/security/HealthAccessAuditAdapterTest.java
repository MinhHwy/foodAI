package com.foodai.backend.security;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import com.foodai.backend.entity.AuditLog;
import com.foodai.backend.repository.AuditLogRepository;
import com.foodai.backend.service.AuditLogService;
import com.foodai.backend.service.AuditLogService.HealthAction;
import com.foodai.backend.service.impl.AuditLogServiceImpl;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

class HealthAccessAuditAdapterTest {
    @Test void internalGenericWriterKeepsOperationalMetadataWithoutSecretsOrHealth() {
        var repo=mock(AuditLogRepository.class);
        when(repo.save(any(AuditLog.class))).thenAnswer(call->call.getArgument(0));
        String requestId=UUID.randomUUID().toString();
        var service=new AuditLogServiceImpl(repo);
        var response=service.recordAuditLog(7L,"private@example.invalid","PROFILE_UPDATE","USER",7L,
                AuditLog.Outcome.SUCCESS,java.util.Map.of("requestId",requestId,
                        "notes","TEST_HEALTH","password","TEST_SECRET","nested",java.util.Map.of("token","TEST_TOKEN")));
        var captured=ArgumentCaptor.forClass(AuditLog.class);verify(repo).save(captured.capture());
        assertEquals(java.util.Map.of("requestId",requestId),captured.getValue().getDetailsJson());
        assertNull(captured.getValue().getActorEmail());assertNull(response.getActorEmail());
        assertEquals(java.util.Map.of("requestId",requestId),response.getDetails());
    }

    @Test void legacyReadsSanitizeHistoricalRowsWithoutModifyingStoredHistory() {
        var repo=mock(AuditLogRepository.class);
        var raw=java.util.Map.<String,Object>of("notes","TEST_HEALTH","nested",java.util.Map.of("password","TEST_SECRET"),"requestId","TEST_TOKEN");
        var old=new AuditLog(null,"private@example.invalid","free text TEST_HEALTH","free text TEST_SECRET",null,AuditLog.Outcome.FAILURE,raw);
        var pageable=org.springframework.data.domain.PageRequest.of(0,20);
        var page=new org.springframework.data.domain.PageImpl<>(java.util.List.of(old));
        when(repo.findAllByOrderByCreatedAtDesc(pageable)).thenReturn(page);
        when(repo.findByActionCodeOrderByCreatedAtDesc("PROFILE_UPDATE",pageable)).thenReturn(page);
        when(repo.findByActorIdOrderByCreatedAtDesc(7L,pageable)).thenReturn(page);
        var service=new AuditLogServiceImpl(repo);
        for(var result:java.util.List.of(service.getAllAuditLogs(pageable),
                service.getAuditLogsByAction("PROFILE_UPDATE",pageable),service.getAuditLogsByUser(7L,pageable))){
            var output=result.getContent().getFirst();assertNull(output.getActorEmail());
            assertEquals("LEGACY_EVENT",output.getActionCode());assertNull(output.getObjectType());assertTrue(output.getDetails().isEmpty());
        }
        assertEquals(raw,old.getDetailsJson());assertEquals("private@example.invalid",old.getActorEmail());
        verify(repo,never()).save(any());verify(repo,never()).delete(any());
    }

    @Test void internalAuditMetadataIsAllowlistedAndFlushed() throws Exception {
        var repo = mock(AuditLogRepository.class);
        var service = new AuditLogServiceImpl(repo);
        service.recordHealthAccess(7L,HealthAction.PROFILE_READ,null,UUID.randomUUID().toString(),true);
        var captor = ArgumentCaptor.forClass(AuditLog.class);
        verify(repo).saveAndFlush(captor.capture()); verify(repo,never()).save(any());
        var access = captor.getValue();
        assertEquals(Set.of("requestId","purpose","outcomeKind","clockBasis"),access.getDetailsJson().keySet());
        assertNull(access.getActorEmail());
        assertEquals("HEALTH_ACCESS_ALLOWED",access.getActionCode());
        var method = AuditLogServiceImpl.class.getMethod("recordHealthAccess",Long.class,HealthAction.class,Long.class,String.class,boolean.class);
        assertEquals(Propagation.REQUIRES_NEW,method.getAnnotation(Transactional.class).propagation());
    }
    @Test void flushFailureIsNeverSwallowed() {
        var repo = mock(AuditLogRepository.class);
        doThrow(new IllegalStateException("TEST_ONLY")).when(repo).saveAndFlush(any());
        assertThrows(IllegalStateException.class, () -> new AuditLogServiceImpl(repo).recordHealthAccess(
                7L,HealthAction.PROFILE_READ,null,UUID.randomUUID().toString(),true));
    }
    @Test void requestBodyQueryAndSecretHeadersNeverReachAudit() {
        var service = mock(AuditLogService.class); var adapter = new HealthAccessAuditAdapter(service);
        var request = new MockHttpServletRequest("GET","/api/v1/me");
        request.addHeader("Authorization","Bearer TEST_ONLY"); request.addParameter("notes","TEST_HEALTH_VALUE");
        request.setContent("{\"password\":\"TEST_ONLY\"}".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        adapter.record(request,7L,HealthAction.PROFILE_READ,null,true);
        adapter.record(request,7L,HealthAction.PROFILE_READ,null,false);
        var ids = ArgumentCaptor.forClass(String.class);
        verify(service,times(2)).recordHealthAccess(eq(7L),eq(HealthAction.PROFILE_READ),isNull(),ids.capture(),anyBoolean());
        assertEquals(ids.getAllValues().get(0),ids.getAllValues().get(1));
        assertEquals(4,UUID.fromString(ids.getValue()).version());
    }
    @Test void invalidMetadataCannotCreateHealthAccessProof() {
        var repo = mock(AuditLogRepository.class); var service = new AuditLogServiceImpl(repo);
        assertThrows(IllegalArgumentException.class, () -> service.recordHealthAccess(null,HealthAction.PROFILE_READ,null,UUID.randomUUID().toString(),true));
        assertThrows(IllegalArgumentException.class, () -> service.recordHealthAccess(7L,HealthAction.PROFILE_READ,null,"arbitrary-user-text",true));
        verifyNoInteractions(repo);
    }
}
