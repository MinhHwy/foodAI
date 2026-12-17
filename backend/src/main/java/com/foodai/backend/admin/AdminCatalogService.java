package com.foodai.backend.admin;

import static com.foodai.backend.admin.AdminResourcePolicy.Resource;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Statement;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;

/** Explicit catalog adapters. All methods run inside AdminMutationService's transaction. */
@Service
public class AdminCatalogService {
    private final JdbcTemplate jdbc;private final AdminReadService reads;
    public AdminCatalogService(JdbcTemplate jdbc,AdminReadService reads){this.jdbc=jdbc;this.reads=reads;}
    private static Set<String> createFields(Resource resource){return switch(resource){
        case foods->Set.of("nameVi","nameEn","regionVi","catalogStatus","nutritionStatus","caloriesKcal","proteinG","carbsG","fatG","nutritionSource","standardServingLabel","standardServingGrams","sourceMetadata");
        case recipes->Set.of("key","title","foodId","servings","preparationMinutes","status","ingredients","steps","sourceMetadata");
        case ingredients->Set.of("key","name","state","sourceMetadata");
        case nutrition->Set.of("ingredientId","basisGrams","caloriesKcal","proteinG","carbsG","fatG","status","sourceMetadata");
        case prices->Set.of("ingredientId","region","basisQuantity","unit","currency","lower","upper","packSize","observedAt","expiresAt","verificationStatus","sourceMetadata");
        default->Set.of();};}
    public void validateCreate(Resource resource,JsonNode body){
        AdminResourcePolicy.method(resource,"POST");
        if(body==null||!body.isObject()||body.isEmpty()||body.propertyNames().stream().anyMatch(k->!createFields(resource).contains(k)))invalid();
    }
    public long create(Resource resource,JsonNode body,Long actorId,Instant now){
        validateCreate(resource,body);Map<String,Object> row=reads.toMap(body);
        Map<String,Object>columns=columns(resource,row,true);
        if(resource!=Resource.foods)columns.putAll(source(row,resource));
        else if(hasTable("nutrition_references"))source(row,resource);
        if(resource==Resource.foods){columns.put("created_by",actorId);columns.put("updated_by",actorId);}
        String sql="INSERT INTO "+resource.table()+" ("+String.join(",",columns.keySet())+") VALUES ("+String.join(",",java.util.Collections.nCopies(columns.size(),"?"))+")";
        var holder=new GeneratedKeyHolder();
        jdbc.update(connection->{var statement=connection.prepareStatement(sql,Statement.RETURN_GENERATED_KEYS);int i=1;for(Object value:columns.values())statement.setObject(i++,value);return statement;},holder);
        if(holder.getKey()==null)throw new AdminFailure(503,"ADMIN_DATA_UNAVAILABLE");
        long id=holder.getKey().longValue();
        if(resource==Resource.foods && !hasTable("nutrition_references")){
            hitlRevisionMetadata(resource,id,null,columns,actorId,now);
            return id;
        }
        if(resource==Resource.recipes)children(id,row);
        metadata(resource,id,row,actorId,now);
        return id;
    }
    public void patch(Resource resource,long id,JsonNode body,Map<String,Object>before,Long actorId,Instant now){
        AdminResourcePolicy.patch(resource,body);
        Map<String,Object>row=new LinkedHashMap<>(before);row.putAll(reads.toMap(body));
        if(resource==Resource.variants||resource==Resource.portions){
            Map<String,Object>columns=columns(resource,row,false);
            var args=new ArrayList<>(columns.values());args.add(id);
            jdbc.update("UPDATE "+resource.table()+" SET "+String.join(",",columns.keySet().stream().map(k->k+"=?").toList())+" WHERE id=?",args.toArray());
            hitlRevisionMetadata(resource,id,before,columns,actorId,now);
            return;
        }
        if(resource==Resource.foods && !hasTable("nutrition_references")){
            if(before.get("modelClassLabel")!=null && body.has("catalogStatus") && !"PUBLISHED".equals(body.get("catalogStatus").asText(""))){
                throw new AdminFailure(409,"ADMIN_SAFETY_CONFLICT","Cannot archive an active YOLO-mapped base food.");
            }
            Map<String,Object>columns=columns(resource,row,false);
            columns.put("updated_by",actorId);
            var args=new ArrayList<>(columns.values());args.add(id);
            jdbc.update("UPDATE "+resource.table()+" SET "+String.join(",",columns.keySet().stream().map(k->k+"=?").toList())+" WHERE id=?",args.toArray());
            hitlRevisionMetadata(resource,id,before,columns,actorId,now);
            return;
        }
        source(row,resource);
        Map<String,Object>columns=columns(resource,row,false);
        if(resource!=Resource.foods)columns.putAll(source(row,resource));
        else columns.put("updated_by",actorId);
        var args=new ArrayList<>(columns.values());args.add(id);
        jdbc.update("UPDATE "+resource.table()+" SET "+String.join(",",columns.keySet().stream().map(k->k+"=?").toList())+" WHERE id=?",args.toArray());
        if(resource==Resource.recipes)children(id,row);
        metadata(resource,id,row,actorId,now);
    }
    public void delete(Resource resource,long id){
        AdminResourcePolicy.method(resource,"DELETE");
        var references=jdbc.queryForList("SELECT TABLE_NAME AS table_name,COLUMN_NAME AS column_name FROM information_schema.KEY_COLUMN_USAGE WHERE REFERENCED_TABLE_SCHEMA=DATABASE() AND REFERENCED_TABLE_NAME=?",resource.table());
        for(var reference:references){
            String table=reference.get("table_name").toString(),column=reference.get("column_name").toString();
            if(resource==Resource.recipes&&Set.of("recipe_ingredients","recipe_steps").contains(table))continue;
            if(!table.matches("[a-z0-9_]+")||!column.matches("[a-z0-9_]+"))throw new AdminFailure(503,"ADMIN_DATA_UNAVAILABLE");
            if(!jdbc.queryForList("SELECT 1 FROM `"+table+"` WHERE `"+column+"`=? LIMIT 1",id).isEmpty())throw new AdminFailure(409,"RESOURCE_IN_USE");
        }
        if(resource==Resource.recipes){jdbc.update("DELETE FROM recipe_ingredients WHERE recipe_id=?",id);jdbc.update("DELETE FROM recipe_steps WHERE recipe_id=?",id);}
        jdbc.update("DELETE FROM "+resource.table()+" WHERE id=?",id);
        jdbc.update("DELETE FROM admin_catalog_metadata WHERE resource_type=? AND resource_id=?",resource.path(),id);
        // Historical provenance/audit rows deliberately remain immutable.
    }
    private Map<String,Object>columns(Resource resource,Map<String,Object>row,boolean create){
        Map<String,Object>c=new LinkedHashMap<>();
        switch(resource){
            case foods->{
                c.put("name_vi",text(row,"nameVi",200,true));c.put("name_en",text(row,"nameEn",200,false));c.put("region_vi",text(row,"regionVi",120,false));
                String status=choice(row,"nutritionStatus",Set.of("PENDING","AVAILABLE"));c.put("nutrition_status",status);
                String[] fields={"caloriesKcal","proteinG","carbsG","fatG"},cols={"calories_per_100g_kcal","protein_per_100g_g","carbs_per_100g_g","fat_per_100g_g"};
                for(int i=0;i<fields.length;i++)c.put(cols[i],status.equals("PENDING")?null:decimal(row,fields[i],true,false,2,6));
                c.put("data_quality",status.equals("PENDING")?null:"ESTIMATED");
                if(hasTable("nutrition_references")){
                    c.put("nutrition_source",status.equals("PENDING")?null:"Admin source-bound reference; see sourceMetadata");
                } else {
                    c.put("nutrition_source",status.equals("PENDING")?text(row,"nutritionSource",500,false):text(row,"nutritionSource",500,true));
                    String catStatus=row.get("catalogStatus")==null?"PUBLISHED":choice(row,"catalogStatus",Set.of("DRAFT","PUBLISHED","ARCHIVED"));
                    c.put("catalog_status",catStatus);
                    String servingLabel=row.get("standardServingLabel")==null?(create?"1 phần":null):text(row,"standardServingLabel",80,true);
                    if(servingLabel!=null)c.put("standard_serving_label",servingLabel);
                    if(row.containsKey("standardServingGrams"))c.put("standard_serving_grams",decimal(row,"standardServingGrams",false,true,2,7));
                }
            }
            case variants->{
                boolean isOther=Boolean.TRUE.equals(row.get("isOther"))||row.get("isOther") instanceof Number n&&n.intValue()==1;
                c.put("name_vi",text(row,"nameVi",200,true));
                String status=choice(row,"nutritionStatus",Set.of("PENDING","AVAILABLE"));
                if(isOther&&status.equals("AVAILABLE"))invalid();
                c.put("nutrition_status",status);
                String[] fields={"caloriesKcal","proteinG","carbsG","fatG"},cols={"calories_per_100g_kcal","protein_per_100g_g","carbs_per_100g_g","fat_per_100g_g"};
                if(status.equals("PENDING")){
                    for(String col:cols)c.put(col,null);
                    c.put("data_quality",null);
                    c.put("verification_status","UNVERIFIED");
                    c.put("nutrition_source",text(row,"nutritionSource",1000,false));
                } else {
                    for(int i=0;i<fields.length;i++)c.put(cols[i],decimal(row,fields[i],true,false,2,6));
                    String dq=row.get("dataQuality")==null?"ESTIMATED":choice(row,"dataQuality",Set.of("VERIFIED","ESTIMATED"));
                    String vs=row.get("verificationStatus")==null?"SECONDARY_SOURCE_UNVERIFIED":choice(row,"verificationStatus",Set.of("PRIMARY_SOURCE_VERIFIED","SECONDARY_SOURCE_UNVERIFIED","UNVERIFIED"));
                    c.put("data_quality",dq);
                    c.put("verification_status",vs);
                    c.put("nutrition_source",text(row,"nutritionSource",1000,true));
                }
                if(row.get("active")!=null){
                    Object activeVal=row.get("active");
                    if(!(activeVal instanceof Boolean))invalid();
                    c.put("is_active",activeVal);
                }
            }
            case portions->{
                c.put("label_vi",text(row,"labelVi",80,true));
                c.put("serving_unit",text(row,"servingUnit",40,true));
                BigDecimal grams=decimal(row,"grams",true,true,2,7);
                if(grams.compareTo(new BigDecimal("0.01"))<0||grams.compareTo(new BigDecimal("5000.00"))>0)invalid();
                c.put("grams",grams);
                c.put("weight_basis",choice(row,"weightBasis",Set.of("ESTIMATED_SERVING","MEASURED_REFERENCE","MANUFACTURER_LABEL")));
                c.put("basis_note",text(row,"basisNote",500,false));
                if(row.get("active")!=null){
                    Object activeVal=row.get("active");
                    if(!(activeVal instanceof Boolean))invalid();
                    c.put("is_active",activeVal);
                }
            }
            case ingredients->{if(create){c.put("ingredient_key",text(row,"key",100,true));c.put("food_state",choice(row,"state",Set.of("RAW","COOKED","UNKNOWN")));}c.put("name_vi",text(row,"name",200,true));}
            case recipes->{
                if(create)c.put("recipe_key",text(row,"key",100,true));c.put("title",text(row,"title",200,true));
                Object food=row.get("foodId");Long foodId=food==null?null:positiveId(food);c.put("food_id",foodId);
                if(foodId!=null){var foods=jdbc.queryForList("SELECT name_vi FROM foods WHERE id=?",foodId);if(foods.size()!=1||!foods.getFirst().get("name_vi").toString().equalsIgnoreCase(row.get("title").toString().strip()))invalid();}
                BigDecimal servings=decimal(row,"servings",true,true,0,2);if(servings.compareTo(BigDecimal.valueOf(20))>0)invalid();c.put("yield_servings",servings);
                c.put("status",choice(row,"status",Set.of("DRAFT","PUBLISHED")));validateChildren(row);
                if(row.get("preparationMinutes")!=null){BigDecimal minutes=decimal(row,"preparationMinutes",true,true,0,9);if(minutes.compareTo(BigDecimal.valueOf(Integer.MAX_VALUE))>0)invalid();}
            }
            case nutrition->{
                if(create)c.put("ingredient_id",positiveId(row.get("ingredientId")));
                BigDecimal basis=decimal(row,"basisGrams",true,true,4,8);String status=choice(row,"status",Set.of("PENDING","AVAILABLE"));
                c.put("basis_grams",new BigDecimal("100"));String[] fields={"caloriesKcal","proteinG","carbsG","fatG"},cols={"kcal","protein_g","carbs_g","fat_g"};
                for(int i=0;i<fields.length;i++){
                    BigDecimal value=decimal(row,fields[i],status.equals("AVAILABLE"),false,6,12);
                    c.put(cols[i],value==null?null:value.multiply(new BigDecimal("100")).divide(basis,6,RoundingMode.HALF_UP));
                }
                var definitions=jdbc.queryForList("SELECT food_state FROM ingredients WHERE id=?",positiveId(row.get("ingredientId")));
                if(definitions.size()!=1)invalid();String state=definitions.getFirst().get("food_state").toString();
                c.put("food_state",state);c.put("energy_method","ADMIN_SOURCE_REFERENCE");
                if(status.equals("AVAILABLE")&&state.equals("UNKNOWN"))invalid();
            }
            case prices->{
                c.put("ingredient_id",positiveId(row.get("ingredientId")));c.put("region_code",text(row,"region",100,true));
                c.put("basis_quantity",decimal(row,"basisQuantity",true,true,6,12));c.put("unit_code",choice(row,"unit",Set.of("G","KG","ML","L","PIECE")));
                choice(row,"currency",Set.of("VND"));c.put("currency_code","VND");
                BigDecimal lower=decimal(row,"lower",true,false,6,12),upper=decimal(row,"upper",true,false,6,12);if(upper.compareTo(lower)<0)invalid();
                c.put("amount",lower);c.put("amount_upper",upper);c.put("reference_only",true);c.put("cost_basis","LEGACY_UNSPECIFIED");c.put("price_conditions","REGULAR_RETAIL");
                c.put("observed_at",AdminMutationService.utc(AdminReadService.utcInput(text(row,"observedAt",64,true)).toInstant()));
                c.put("valid_until",row.get("expiresAt")==null?null:AdminMutationService.utc(AdminReadService.utcInput(row.get("expiresAt").toString()).toInstant()));
                choice(row,"verificationStatus",Set.of("VERIFIED","ESTIMATED","UNKNOWN"));
                if(row.get("packSize")!=null)decimal(row,"packSize",true,true,6,12);
            }
            default->throw new AdminFailure(405,"METHOD_NOT_ALLOWED");
        }
        return c;
    }
    private Map<String,Object>source(Map<String,Object>row,Resource resource){
        Object supplied=row.get("sourceMetadata");if(!(supplied instanceof List<?>list)||list.isEmpty()||list.size()>100)invalid();
        for(Object item:(List<?>)supplied){
            if(!(item instanceof Map<?,?>))invalid();
            @SuppressWarnings("unchecked") var entry=(Map<String,Object>)item;
            if(!entry.keySet().stream().allMatch(Set.of("sourceId","recordId","url","title","permissionStatus","retrievedAt","updatedAt","verificationStatus")::contains))invalid();
            text(entry,"sourceId",80,true);text(entry,"recordId",255,true);text(entry,"title",2000,true);
            choice(entry,"permissionStatus",Set.of("CLEARED"));choice(entry,"verificationStatus",Set.of("VERIFIED","ESTIMATED","UNKNOWN"));
            String url=text(entry,"url",2000,false);
            if(url!=null){try{var uri=java.net.URI.create(url);if(!"https".equals(uri.getScheme())||uri.getHost()==null||uri.getUserInfo()!=null)invalid();}catch(IllegalArgumentException invalid){throw new AdminFailure(400,"INVALID_ADMIN_REQUEST");}}
            for(String time:List.of("retrievedAt","updatedAt"))if(entry.get(time)!=null)AdminReadService.utcInput(text(entry,time,64,true));
            if(item!=((List<?>)supplied).getFirst()){var single=new LinkedHashMap<>(row);single.put("sourceMetadata",List.of(item));source(single,resource);}
        }
        @SuppressWarnings("unchecked") Map<String,Object>source=(Map<String,Object>)((List<?>)supplied).getFirst();
        if(!source.keySet().stream().allMatch(Set.of("sourceId","recordId","url","title","permissionStatus","retrievedAt","updatedAt","verificationStatus")::contains)
                ||!"CLEARED".equals(source.get("permissionStatus")))invalid();
        String name=text(source,"sourceId",80,true),record=text(source,"recordId",255,true),url=text(source,"url",2000,false);
        List<String>tables=resource==Resource.prices?List.of("ingredient_reference_prices"):resource==Resource.recipes?List.of("recipes"):List.of("nutrition_references","ingredients");
        for(String table:tables){
            String stateColumn=Set.of("ingredients","nutrition_references").contains(table)?"food_state":"NULL";
            var known=jdbc.queryForList("SELECT source_name,source_record_id,source_url,license_code,permission_verified,CAST(source_updated_at AS CHAR) AS source_updated_at,CAST(retrieved_at AS CHAR) AS retrieved_at,"+stateColumn+" AS source_food_state FROM "+table+" WHERE source_name=? AND source_record_id=? AND permission_verified=1 AND license_code NOT IN ('UNKNOWN','UNVERIFIED')",name,record);
            for(var provenance:known){
                String actual=provenance.get("source_url").toString();
                if(url==null?!actual.startsWith("urn:foodai:authored:"):!url.equals(actual))continue;
                if(resource==Resource.ingredients&&!java.util.Objects.equals(provenance.get("source_food_state"),row.get("state")))continue;
                if(resource==Resource.nutrition){var states=jdbc.queryForList("SELECT food_state FROM ingredients WHERE id=?",positiveId(row.get("ingredientId")));
                    if(states.size()!=1||!java.util.Objects.equals(provenance.get("source_food_state"),states.getFirst().get("food_state")))continue;}
                var result=new LinkedHashMap<>(provenance);result.remove("source_food_state");return result;
            }
        }
        // Original recipe authoring reuses the existing reviewed authoring permission;
        // it is an internal identifier, never a made-up external nutrition citation.
        if(resource==Resource.recipes&&url==null&&name.equals("FoodAI AI-assisted draft; not kitchen-tested")&&record.matches("[a-z0-9:.-]+")){
            Integer permission=jdbc.queryForObject("SELECT COUNT(*) FROM recipes WHERE source_name=? AND license_code='USER_AUTHORIZED_ORIGINAL_DRAFT' AND permission_verified=1",Integer.class,name);
            if(permission!=null&&permission>0){var p=new LinkedHashMap<String,Object>();p.put("source_name",name);p.put("source_record_id",record);p.put("source_url","urn:foodai:authored:admin:"+record);
                p.put("license_code","USER_AUTHORIZED_ORIGINAL_DRAFT");p.put("permission_verified",true);p.put("source_updated_at",null);p.put("retrieved_at",AdminMutationService.utc(Instant.now()));return p;}
        }
        throw new AdminFailure(400,"INVALID_ADMIN_REQUEST","A reviewed, permission-cleared source record is required before publication.");
    }
    private boolean hasTable(String tableName){
        Integer present=jdbc.queryForObject("SELECT COUNT(*) FROM information_schema.tables WHERE table_schema=DATABASE() AND table_name=?",Integer.class,tableName);
        return present!=null && present>0;
    }
    private void hitlRevisionMetadata(Resource resource,long id,Map<String,Object>before,Map<String,Object>updatedColumns,Long actorId,Instant now){
        Integer metaPresent=jdbc.queryForObject("SELECT COUNT(*) FROM information_schema.tables WHERE table_schema=DATABASE() AND table_name='admin_catalog_metadata'",Integer.class);
        if(metaPresent==null||metaPresent==0)return;
        var metadata=new LinkedHashMap<>(reads.metadata(resource,id));
        metadata.put("lastUpdatedBy",actorId);
        metadata.put("lastUpdatedAt",now.toString());
        metadata.put("updatedColumns",new ArrayList<>(updatedColumns.keySet()));
        if(before!=null&&before.get("version")!=null)metadata.put("previousVersion",before.get("version"));
        String json=reads.writeJson(metadata);
        jdbc.update("INSERT INTO admin_catalog_metadata(resource_type,resource_id,revision,metadata_json,updated_at) VALUES(?,?,1,?,?) ON DUPLICATE KEY UPDATE revision=revision+1,metadata_json=VALUES(metadata_json),updated_at=VALUES(updated_at)",resource.path(),id,json,AdminMutationService.utc(now));
        jdbc.update("INSERT INTO admin_catalog_metadata_history(resource_type,resource_id,revision,metadata_json,actor_id,created_at) SELECT resource_type,resource_id,revision,metadata_json,?,? FROM admin_catalog_metadata WHERE resource_type=? AND resource_id=?",actorId,AdminMutationService.utc(now),resource.path(),id);
    }
    private void metadata(Resource resource,long id,Map<String,Object>row,Long actorId,Instant now){
        var metadata=new LinkedHashMap<>(reads.metadata(resource,id));metadata.put("sourceMetadata",row.get("sourceMetadata"));
        if(resource==Resource.recipes)metadata.put("preparationMinutes",row.get("preparationMinutes"));
        if(resource==Resource.prices){metadata.put("approvalStatus","PENDING");metadata.put("runtimePromoted",false);metadata.put("verificationStatus",row.get("verificationStatus"));metadata.put("packSize",row.get("packSize"));}
        String json=reads.writeJson(metadata);
        jdbc.update("INSERT INTO admin_catalog_metadata(resource_type,resource_id,revision,metadata_json,updated_at) VALUES(?,?,1,?,?) ON DUPLICATE KEY UPDATE revision=revision+1,metadata_json=VALUES(metadata_json),updated_at=VALUES(updated_at)",resource.path(),id,json,AdminMutationService.utc(now));
        jdbc.update("INSERT INTO admin_catalog_metadata_history(resource_type,resource_id,revision,metadata_json,actor_id,created_at) SELECT resource_type,resource_id,revision,metadata_json,?,? FROM admin_catalog_metadata WHERE resource_type=? AND resource_id=?",actorId,AdminMutationService.utc(now),resource.path(),id);
    }
    private void children(long recipeId,Map<String,Object>row){
        validateChildren(row);jdbc.update("DELETE FROM recipe_ingredients WHERE recipe_id=?",recipeId);jdbc.update("DELETE FROM recipe_steps WHERE recipe_id=?",recipeId);
        for(Object value:(List<?>)row.get("ingredients")){var item=(Map<?,?>)value;jdbc.update("INSERT INTO recipe_ingredients(recipe_id,ingredient_id,quantity,unit_code) VALUES(?,?,?,?)",recipeId,positiveId(item.get("ingredientId")),item.get("quantity"),item.get("unit"));}
        for(Object value:(List<?>)row.get("steps")){var item=(Map<?,?>)value;jdbc.update("INSERT INTO recipe_steps(recipe_id,step_number,instruction) VALUES(?,?,?)",recipeId,item.get("stepNumber"),item.get("instruction"));}
    }
    static void validateChildren(Map<String,Object>row){
        if(!(row.get("ingredients") instanceof List<?>ingredients)||ingredients.isEmpty()||ingredients.size()>100
                ||!(row.get("steps") instanceof List<?>steps)||steps.isEmpty()||steps.size()>100)invalid();
        var ids=new java.util.HashSet<Long>();
        for(Object value:(List<?>)row.get("ingredients")){
            if(!(value instanceof Map<?,?>map)||!map.keySet().equals(Set.of("ingredientId","quantity","unit")))invalid();
            @SuppressWarnings("unchecked") var item=(Map<String,Object>)value;
            if(!ids.add(positiveId(item.get("ingredientId"))))invalid();decimal(item,"quantity",true,true,6,12);choice(item,"unit",Set.of("G","KG","ML","L","PIECE"));
        }
        int expected=1;for(Object value:(List<?>)row.get("steps")){
            if(!(value instanceof Map<?,?>map)||!map.keySet().equals(Set.of("stepNumber","instruction")))invalid();
            @SuppressWarnings("unchecked") var item=(Map<String,Object>)value;
            if(positiveId(item.get("stepNumber"))!=expected++)invalid();text(item,"instruction",4000,true);
        }
    }
    static String text(Map<String,Object>row,String key,int max,boolean required){Object raw=row.get(key);if(raw==null){if(required)invalid();return null;}if(!(raw instanceof String))invalid();String text=raw.toString().strip();if(text.isBlank()||text.length()>max)invalid();return text;}
    static long positiveId(Object raw){if(!(raw instanceof Number))invalid();try{return AdminReadService.positive(new BigDecimal(raw.toString()).toBigIntegerExact().toString());}catch(ArithmeticException invalid){throw new AdminFailure(400,"INVALID_ADMIN_REQUEST");}}
    static BigDecimal decimal(Map<String,Object>row,String key,boolean required,boolean positive,int scale,int integers){Object raw=row.get(key);if(raw==null){if(required)invalid();return null;}if(!(raw instanceof Number))invalid();try{BigDecimal value=new BigDecimal(raw.toString());value.setScale(scale,RoundingMode.UNNECESSARY);if(value.signum()<0||positive&&value.signum()==0||value.precision()-value.scale()>integers)invalid();return value;}catch(ArithmeticException|NumberFormatException invalid){throw new AdminFailure(400,"INVALID_ADMIN_REQUEST");}}
    static String choice(Map<String,Object>row,String key,Set<String>allowed){String value=text(row,key,32,true);if(!allowed.contains(value))invalid();return value;}
    static void invalid(){throw new AdminFailure(400,"INVALID_ADMIN_REQUEST");}
}
