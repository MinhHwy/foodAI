package com.foodai.backend.admin;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import com.foodai.backend.auth.CurrentUser;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.ObjectMapper;

class AdminMutationTest {
    static final String VERSION="a".repeat(64),ETAG='"'+VERSION+'"';
    static final CurrentUser ACTOR=new CurrentUser(7L,"test@example.invalid","Synthetic","ADMIN",0);
    static Map<String,Object> user(String role,String status){return Map.of("id",7,"email","test@example.invalid","role",role,"status",status,"version",VERSION);}
    static class Fixture {
        final List<String>writes=new ArrayList<>(),queries=new ArrayList<>();
        final AtomicReference<List<Map<String,Object>>> admins=new AtomicReference<>(List.of(Map.of("id",7L),Map.of("id",8L)));
        final AtomicReference<List<Map<String,Object>>> receipts=new AtomicReference<>(List.of());
        final JdbcTemplate jdbc=mock(JdbcTemplate.class,call->{
            String method=call.getMethod().getName();
            if(method.equals("queryForObject"))return 3;
            if(method.equals("queryForList")){
                String sql=call.getArgument(0);queries.add(sql);
                if(sql.contains("role='ADMIN'"))return admins.get();
                if(sql.contains("FROM admin_request_receipts"))return receipts.get();
                if(sql.contains("WHERE id=? FOR UPDATE"))return List.of(Map.of("id",7L));
                return List.of();
            }
            if(method.equals("update")){writes.add(call.getArgument(0));return 1;}
            return org.mockito.Answers.RETURNS_DEFAULTS.answer(call);
        });
        final AdminReadService reads=spy(new AdminReadService(jdbc,new ObjectMapper(),"+00:00"));
        final AdminAuditService audit=mock(AdminAuditService.class);
        final AdminMutationService service=new AdminMutationService(jdbc,reads,audit);
        Fixture(){doReturn(user("ADMIN","ACTIVE"),user("USER","ACTIVE")).when(reads).detail(AdminResourcePolicy.Resource.users,7L);}
    }
    @Test void authorizedDemotionIsAuditedAndReceiptCompleted(){
        var f=new Fixture();var body=f.reads.mapper.readTree("{\"role\":\"USER\"}");
        var result=f.service.patch(ACTOR,AdminResourcePolicy.Resource.users,7,body,UUID.randomUUID().toString(),ETAG);
        assertEquals(200,result.status());assertEquals("USER",result.data().get("role"));
        assertTrue(f.writes.stream().anyMatch(sql->sql.startsWith("UPDATE users")));
        assertTrue(f.writes.stream().anyMatch(sql->sql.contains("status='COMPLETED'")));
        verify(f.audit).success(ACTOR,"ADMIN_USERS_UPDATE","users",7L);
    }
    @Test void lastActiveAdminCannotBeDemotedOrSuspended(){
        for(String json:List.of("{\"role\":\"USER\"}","{\"status\":\"SUSPENDED\"}")){
            var f=new Fixture();f.admins.set(List.of(Map.of("id",7L)));
            var error=assertThrows(AdminFailure.class,()->f.service.patch(ACTOR,AdminResourcePolicy.Resource.users,7,f.reads.mapper.readTree(json),UUID.randomUUID().toString(),ETAG));
            assertEquals("ADMIN_SAFETY_CONFLICT",error.code());assertFalse(f.writes.stream().anyMatch(sql->sql.startsWith("UPDATE users")));
        }
    }
    @Test void actorMustStillBeActiveAdminBeforeReceiptReplay(){
        var f=new Fixture();f.admins.set(List.of());
        assertEquals(403,assertThrows(AdminFailure.class,()->f.service.patch(ACTOR,AdminResourcePolicy.Resource.users,7,
                f.reads.mapper.readTree("{\"status\":\"SUSPENDED\"}"),UUID.randomUUID().toString(),ETAG)).status());
        assertFalse(f.queries.stream().anyMatch(sql->sql.contains("FROM admin_request_receipts")));verify(f.audit).denied(ACTOR);
    }
    @Test void sameReceiptReplaysWithoutSecondMutationAndConflictingBodyDoesNot(){
        var f=new Fixture();var body=f.reads.mapper.readTree("{\"role\":\"USER\"}");
        String hash=f.reads.hash(Map.of("body",f.reads.mapper.convertValue(body,Map.class),"ifMatch",ETAG));
        var receipt=Map.<String,Object>of("id",1L,"payload_hash",hash,"status","COMPLETED","http_status",200,
                "payload",f.reads.mapper.writeValueAsString(user("USER","ACTIVE")),"expires_at",AdminMutationService.utc(Instant.now().plusSeconds(1000)));
        f.receipts.set(List.of(receipt));String key=UUID.randomUUID().toString();
        assertEquals("USER",f.service.patch(ACTOR,AdminResourcePolicy.Resource.users,7,body,key,ETAG).data().get("role"));assertTrue(f.writes.isEmpty());
        assertEquals("IDEMPOTENCY_CONFLICT",assertThrows(AdminFailure.class,()->f.service.patch(ACTOR,AdminResourcePolicy.Resource.users,7,
                f.reads.mapper.readTree("{\"status\":\"SUSPENDED\"}"),key,ETAG)).code());
    }
    @Test void staleEtagAndAuditFailureDoNotCompleteSuccessfulReceipt(){
        var f=new Fixture();var body=f.reads.mapper.readTree("{\"role\":\"USER\"}");
        assertEquals("VERSION_CONFLICT",assertThrows(AdminFailure.class,()->f.service.patch(ACTOR,AdminResourcePolicy.Resource.users,7,
                body,UUID.randomUUID().toString(),'"'+"b".repeat(64)+'"')).code());
        assertFalse(f.writes.stream().anyMatch(sql->sql.startsWith("UPDATE users")));
        var second=new Fixture();doThrow(new AdminFailure(503,"AUDIT_UNAVAILABLE")).when(second.audit).success(any(),any(),any(),any());
        assertEquals(503,assertThrows(AdminFailure.class,()->second.service.patch(ACTOR,AdminResourcePolicy.Resource.users,7,
                body,UUID.randomUUID().toString(),ETAG)).status());
        assertFalse(second.writes.stream().anyMatch(sql->sql.contains("status='COMPLETED'")));
    }
    @Test void invalidFieldsKeysAndPreconditionsRejectedBeforePersistence(){
        var f=new Fixture();
        assertThrows(AdminFailure.class,()->f.service.patch(ACTOR,AdminResourcePolicy.Resource.users,7,
                f.reads.mapper.readTree("{\"passwordHash\":\"TEST_ONLY\"}"),UUID.randomUUID().toString(),ETAG));
        assertThrows(AdminFailure.class,()->f.service.patch(ACTOR,AdminResourcePolicy.Resource.users,7,
                f.reads.mapper.readTree("{\"role\":\"USER\"}"),"not-a-key",ETAG));
        assertEquals("PRECONDITION_REQUIRED",assertThrows(AdminFailure.class,()->f.service.patch(ACTOR,AdminResourcePolicy.Resource.users,7,
                f.reads.mapper.readTree("{\"role\":\"USER\"}"),UUID.randomUUID().toString(),null)).code());
        assertTrue(f.writes.isEmpty());
    }
    @Test void mutationsEnforceReadCommittedIsolationSoPostLockEtagReadsSeeCommittedUpdates() throws Exception {
        for(var m:List.of(
                AdminMutationService.class.getMethod("patch",CurrentUser.class,AdminResourcePolicy.Resource.class,long.class,tools.jackson.databind.JsonNode.class,String.class,String.class),
                AdminMutationService.class.getMethod("create",CurrentUser.class,AdminResourcePolicy.Resource.class,tools.jackson.databind.JsonNode.class,String.class),
                AdminMutationService.class.getMethod("delete",CurrentUser.class,AdminResourcePolicy.Resource.class,long.class,String.class,String.class))){
            var tx=m.getAnnotation(org.springframework.transaction.annotation.Transactional.class);
            assertNotNull(tx);
            assertEquals(org.springframework.transaction.annotation.Isolation.READ_COMMITTED,tx.isolation());
        }
        var detailTx=AdminReadService.class.getMethod("detail",AdminResourcePolicy.Resource.class,long.class)
                .getAnnotation(org.springframework.transaction.annotation.Transactional.class);
        assertNotNull(detailTx);
        assertEquals(org.springframework.transaction.annotation.Isolation.DEFAULT,detailTx.isolation());
    }
}
