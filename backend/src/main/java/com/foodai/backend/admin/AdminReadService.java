package com.foodai.backend.admin;

import static com.foodai.backend.admin.AdminResourcePolicy.Resource;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

/** Parameterized read projections over seven fixed resources; never returns an entity or raw audit details. */
@Service
public class AdminReadService {
    public record Page(List<Map<String,Object>>items,int page,int size,long totalElements,long totalPages) {
        public Page { items=List.copyOf(items); }
    }
    final JdbcTemplate jdbc;
    final ObjectMapper mapper;
    final String operationalOffset;
    public AdminReadService(JdbcTemplate jdbc,ObjectMapper mapper,@Value("${foodai.admin.operational-source-offset:}")String offset) {
        this.jdbc=jdbc;this.mapper=mapper;this.operationalOffset=offset;
    }
    @Transactional(readOnly=true,isolation=org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
    public Page list(Resource resource,Map<String,String[]>parameters) {
        AdminResourcePolicy.query(resource,parameters);
        int page=integer(parameters,"page",0,0,Integer.MAX_VALUE),size=integer(parameters,"size",20,1,100);
        var args=new ArrayList<Object>();String where=where(resource,parameters,args);
        Long total=jdbc.queryForObject("SELECT COUNT(*) FROM "+resource.table()+" t WHERE "+where,Long.class,args.toArray());
        if(total==null||total<0)throw new AdminFailure(503,"ADMIN_DATA_UNAVAILABLE");
        args.add(size);args.add((long)page*size);
        String order=resource==Resource.audit_logs?"t.created_at DESC,t.id DESC":"t.id ASC";
        var rows=jdbc.queryForList(select(resource)+" FROM "+resource.table()+" t WHERE "+where+" ORDER BY "+order+" LIMIT ? OFFSET ?",args.toArray());
        var result=rows.stream().map(row->project(resource,row)).toList();
        return new Page(result,page,size,total,total/size+(total%size==0?0:1));
    }
    @Transactional(readOnly=true,isolation=org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
    public Map<String,Object> detail(Resource resource,long id) {
        if(id<=0)throw new AdminFailure(400,"INVALID_ADMIN_REQUEST");
        var rows=jdbc.queryForList(select(resource)+" FROM "+resource.table()+" t WHERE t.id=?",id);
        if(rows.isEmpty())throw new AdminFailure(404,"RESOURCE_NOT_FOUND");
        if(rows.size()!=1)throw new AdminFailure(503,"ADMIN_DATA_UNAVAILABLE");
        return project(resource,rows.getFirst());
    }
    static String select(Resource resource) {
        String columns=switch(resource){
            case foods->"t.name_vi AS nameVi,t.name_en AS nameEn,t.region_vi AS regionVi,t.nutrition_status AS nutritionStatus,"+
                    "t.calories_per_100g_kcal AS caloriesKcal,t.protein_per_100g_g AS proteinG,t.carbs_per_100g_g AS carbsG,t.fat_per_100g_g AS fatG";
            case recipes->"t.recipe_key AS `key`,t.title,t.food_id AS foodId,t.yield_servings AS servings,t.status";
            case ingredients->"t.ingredient_key AS `key`,t.name_vi AS name,t.food_state AS state";
            case nutrition->"t.ingredient_id AS ingredientId,t.basis_grams AS basisGrams,t.kcal AS caloriesKcal,t.protein_g AS proteinG,t.carbs_g AS carbsG,t.fat_g AS fatG,"+nutritionStatus()+" AS status";
            case prices->"t.ingredient_id AS ingredientId,t.region_code AS region,t.basis_quantity AS basisQuantity,t.unit_code AS unit,t.currency_code AS currency,"+
                    "t.amount AS lower,t.amount_upper AS upper,CAST(t.observed_at AS CHAR) AS observedAt,CAST(t.valid_until AS CHAR) AS expiresAt";
            case users->"t.email,t.role,t.account_status AS status,CAST(t.created_at AS CHAR) AS createdAt";
            case audit_logs->"t.actor_user_id AS actorId,t.action_code AS action,t.object_type AS resourceType,t.object_id AS resourceId,"+
                    "CASE WHEN t.outcome='SUCCESS' THEN 'SUCCESS' WHEN JSON_UNQUOTE(JSON_EXTRACT(t.details_json,'$.outcomeKind'))='DENIED' THEN 'DENIED' ELSE 'FAILED' END AS outcome,"+
                    "CAST(t.created_at AS CHAR) AS createdAt,JSON_UNQUOTE(JSON_EXTRACT(t.details_json,'$.requestId')) AS requestId,"+
                    "JSON_UNQUOTE(JSON_EXTRACT(t.details_json,'$.clockBasis')) AS internalClockBasis";
        };
        if(resource!=Resource.foods&&resource!=Resource.users&&resource!=Resource.audit_logs)
            columns+=",t.source_name AS internalSourceName,t.source_record_id AS internalSourceRecordId,t.source_url AS internalSourceUrl,t.permission_verified AS internalPermission";
        return "SELECT t.id,"+columns;
    }
    private static String nutritionStatus(){return "CASE WHEN t.kcal IS NOT NULL AND t.protein_g IS NOT NULL AND t.carbs_g IS NOT NULL AND t.fat_g IS NOT NULL THEN 'AVAILABLE' ELSE 'PENDING' END";}
    private String where(Resource resource,Map<String,String[]>parameters,List<Object>args) {
        StringBuilder where=new StringBuilder("1=1");String q=text(parameters,"q",100),status=text(parameters,"status",32);
        if(q!=null&&!q.isBlank()){
            String column=switch(resource){case foods->"t.name_vi";case recipes->"t.title";case ingredients->"t.name_vi";
                case users->"t.email";case audit_logs->"t.action_code";default->"CONCAT(t.source_name,' ',t.source_record_id)";};
            where.append(" AND ").append(column).append(" LIKE ? ESCAPE '='");args.add("%"+q.replace("=","==").replace("%","=%").replace("_","=_")+"%");
        }
        if(status!=null){
            Set<String>allowed=switch(resource){case foods,nutrition->Set.of("PENDING","AVAILABLE");case recipes->Set.of("DRAFT","PUBLISHED");case ingredients->Set.of("RAW","COOKED","UNKNOWN");
                case users->Set.of("ACTIVE","SUSPENDED","DELETED");case audit_logs->Set.of("SUCCESS","DENIED","FAILED");case prices->Set.of("PENDING","APPROVED","REJECTED");};
            if(!allowed.contains(status))throw new AdminFailure(400,"INVALID_ADMIN_REQUEST");
            if(resource==Resource.prices){
                where.append(" AND COALESCE((SELECT JSON_UNQUOTE(JSON_EXTRACT(m.metadata_json,'$.approvalStatus')) FROM admin_catalog_metadata m WHERE m.resource_type='prices' AND m.resource_id=t.id),'PENDING')=?");
            } else if(resource==Resource.audit_logs){where.append(" AND (CASE WHEN t.outcome='SUCCESS' THEN 'SUCCESS' WHEN JSON_UNQUOTE(JSON_EXTRACT(t.details_json,'$.outcomeKind'))='DENIED' THEN 'DENIED' ELSE 'FAILED' END)=?");}
            else where.append(" AND ").append(switch(resource){case foods->"t.nutrition_status";case users->"t.account_status";case ingredients->"t.food_state";case nutrition->"("+nutritionStatus()+")";default->"t.status";}).append("=?");
            args.add(status);
        }
        if(parameters.containsKey("ingredientId")){
            long id=positive(parameters.get("ingredientId")[0]);
            if(resource==Resource.recipes)where.append(" AND EXISTS(SELECT 1 FROM recipe_ingredients ri WHERE ri.recipe_id=t.id AND ri.ingredient_id=?)");
            else where.append(" AND t.ingredient_id=?");args.add(id);
        }
        if(parameters.containsKey("recipeId")){where.append(" AND EXISTS(SELECT 1 FROM recipe_ingredients ri WHERE ri.ingredient_id=t.id AND ri.recipe_id=?)");args.add(positive(parameters.get("recipeId")[0]));}
        String region=text(parameters,"region",100);if(region!=null){where.append(" AND t.region_code=?");args.add(region);}
        for(String bound:List.of("from","to"))if(parameters.containsKey(bound)){
            var date=utcInput(parameters.get(bound)[0]);
            // Existing audit rows have mixed history; a verified source offset is mandatory.
            ZoneOffset offset=sourceOffset();
            String op=bound.equals("from")?">= ?":"<= ?";
            var fmt=java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS");
            String opBound=date.toInstant().atOffset(offset).toLocalDateTime().format(fmt);
            if(resource==Resource.audit_logs){
                String utcBound=date.toInstant().atOffset(ZoneOffset.UTC).toLocalDateTime().format(fmt);
                where.append(" AND ((JSON_UNQUOTE(JSON_EXTRACT(t.details_json,'$.clockBasis'))='UTC' AND t.created_at").append(op)
                     .append(") OR (COALESCE(JSON_UNQUOTE(JSON_EXTRACT(t.details_json,'$.clockBasis')),'')<>'UTC' AND t.created_at").append(op).append("))");
                args.add(utcBound);
                args.add(opBound);
            } else {
                where.append(" AND t.created_at").append(op);
                args.add(opBound);
            }
        }
        if(parameters.containsKey("from")&&parameters.containsKey("to")&&utcInput(parameters.get("from")[0]).isAfter(utcInput(parameters.get("to")[0])))throw new AdminFailure(400,"INVALID_ADMIN_REQUEST");
        return where.toString();
    }
    private Map<String,Object> project(Resource resource,Map<String,Object>row) {
        Map<String,Object> output=new LinkedHashMap<>(row);
        long id=((Number)row.get("id")).longValue();
        if(resource==Resource.users||resource==Resource.audit_logs){
            Object value=output.get("createdAt");
            if(value==null)throw new AdminFailure(503,"ADMIN_DATA_UNAVAILABLE");
            ZoneOffset offset="UTC".equals(output.remove("internalClockBasis"))?ZoneOffset.UTC:sourceOffset();
            output.put("createdAt",LocalDateTime.parse(value.toString().replace(' ','T')).atOffset(offset).toInstant().toString());
        }
        if(resource==Resource.audit_logs){
            output.keySet().retainAll(Set.of("id","actorId","action","resourceType","resourceId","outcome","createdAt","requestId"));
            Object action=output.get("action"),type=output.get("resourceType"),requestId=output.get("requestId");
            if(!(action instanceof String text)||!text.matches("[A-Z][A-Z0-9_]{0,79}"))output.put("action","LEGACY_EVENT");
            if(!(type instanceof String text)||!text.matches("[A-Za-z][A-Za-z0-9_]{0,79}"))output.put("resourceType",null);
            boolean validRequestId=false;
            if(requestId instanceof String text){
                try {var uuid=java.util.UUID.fromString(text);validRequestId=uuid.version()==4&&uuid.toString().equals(text);}
                catch(IllegalArgumentException invalid){ /* Historical arbitrary payloads are not request IDs. */ }
            }
            if(!validRequestId)output.put("requestId",null);
        }
        if(resource!=Resource.users&&resource!=Resource.audit_logs){
            var metadata=metadata(resource,id);
            List<Map<String,Object>>sources=List.of();
            if(output.containsKey("internalSourceName")){
                var source=new LinkedHashMap<String,Object>();source.put("sourceId",output.remove("internalSourceName"));source.put("recordId",output.remove("internalSourceRecordId"));
                Object url=output.remove("internalSourceUrl"),permission=output.remove("internalPermission");
                source.put("url",url!=null&&url.toString().startsWith("https://")?url:null);source.put("title",source.get("sourceId"));
                source.put("permissionStatus",Boolean.TRUE.equals(permission)||permission instanceof Number n&&n.intValue()==1?"CLEARED":"PENDING");
                source.put("retrievedAt",null);source.put("updatedAt",null);source.put("verificationStatus","ESTIMATED");sources=List.of(source);
            }
            output.put("sourceMetadata",metadata.getOrDefault("sourceMetadata",sources));
            if(resource==Resource.recipes){
                output.put("preparationMinutes",metadata.get("preparationMinutes"));
                output.put("ingredients",jdbc.queryForList("SELECT ingredient_id AS ingredientId,quantity,unit_code AS unit FROM recipe_ingredients WHERE recipe_id=? ORDER BY id",id));
                output.put("steps",jdbc.queryForList("SELECT step_number AS stepNumber,instruction FROM recipe_steps WHERE recipe_id=? ORDER BY step_number",id));
            }
            if(resource==Resource.prices){
                output.put("approvalStatus",metadata.getOrDefault("approvalStatus","PENDING"));
                output.put("verificationStatus",metadata.getOrDefault("verificationStatus","UNKNOWN"));
                output.put("packSize",metadata.get("packSize"));
                for(String field:List.of("observedAt","expiresAt")){var value=output.get(field);if(value!=null)output.put(field,LocalDateTime.parse(value.toString().replace(' ','T')).atOffset(ZoneOffset.UTC).toInstant().toString());}
            }
        }
        if(resource!=Resource.audit_logs)output.put("version",hash(output));
        return output;
    }
    Map<String,Object> metadata(Resource resource,long id){
        Integer present=jdbc.queryForObject("SELECT COUNT(*) FROM information_schema.tables WHERE table_schema=DATABASE() AND table_name='admin_catalog_metadata'",Integer.class);
        if(present==null)throw new AdminFailure(503,"ADMIN_DATA_UNAVAILABLE");
        if(present==0)return Map.of();
        var rows=jdbc.queryForList("SELECT CAST(metadata_json AS CHAR) AS payload FROM admin_catalog_metadata WHERE resource_type=? AND resource_id=?",resource.path(),id);
        if(rows.isEmpty())return Map.of();
        @SuppressWarnings("unchecked") Map<String,Object>value=mapper.readValue(rows.getFirst().get("payload").toString(),Map.class);
        return value;
    }
    tools.jackson.databind.node.ObjectNode createObjectNode(){return mapper.createObjectNode();}
    @SuppressWarnings("unchecked") Map<String,Object> toMap(tools.jackson.databind.JsonNode node){return mapper.convertValue(node,Map.class);}
    @SuppressWarnings("unchecked") Map<String,Object> readMap(String json){return mapper.readValue(json,Map.class);}
    String writeJson(Object value){return mapper.writeValueAsString(value);}
    String hash(Object value){
        try{return java.util.HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(mapper.writeValueAsBytes(canonical(value))));}
        catch(java.security.NoSuchAlgorithmException unavailable){throw new IllegalStateException("SHA-256 unavailable",unavailable);}
    }
    private static Object canonical(Object value){
        if(value instanceof Map<?,?>map){var sorted=new java.util.TreeMap<String,Object>();map.forEach((k,v)->sorted.put(k.toString(),canonical(v)));return sorted;}
        if(value instanceof List<?>list)return list.stream().map(AdminReadService::canonical).toList();return value;
    }
    ZoneOffset sourceOffset(){try{if(operationalOffset==null||operationalOffset.isBlank())throw new java.time.DateTimeException("Unverified timestamp offset");return ZoneOffset.of(operationalOffset);}catch(java.time.DateTimeException invalid){throw new AdminFailure(503,"ADMIN_DATA_UNAVAILABLE");}}
    static OffsetDateTime utcInput(String value){try{var time=OffsetDateTime.parse(value);if(time.getOffset().getTotalSeconds()!=0)throw new IllegalArgumentException();return time;}catch(RuntimeException invalid){throw new AdminFailure(400,"INVALID_ADMIN_REQUEST");}}
    static int integer(Map<String,String[]>parameters,String key,int fallback,int min,int max){try{String value=parameters.containsKey(key)?parameters.get(key)[0]:null;int result=value==null?fallback:Integer.parseInt(value);if(result<min||result>max)throw new IllegalArgumentException();return result;}catch(RuntimeException invalid){throw new AdminFailure(400,"INVALID_ADMIN_REQUEST");}}
    static long positive(String value){try{long id=Long.parseLong(value);if(id<=0)throw new IllegalArgumentException();return id;}catch(RuntimeException invalid){throw new AdminFailure(400,"INVALID_ADMIN_REQUEST");}}
    private static String text(Map<String,String[]>parameters,String key,int max){if(!parameters.containsKey(key))return null;String value=parameters.get(key)[0].strip();if(value.length()>max||value.isBlank())throw new AdminFailure(400,"INVALID_ADMIN_REQUEST");return value;}
}
