package com.foodai.backend.admin;

import com.foodai.backend.auth.CurrentUser;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

@Service
public class AdminAuditService {
    private final JdbcTemplate jdbc;private final ObjectMapper mapper;
    public AdminAuditService(JdbcTemplate jdbc,ObjectMapper mapper){this.jdbc=jdbc;this.mapper=mapper;}
    @Transactional(propagation=Propagation.MANDATORY)
    public void success(CurrentUser actor,String action,String resource,Long id){write(actor,action,resource,id,"SUCCESS");}
    @Transactional(propagation=Propagation.REQUIRES_NEW)
    public void denied(CurrentUser actor){write(actor,"ADMIN_ACCESS_DENIED","ADMIN",null,"DENIED");}
    private void write(CurrentUser actor,String action,String resource,Long id,String outcome){
        String details=mapper.writeValueAsString(Map.of("requestId",UUID.randomUUID().toString(),"outcomeKind",outcome,"clockBasis","UTC"));
        try{jdbc.update("INSERT INTO audit_logs(actor_user_id,actor_email,action_code,object_type,object_id,outcome,details_json,created_at) VALUES(?,NULL,?,?,?,?,?,?)",
                actor==null?null:actor.userId(),action,resource,id,outcome.equals("SUCCESS")?"SUCCESS":"FAILURE",details,
                Instant.now().atOffset(ZoneOffset.UTC).toLocalDateTime().toString().replace('T',' '));}
        catch(org.springframework.dao.DataAccessException unavailable){throw new AdminFailure(503,"AUDIT_UNAVAILABLE");}
    }
}
