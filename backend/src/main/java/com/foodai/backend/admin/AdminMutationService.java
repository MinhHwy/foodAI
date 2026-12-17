package com.foodai.backend.admin;

import com.foodai.backend.auth.CurrentUser;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;

/** Durable mutation admission and explicit user/price policies; no mass assignment. */
@Service
public class AdminMutationService {
    public record Result(int status,Map<String,Object>data){}
    private static final java.util.Set<String> PROTECTED_DATABASES = java.util.Set.of("foodai", "foodai_staging");
    private final JdbcTemplate jdbc;private final AdminReadService reads;private final AdminAuditService audit;private final AdminCatalogService catalog;
    private final List<String> allowedDatabases;
    public AdminMutationService(JdbcTemplate jdbc,AdminReadService reads,AdminAuditService audit){this(jdbc,reads,audit,null,"foodai_dev_20261215_123848");}
    public AdminMutationService(JdbcTemplate jdbc,AdminReadService reads,AdminAuditService audit,AdminCatalogService catalog){this(jdbc,reads,audit,catalog,"foodai_dev_20261215_123848");}
    @org.springframework.beans.factory.annotation.Autowired
    public AdminMutationService(JdbcTemplate jdbc,AdminReadService reads,AdminAuditService audit,AdminCatalogService catalog,
            @org.springframework.beans.factory.annotation.Value("${foodai.admin.allowed-databases:foodai_dev_20261215_123848}") String allowedDatabases){
        this.jdbc=jdbc;this.reads=reads;this.audit=audit;this.catalog=catalog;
        this.allowedDatabases=parseAllowedDatabases(allowedDatabases);
    }

    static List<String> parseAllowedDatabases(String raw){
        if(raw==null||raw.isBlank())return List.of();
        return java.util.Arrays.stream(raw.split(","))
                .map(String::strip)
                .filter(s->!s.isBlank() && s.matches("[A-Za-z0-9_]+") && !PROTECTED_DATABASES.contains(s.toLowerCase(java.util.Locale.ROOT)))
                .distinct()
                .toList();
    }

    @Transactional(isolation = org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
    public Result patch(CurrentUser actor,AdminResourcePolicy.Resource resource,long id,JsonNode body,String key,String ifMatch){
        return mutate(actor,resource,id,body,key,ifMatch,"PATCH");
    }
    @Transactional(isolation = org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
    public Result create(CurrentUser actor,AdminResourcePolicy.Resource resource,JsonNode body,String key){return mutate(actor,resource,null,body,key,null,"POST");}
    @Transactional(isolation = org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
    public Result delete(CurrentUser actor,AdminResourcePolicy.Resource resource,long id,String key,String ifMatch){
        AdminAuthorization.require(actor);AdminResourcePolicy.method(resource,"DELETE");
        return mutate(actor,resource,id,reads.createObjectNode(),key,ifMatch,"DELETE");
    }

    private Result mutate(CurrentUser actor,AdminResourcePolicy.Resource resource,Long id,JsonNode body,String key,String ifMatch,String method){
        AdminAuthorization.require(actor);AdminResourcePolicy.method(resource,method);
        if(method.equals("PATCH"))AdminResourcePolicy.patch(resource,body);
        if(method.equals("POST")){if(catalog==null)throw new AdminFailure(503,"ADMIN_DATA_UNAVAILABLE");catalog.validateCreate(resource,body);}
        if(id!=null&&id<=0)throw new AdminFailure(400,"INVALID_ADMIN_REQUEST");
        String normalizedKey=idempotencyKey(key);
        if(ifMatch != null){
            ifMatch = ifMatch.trim();
            if(ifMatch.startsWith("W/")) ifMatch = ifMatch.substring(2);
        }
        if(!method.equals("POST")){
            if(ifMatch==null||ifMatch.isBlank())throw new AdminFailure(400,"PRECONDITION_REQUIRED");
            if(!ifMatch.matches("\"[a-f0-9]{64}\""))throw new AdminFailure(400,"INVALID_ADMIN_REQUEST");
        }
        requireSchema();
        // Lock all active admins in stable order, then verify the actor from current DB state.
        // This serializes concurrent demotions and prevents a count-then-update race.
        var admins=jdbc.queryForList("SELECT id FROM users WHERE role='ADMIN' AND account_status='ACTIVE' ORDER BY id FOR UPDATE");
        if(admins.stream().noneMatch(row->((Number)row.get("id")).longValue()==actor.userId())){
            audit.denied(actor);throw new AdminFailure(403,"ADMIN_REQUIRED");
        }
        String path="/api/v1/admin/"+resource.path()+(id==null?"":"/"+id);
        String pathHash=reads.hash(path),payloadHash=reads.hash(Map.of("body",reads.toMap(body),"ifMatch",ifMatch==null?"":ifMatch));
        Instant now=Instant.now().truncatedTo(ChronoUnit.MILLIS);
        var previous=jdbc.queryForList("SELECT id,payload_hash,status,http_status,CAST(response_json AS CHAR) AS payload,CAST(expires_at AS CHAR) AS expires_at FROM admin_request_receipts WHERE actor_id=? AND method=? AND canonical_path_hash=? AND idempotency_key=? FOR UPDATE",
                actor.userId(),method,pathHash,normalizedKey);
        if(!previous.isEmpty()){
            var receipt=previous.getFirst();Instant expiry=LocalDateTime.parse(receipt.get("expires_at").toString().replace(' ','T')).toInstant(ZoneOffset.UTC);
            if(expiry.isAfter(now)){
                if(!payloadHash.equals(receipt.get("payload_hash")))throw new AdminFailure(409,"IDEMPOTENCY_CONFLICT");
                if(!"COMPLETED".equals(receipt.get("status")))throw new AdminFailure(409,"REQUEST_IN_PROGRESS");
                Map<String,Object>cached=reads.readMap(receipt.get("payload").toString());
                return new Result(((Number)receipt.get("http_status")).intValue(),cached);
            }
            jdbc.update("DELETE FROM admin_request_receipts WHERE id=?",receipt.get("id"));
        }
        // Nothing from an unauthorized or conflicting replay is returned before authorization.
        try{jdbc.update("INSERT INTO admin_request_receipts(actor_id,method,canonical_path_hash,idempotency_key,payload_hash,status,created_at,expires_at) VALUES(?,?,?,?,?,'PENDING',?,?)",
                actor.userId(),method,pathHash,normalizedKey,payloadHash,utc(now),utc(now.plusSeconds(86400)));}
        catch(org.springframework.dao.DuplicateKeyException concurrent){throw new AdminFailure(409,"REQUEST_IN_PROGRESS");}
        Map<String,Object>before=Map.of();
        if(id!=null){
            var target=jdbc.queryForList("SELECT id FROM "+resource.table()+" WHERE id=? FOR UPDATE",id);
            if(target.isEmpty())throw new AdminFailure(404,"RESOURCE_NOT_FOUND");
            jdbc.queryForList("SELECT resource_id FROM admin_catalog_metadata WHERE resource_type=? AND resource_id=? FOR UPDATE",resource.path(),id);
            before=reads.detail(resource,id);
            if(!ifMatch.equals('"'+before.get("version").toString()+'"'))throw new AdminFailure(409,"VERSION_CONFLICT");
        }
        if(method.equals("POST"))id=catalog.create(resource,body,actor.userId(),now);
        else if(method.equals("DELETE")){if(catalog==null)throw new AdminFailure(503,"ADMIN_DATA_UNAVAILABLE");catalog.delete(resource,id);}
        else if(resource==AdminResourcePolicy.Resource.users){
            String role=field(body,"role",before.get("role").toString(),List.of("USER","ADMIN"));
            String status=field(body,"status",before.get("status").toString(),List.of("ACTIVE","SUSPENDED"));
            boolean removesAdmin="ADMIN".equals(before.get("role"))&&"ACTIVE".equals(before.get("status"))&&(!"ADMIN".equals(role)||!"ACTIVE".equals(status));
            if(removesAdmin&&admins.size()<=1)throw new AdminFailure(409,"ADMIN_SAFETY_CONFLICT");
            jdbc.update("UPDATE users SET role=?,account_status=?,token_version=token_version+1 WHERE id=?",role,status,id);
        }else if(resource==AdminResourcePolicy.Resource.prices){
            String approval=field(body,"approvalStatus",null,List.of("PENDING","APPROVED","REJECTED"));
            if(approval.equals("APPROVED")){
                Integer cleared=jdbc.queryForObject("SELECT COUNT(*) FROM ingredient_reference_prices WHERE id=? AND permission_verified=1 AND source_url LIKE 'https://%' AND license_code NOT IN ('UNKNOWN','UNVERIFIED') AND observed_at<=UTC_TIMESTAMP(3) AND (valid_until IS NULL OR valid_until>UTC_TIMESTAMP(3))",Integer.class,id);
                if(cleared==null||cleared!=1)throw new AdminFailure(400,"INVALID_ADMIN_REQUEST");
            }
            var metadata=new LinkedHashMap<>(reads.metadata(resource,id));metadata.put("approvalStatus",approval);
            // Admin approval alone never promotes a quote into a pinned runtime catalog.
            metadata.put("runtimePromoted",false);
            String json=reads.writeJson(metadata);
            jdbc.update("INSERT INTO admin_catalog_metadata(resource_type,resource_id,revision,metadata_json,updated_at) VALUES('prices',?,1,?,?) ON DUPLICATE KEY UPDATE revision=revision+1,metadata_json=VALUES(metadata_json),updated_at=VALUES(updated_at)",id,json,utc(now));
            jdbc.update("INSERT INTO admin_catalog_metadata_history(resource_type,resource_id,revision,metadata_json,actor_id,created_at) SELECT resource_type,resource_id,revision,metadata_json,?,? FROM admin_catalog_metadata WHERE resource_type='prices' AND resource_id=?",actor.userId(),utc(now),id);
        }else{if(catalog==null)throw new AdminFailure(503,"ADMIN_DATA_UNAVAILABLE");catalog.patch(resource,id,body,before,actor.userId(),now);}
        Map<String,Object>result=method.equals("DELETE")?Map.of("id",id,"deleted",true):reads.detail(resource,id);
        String operation=method.equals("POST")?"CREATE":method.equals("DELETE")?"DELETE":"UPDATE";
        audit.success(actor,"ADMIN_"+resource.name().toUpperCase(java.util.Locale.ROOT)+"_"+operation,resource.path(),id);
        int status=method.equals("POST")?201:200;
        jdbc.update("UPDATE admin_request_receipts SET status='COMPLETED',http_status=?,response_json=? WHERE actor_id=? AND method=? AND canonical_path_hash=? AND idempotency_key=?",
                status,reads.writeJson(result),actor.userId(),method,pathHash,normalizedKey);
        return new Result(status,result);
    }
    void requireSchema(){
        if(allowedDatabases.isEmpty())throw new AdminFailure(503,"ADMIN_DATA_UNAVAILABLE");
        String placeholders=String.join(",",java.util.Collections.nCopies(allowedDatabases.size(),"?"));
        String sql="SELECT COUNT(*) FROM information_schema.tables WHERE table_schema=DATABASE() AND DATABASE() IN ("+placeholders+") AND table_name IN ('admin_request_receipts','admin_catalog_metadata','admin_catalog_metadata_history')";
        Integer count=jdbc.queryForObject(sql,Integer.class,allowedDatabases.toArray());
        if(count==null||count!=3)throw new AdminFailure(503,"ADMIN_DATA_UNAVAILABLE");
    }
    static String idempotencyKey(String value){try{var id=UUID.fromString(value);if(id.version()!=4||!id.toString().equalsIgnoreCase(value))throw new IllegalArgumentException();return id.toString();}catch(RuntimeException invalid){throw new AdminFailure(400,"INVALID_ADMIN_REQUEST");}}
    static String field(JsonNode body,String key,String fallback,List<String>allowed){
        var node=body.get(key);String value=node==null?fallback:node.isString()?node.asString():null;
        if(value==null||!allowed.contains(value))throw new AdminFailure(400,"INVALID_ADMIN_REQUEST");return value;
    }
    static String utc(Instant instant){return instant.atOffset(ZoneOffset.UTC).format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS"));}
}
