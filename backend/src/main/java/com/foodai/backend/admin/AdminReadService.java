package com.foodai.backend.admin;

import static com.foodai.backend.admin.AdminResourcePolicy.Resource;
import com.foodai.backend.recommendation.HitlCookHomeService;
import java.io.InputStream;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/** Parameterized read projections over fixed admin resources; never returns an entity, private image URL, or raw audit details. */
@Service
public class AdminReadService {
    public record Page(List<Map<String,Object>>items,int page,int size,long totalElements,long totalPages) {
        public Page { items=List.copyOf(items); }
    }
    final JdbcTemplate jdbc;
    final ObjectMapper mapper;
    final String operationalOffset;
    private final ObjectProvider<HitlCookHomeService> hitlCookHome;
    private final String geoapifyApiKey;

    public AdminReadService(JdbcTemplate jdbc,ObjectMapper mapper,String offset) {
        this(jdbc,mapper,offset,null,"");
    }

    @Autowired
    public AdminReadService(
            JdbcTemplate jdbc,
            ObjectMapper mapper,
            @Value("${foodai.admin.operational-source-offset:}") String offset,
            ObjectProvider<HitlCookHomeService> hitlCookHome,
            @Value("${geoapify.api-key:${GEOAPIFY_API_KEY:}}") String geoapifyApiKey) {
        this.jdbc=jdbc;
        this.mapper=mapper;
        this.operationalOffset=offset;
        this.hitlCookHome=hitlCookHome;
        this.geoapifyApiKey=geoapifyApiKey==null?"":geoapifyApiKey.strip();
    }

    @Transactional(readOnly=true,isolation=org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
    public Page list(Resource resource,Map<String,String[]>parameters) {
        AdminResourcePolicy.query(resource,parameters);
        int page=integer(parameters,"page",0,0,Integer.MAX_VALUE),size=integer(parameters,"size",20,1,100);
        if(resource==Resource.locations){
            return paginateMemory(buildLocationsCatalog(),parameters,page,size,Set.of("name","providerType","status","region"));
        }
        if(resource==Resource.recipes && !tableExists("recipes")){
            var cook=hitlCookHome==null?null:hitlCookHome.getIfAvailable();
            List<Map<String,Object>> all=cook==null?List.of():cook.adminRecipesSnapshot();
            return paginateMemory(all,parameters,page,size,Set.of("title","key","category","sourceName"));
        }
        if(resource==Resource.prices && !tableExists("ingredient_reference_prices")){
            return paginateMemory(buildRuntimePricesCatalog(),parameters,page,size,Set.of("itemKey","nameVi","priceType","region","source"));
        }
        var args=new ArrayList<Object>();String where=where(resource,parameters,args);
        Long total=jdbc.queryForObject("SELECT COUNT(*) "+fromClause(resource)+" WHERE "+where,Long.class,args.toArray());
        if(total==null||total<0)throw new AdminFailure(503,"ADMIN_DATA_UNAVAILABLE");
        args.add(size);args.add((long)page*size);
        String order=switch(resource){
            case audit_logs,recognition_feedback->"t.created_at DESC,t.id DESC";
            case variants->"t.food_id ASC,t.display_order ASC,t.id ASC";
            case portions->"t.food_id ASC,t.variant_id ASC,t.display_order ASC,t.id ASC";
            default->"t.id ASC";
        };
        var rows=jdbc.queryForList(select(resource)+" "+fromClause(resource)+" WHERE "+where+" ORDER BY "+order+" LIMIT ? OFFSET ?",args.toArray());
        var result=rows.stream().map(row->project(resource,row)).toList();
        return new Page(result,page,size,total,total/size+(total%size==0?0:1));
    }

    @Transactional(readOnly=true)
    public Map<String,Object> detail(Resource resource,long id) {
        if(id<=0)throw new AdminFailure(400,"INVALID_ADMIN_REQUEST");
        if(resource==Resource.locations){
            return findInMemory(buildLocationsCatalog(),id);
        }
        if(resource==Resource.recipes && !tableExists("recipes")){
            var cook=hitlCookHome==null?null:hitlCookHome.getIfAvailable();
            return findInMemory(cook==null?List.of():cook.adminRecipesSnapshot(),id);
        }
        if(resource==Resource.prices && !tableExists("ingredient_reference_prices")){
            return findInMemory(buildRuntimePricesCatalog(),id);
        }
        var rows=jdbc.queryForList(select(resource)+" "+fromClause(resource)+" WHERE t.id=?",id);
        if(rows.isEmpty())throw new AdminFailure(404,"RESOURCE_NOT_FOUND");
        if(rows.size()!=1)throw new AdminFailure(503,"ADMIN_DATA_UNAVAILABLE");
        return project(resource,rows.getFirst());
    }

    private static String fromClause(Resource resource){
        return switch(resource){
            case variants->"FROM food_variants t JOIN foods f ON f.id=t.food_id";
            case portions->"FROM food_portions t JOIN foods f ON f.id=t.food_id LEFT JOIN food_variants v ON v.id=t.variant_id";
            case recognition_feedback->"FROM recognition_feedback t JOIN recognition_items ri ON ri.id=t.recognition_item_id LEFT JOIN foods pf ON pf.id=t.previous_food_id LEFT JOIN foods cf ON cf.id=t.corrected_food_id";
            default->"FROM "+resource.table()+" t";
        };
    }

    static String select(Resource resource) {
        String columns=switch(resource){
            case foods->"t.name_vi AS nameVi,t.name_en AS nameEn,t.region_vi AS regionVi,t.nutrition_status AS nutritionStatus,"+
                    "t.calories_per_100g_kcal AS caloriesKcal,t.protein_per_100g_g AS proteinG,t.carbs_per_100g_g AS carbsG,t.fat_per_100g_g AS fatG,"+
                    "t.catalog_status AS catalogStatus,t.nutrition_source AS nutritionSource,"+
                    "t.standard_serving_label AS standardServingLabel,t.standard_serving_grams AS standardServingGrams";
            case variants->"t.food_id AS foodId,f.name_vi AS foodNameVi,t.variant_key AS variantKey,t.name_vi AS nameVi,"+
                    "t.is_other AS isOther,t.is_active AS active,t.nutrition_status AS nutritionStatus,"+
                    "t.calories_per_100g_kcal AS caloriesKcal,t.protein_per_100g_g AS proteinG,t.carbs_per_100g_g AS carbsG,t.fat_per_100g_g AS fatG,"+
                    "t.data_quality AS dataQuality,t.estimation_method AS estimationMethod,t.verification_status AS verificationStatus,"+
                    "t.nutrition_source AS nutritionSource,t.display_order AS displayOrder";
            case portions->"t.food_id AS foodId,f.name_vi AS foodNameVi,t.variant_id AS variantId,v.name_vi AS variantNameVi,"+
                    "t.portion_key AS portionKey,t.label_vi AS labelVi,t.serving_unit AS servingUnit,t.grams,"+
                    "t.weight_basis AS weightBasis,t.basis_note AS basisNote,t.is_active AS active,t.display_order AS displayOrder";
            case recipes->"t.recipe_key AS `key`,t.title,t.food_id AS foodId,t.yield_servings AS servings,t.status";
            case ingredients->"t.ingredient_key AS `key`,t.name_vi AS name,t.food_state AS state";
            case nutrition->"t.ingredient_id AS ingredientId,t.basis_grams AS basisGrams,t.kcal AS caloriesKcal,t.protein_g AS proteinG,t.carbs_g AS carbsG,t.fat_g AS fatG,"+nutritionStatus()+" AS status";
            case prices->"t.ingredient_id AS ingredientId,t.region_code AS region,t.basis_quantity AS basisQuantity,t.unit_code AS unit,t.currency_code AS currency,"+
                    "t.amount AS lower,t.amount_upper AS upper,CAST(t.observed_at AS CHAR) AS observedAt,CAST(t.valid_until AS CHAR) AS expiresAt";
            case recognition_feedback->"t.recognition_item_id AS recognitionItemId,ri.session_id AS sessionId,ri.predicted_label AS predictedLabel,"+
                    "t.previous_food_id AS previousFoodId,pf.name_vi AS previousFoodNameVi,t.corrected_food_id AS correctedFoodId,cf.name_vi AS correctedFoodNameVi,"+
                    "t.previous_portion_multiplier AS previousPortionMultiplier,t.corrected_portion_multiplier AS correctedPortionMultiplier,"+
                    "t.correction_note AS correctionNote,ri.item_status AS itemStatus,CAST(t.created_at AS CHAR) AS createdAt";
            case locations->"'' AS name";
            case users->"t.email,t.full_name AS fullName,t.role,t.account_status AS status,CAST(t.created_at AS CHAR) AS createdAt";
            case audit_logs->"t.actor_user_id AS actorId,t.action_code AS action,t.object_type AS resourceType,t.object_id AS resourceId,"+
                    "CASE WHEN t.outcome='SUCCESS' THEN 'SUCCESS' WHEN JSON_UNQUOTE(JSON_EXTRACT(t.details_json,'$.outcomeKind'))='DENIED' THEN 'DENIED' ELSE 'FAILED' END AS outcome,"+
                    "CAST(t.created_at AS CHAR) AS createdAt,JSON_UNQUOTE(JSON_EXTRACT(t.details_json,'$.requestId')) AS requestId,"+
                    "JSON_UNQUOTE(JSON_EXTRACT(t.details_json,'$.clockBasis')) AS internalClockBasis";
        };
        if(Set.of(Resource.recipes,Resource.ingredients,Resource.nutrition,Resource.prices).contains(resource))
            columns+=",t.source_name AS internalSourceName,t.source_record_id AS internalSourceRecordId,t.source_url AS internalSourceUrl,t.permission_verified AS internalPermission";
        return "SELECT t.id,"+columns;
    }

    private static String nutritionStatus(){return "CASE WHEN t.kcal IS NOT NULL AND t.protein_g IS NOT NULL AND t.carbs_g IS NOT NULL AND t.fat_g IS NOT NULL THEN 'AVAILABLE' ELSE 'PENDING' END";}

    private String where(Resource resource,Map<String,String[]>parameters,List<Object>args) {
        StringBuilder where=new StringBuilder("1=1");String q=text(parameters,"q",100),status=text(parameters,"status",32);
        if(q!=null&&!q.isBlank()){
            String escaped="%"+q.replace("=","==").replace("%","=%").replace("_","=_")+"%";
            if(resource==Resource.variants){
                where.append(" AND (t.name_vi LIKE ? ESCAPE '=' OR f.name_vi LIKE ? ESCAPE '=' OR t.variant_key LIKE ? ESCAPE '=')");
                args.add(escaped);args.add(escaped);args.add(escaped);
            } else if(resource==Resource.portions){
                where.append(" AND (t.label_vi LIKE ? ESCAPE '=' OR f.name_vi LIKE ? ESCAPE '=' OR COALESCE(v.name_vi,'') LIKE ? ESCAPE '=')");
                args.add(escaped);args.add(escaped);args.add(escaped);
            } else if(resource==Resource.recognition_feedback){
                where.append(" AND (COALESCE(ri.predicted_label,'') LIKE ? ESCAPE '=' OR COALESCE(cf.name_vi,'') LIKE ? ESCAPE '=' OR COALESCE(t.correction_note,'') LIKE ? ESCAPE '=')");
                args.add(escaped);args.add(escaped);args.add(escaped);
            } else {
                String column=switch(resource){
                    case foods->"t.name_vi";
                    case recipes->"t.title";
                    case ingredients->"t.name_vi";
                    case users->"t.email";
                    case audit_logs->"t.action_code";
                    default->"CONCAT(t.source_name,' ',t.source_record_id)";
                };
                where.append(" AND ").append(column).append(" LIKE ? ESCAPE '='");args.add(escaped);
            }
        }
        if(status!=null){
            Set<String>allowed=switch(resource){
                case foods,variants,nutrition->Set.of("PENDING","AVAILABLE");
                case recipes->Set.of("DRAFT","PUBLISHED");
                case ingredients->Set.of("RAW","COOKED","UNKNOWN");
                case users->Set.of("ACTIVE","SUSPENDED","DELETED");
                case audit_logs->Set.of("SUCCESS","DENIED","FAILED");
                case prices->Set.of("PENDING","APPROVED","REJECTED");
                case recognition_feedback->Set.of("PREDICTED","CONFIRMED","REJECTED");
                default->Set.of();
            };
            if(!allowed.contains(status))throw new AdminFailure(400,"INVALID_ADMIN_REQUEST");
            if(resource==Resource.prices){
                where.append(" AND COALESCE((SELECT JSON_UNQUOTE(JSON_EXTRACT(m.metadata_json,'$.approvalStatus')) FROM admin_catalog_metadata m WHERE m.resource_type='prices' AND m.resource_id=t.id),'PENDING')=?");
            } else if(resource==Resource.audit_logs){
                where.append(" AND (CASE WHEN t.outcome='SUCCESS' THEN 'SUCCESS' WHEN JSON_UNQUOTE(JSON_EXTRACT(t.details_json,'$.outcomeKind'))='DENIED' THEN 'DENIED' ELSE 'FAILED' END)=?");
            } else if(resource==Resource.recognition_feedback){
                where.append(" AND ri.item_status=?");
            } else {
                where.append(" AND ").append(switch(resource){
                    case foods,variants->"t.nutrition_status";
                    case users->"t.account_status";
                    case ingredients->"t.food_state";
                    case nutrition->"("+nutritionStatus()+")";
                    default->"t.status";
                }).append("=?");
            }
            args.add(status);
        }
        if(parameters.containsKey("foodId")){
            where.append(" AND t.food_id=?");
            args.add(positive(parameters.get("foodId")[0]));
        }
        if(parameters.containsKey("variantId")){
            where.append(" AND t.variant_id=?");
            args.add(positive(parameters.get("variantId")[0]));
        }
        String verificationStatus=text(parameters,"verificationStatus",40);
        if(verificationStatus!=null){
            if(!Set.of("PRIMARY_SOURCE_VERIFIED","SECONDARY_SOURCE_UNVERIFIED","UNVERIFIED").contains(verificationStatus))
                throw new AdminFailure(400,"INVALID_ADMIN_REQUEST");
            where.append(" AND t.verification_status=?");
            args.add(verificationStatus);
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
        if(resource==Resource.users||resource==Resource.audit_logs||resource==Resource.recognition_feedback){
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
        if(resource==Resource.foods && tableExists("food_variants")){
            var counts=jdbc.queryForMap(
                    "SELECT (SELECT COUNT(*) FROM food_variants WHERE food_id=?) AS vc, "
                    +"(SELECT COUNT(*) FROM food_variants WHERE food_id=? AND nutrition_status='AVAILABLE') AS avc, "
                    +"(SELECT COUNT(*) FROM food_portions WHERE food_id=?) AS pc, "
                    +"(SELECT class_label FROM model_food_classes WHERE food_id=? LIMIT 1) AS mcl",
                    id,id,id,id);
            if(counts!=null){
                output.put("variantCount",counts.get("vc"));
                output.put("availableVariantCount",counts.get("avc"));
                output.put("portionCount",counts.get("pc"));
                output.put("modelClassLabel",counts.get("mcl"));
            }
        }
        if(Set.of(Resource.foods,Resource.recipes,Resource.ingredients,Resource.nutrition,Resource.prices).contains(resource)){
            var metadata=metadata(resource,id);
            List<Map<String,Object>>sources=List.of();
            if(output.containsKey("internalSourceName")){
                var source=new LinkedHashMap<String,Object>();source.put("sourceId",output.remove("internalSourceName"));source.put("recordId",output.remove("internalSourceRecordId"));
                Object url=output.remove("internalSourceUrl"),permission=output.remove("internalPermission");
                source.put("url",url!=null&&url.toString().startsWith("https://")?url:null);source.put("title",source.get("sourceId"));
                source.put("permissionStatus",Boolean.TRUE.equals(permission)||permission instanceof Number n&&n.intValue()==1?"CLEARED":"PENDING");
                source.put("retrievedAt",null);source.put("updatedAt",null);source.put("verificationStatus","ESTIMATED");sources=List.of(source);
            }
            Object metaSources=metadata.get("sourceMetadata");
            output.put("sourceMetadata",metaSources instanceof List<?> ? metaSources : sources);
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
        if(resource!=Resource.audit_logs && resource!=Resource.recognition_feedback && resource!=Resource.locations)
            output.put("version",hash(output));
        return output;
    }

    private List<Map<String,Object>> buildRuntimePricesCatalog() {
        List<Map<String,Object>> items=new ArrayList<>();
        var cook=hitlCookHome==null?null:hitlCookHome.getIfAvailable();
        if(cook!=null)items.addAll(cook.adminIngredientPricesSnapshot());
        long nextId=items.size()+1L;
        try(InputStream in=getClass().getResourceAsStream("/data/eat-out-prices.v1.json")){
            if(in!=null){
                JsonNode root=mapper.readTree(in);
                JsonNode entries=root.get("entries");
                if(entries!=null && entries.isArray()){
                    for(JsonNode e:entries){
                        Map<String,Object> row=new LinkedHashMap<>();
                        row.put("id",nextId++);
                        row.put("priceType","EAT_OUT_DISH");
                        row.put("itemKey",e.path("dishKey").asText(""));
                        row.put("nameVi",e.path("nameVi").asText(""));
                        row.put("region",e.path("region").asText("DN_PILOT"));
                        row.put("basisQuantity",1);
                        row.put("unit","SERVING");
                        row.put("currency","VND");
                        row.put("lower",e.path("min").isNumber()?e.path("min").decimalValue():null);
                        row.put("upper",e.path("max").isNumber()?e.path("max").decimalValue():null);
                        row.put("approvalStatus","APPROVED");
                        row.put("verificationStatus","ESTIMATED");
                        row.put("source",e.path("source").asText("ESTIMATED_DISH_CATALOG"));
                        row.put("readOnly",true);
                        row.put("dataOrigin","RUNTIME_JSON_CATALOG");
                        items.add(row);
                    }
                }
            }
        } catch(Exception ignored){
            // Keep loaded ingredient prices if eat-out file unreadable.
        }
        return List.copyOf(items);
    }

    private List<Map<String,Object>> buildLocationsCatalog() {
        boolean geoapifyReady=!geoapifyApiKey.isBlank();
        boolean overtureReady=tableExists("overture_pois");
        List<Map<String,Object>> list=new ArrayList<>();
        list.add(locationRow(1L,"Local Grocery & Market Catalog (Đà Nẵng)","LOCAL_CATALOG","AVAILABLE","DN_PILOT",
                "Danh mục siêu thị/chợ địa phương nội bộ cho tính năng Địa điểm gần tôi và Handoff đi chợ.",true));
        list.add(locationRow(2L,"OpenStreetMap + Leaflet Interactive Map","MAP_TILES","AVAILABLE","GLOBAL",
                "Bản đồ tương tác hiển thị vị trí người dùng và danh sách cửa hàng gần đây.",true));
        list.add(locationRow(3L,"Google Maps External Handoff","EXTERNAL_LINK","AVAILABLE","GLOBAL",
                "Chuyển hướng tìm quán ăn / chỉ đường trực tiếp sang Google Maps khi nhà cung cấp địa điểm trực tuyến chưa cấu hình.",true));
        list.add(locationRow(4L,"Geoapify Places Live Provider","EXTERNAL_API",geoapifyReady?"AVAILABLE":"NOT_CONFIGURED","VN",
                geoapifyReady?"Đang bật tìm địa điểm trực tuyến qua Geoapify.":"Chưa cấu hình GEOAPIFY_API_KEY; hệ thống đang dùng OpenStreetMap Live (Photon + Nominatim) làm nguồn tìm kiếm trực tiếp trong ứng dụng.",true));
        list.add(locationRow(5L,"OpenStreetMap Live Search (Photon & Nominatim)","OPEN_DATA_API","AVAILABLE","VN",
                "Tìm kiếm quán ăn, cà phê, chợ, siêu thị và giải mã khu vực trực tiếp trong FoodAI theo giấy phép ODbL (có giới hạn tần suất & bộ nhớ đệm ngắn hạn).",true));
        return List.copyOf(list);
    }

    private static Map<String,Object> locationRow(long id,String name,String providerType,String status,String region,String note,boolean readOnly){
        Map<String,Object> m=new LinkedHashMap<>();
        m.put("id",id);m.put("name",name);m.put("providerType",providerType);m.put("status",status);
        m.put("region",region);m.put("note",note);m.put("readOnly",readOnly);
        return m;
    }

    private Page paginateMemory(List<Map<String,Object>> source,Map<String,String[]>parameters,int page,int size,Set<String>searchFields){
        String q=text(parameters,"q",100);
        String status=text(parameters,"status",32);
        String region=text(parameters,"region",100);
        List<Map<String,Object>> filtered=new ArrayList<>();
        for(var row:source){
            if(q!=null){
                String needle=q.toLowerCase(Locale.ROOT);
                boolean matched=false;
                for(String f:searchFields){
                    Object val=row.get(f);
                    if(val!=null && val.toString().toLowerCase(Locale.ROOT).contains(needle)){matched=true;break;}
                }
                if(!matched)continue;
            }
            if(status!=null){
                Object s=row.getOrDefault("status",row.get("approvalStatus"));
                if(s==null || !status.equalsIgnoreCase(s.toString()))continue;
            }
            if(region!=null){
                Object r=row.get("region");
                if(r==null || !region.equalsIgnoreCase(r.toString()))continue;
            }
            filtered.add(row);
        }
        long total=filtered.size();
        int start=(int)Math.min((long)page*size,total);
        int end=(int)Math.min((long)start+size,total);
        return new Page(filtered.subList(start,end),page,size,total,total/size+(total%size==0?0:1));
    }

    private static Map<String,Object> findInMemory(List<Map<String,Object>> source,long id){
        for(var row:source){
            Object rid=row.get("id");
            if(rid instanceof Number n && n.longValue()==id)return row;
        }
        throw new AdminFailure(404,"RESOURCE_NOT_FOUND");
    }

    private boolean tableExists(String tableName){
        Integer present=jdbc.queryForObject(
                "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema=DATABASE() AND table_name=?",
                Integer.class,tableName);
        return present!=null && present>0;
    }

    Map<String,Object> metadata(Resource resource,long id){
        Integer present=jdbc.queryForObject("SELECT COUNT(*) FROM information_schema.tables WHERE table_schema=DATABASE() AND table_name='admin_catalog_metadata'",Integer.class);
        if(present==null)throw new AdminFailure(503,"ADMIN_DATA_UNAVAILABLE");
        if(present==0)return Map.of();
        var rows=jdbc.queryForList("SELECT CAST(metadata_json AS CHAR) AS payload FROM admin_catalog_metadata WHERE resource_type=? AND resource_id=?",resource.path(),id);
        if(rows.isEmpty())return Map.of();
        Object rawPayload=rows.getFirst().get("payload");
        if(rawPayload==null)return Map.of();
        String jsonText=rawPayload instanceof byte[] bytes ? new String(bytes,java.nio.charset.StandardCharsets.UTF_8) : rawPayload.toString();
        if(jsonText.isBlank())return Map.of();
        @SuppressWarnings("unchecked") Map<String,Object>value=mapper.readValue(jsonText,Map.class);
        return value==null?Map.of():value;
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
