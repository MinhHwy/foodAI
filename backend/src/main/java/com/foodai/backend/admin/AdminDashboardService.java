package com.foodai.backend.admin;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** Operational aggregates only; no profile, goals, allergy or diary reads. */
@Service
public class AdminDashboardService {
    public record Point(LocalDate date, long usersCreated, long recognitions, long success, long failure, long pending) {}
    public record Trends(String timezone, LocalDate from, LocalDate to, Instant asOf, List<Point> points) {
        public Trends { points = List.copyOf(points); }
    }
    private final JdbcTemplate jdbc;
    private final Clock clock;
    private final String operationalOffset;
    private final org.springframework.beans.factory.ObjectProvider<com.foodai.backend.recommendation.RecommendationCatalog> catalogs;
    private final com.foodai.backend.recommendation.DataAlgorithmPriceSource prices;
    private final String priceRegion;
    private final org.springframework.beans.factory.ObjectProvider<com.foodai.backend.recommendation.HitlCookHomeService> hitlCookHome;

    @Autowired
    public AdminDashboardService(JdbcTemplate jdbc,
            @org.springframework.beans.factory.annotation.Value("${foodai.admin.operational-source-offset:}") String offset,
            org.springframework.beans.factory.ObjectProvider<com.foodai.backend.recommendation.RecommendationCatalog> catalogs,
            com.foodai.backend.recommendation.DataAlgorithmPriceSource prices,
            @org.springframework.beans.factory.annotation.Value("${foodai.admin.price-region:}") String region,
            org.springframework.beans.factory.ObjectProvider<com.foodai.backend.recommendation.HitlCookHomeService> hitlCookHome) {
        this(jdbc,Clock.systemUTC(),offset,catalogs,prices,region,hitlCookHome);
    }
    AdminDashboardService(JdbcTemplate jdbc, Clock clock) { this(jdbc,clock,"+00:00",null,null,"",null); }
    AdminDashboardService(JdbcTemplate jdbc,Clock clock,String offset,
            org.springframework.beans.factory.ObjectProvider<com.foodai.backend.recommendation.RecommendationCatalog> catalogs,
            com.foodai.backend.recommendation.DataAlgorithmPriceSource prices,String region) {
        this(jdbc,clock,offset,catalogs,prices,region,null);
    }
    AdminDashboardService(JdbcTemplate jdbc,Clock clock,String offset,
            org.springframework.beans.factory.ObjectProvider<com.foodai.backend.recommendation.RecommendationCatalog> catalogs,
            com.foodai.backend.recommendation.DataAlgorithmPriceSource prices,String region,
            org.springframework.beans.factory.ObjectProvider<com.foodai.backend.recommendation.HitlCookHomeService> hitlCookHome) {
        this.jdbc=jdbc;this.clock=clock;this.operationalOffset=offset;this.catalogs=catalogs;this.prices=prices;this.priceRegion=region;this.hitlCookHome=hitlCookHome;
    }

    public record Counts(long users,long recognitions,long recognitionSuccess,long recognitionFailure,long recognitionPending,
                         long foods,long recipes,long ingredients) {}
    public record Coverage(long eligible,long total,long missing,String scope,String region,Instant evaluatedAt) {}
    public record Summary(Instant asOf,Counts counts,Coverage nutritionCoverage,Coverage priceCoverage,List<String>notices) {}
    public record HitlOverview(
            Instant asOf,
            long usersTotal,
            long usersActive,
            long usersSuspended,
            long adminUsersActive,
            long baseFoods,
            long modelClassMappings,
            long variantsTotal,
            long variantsAvailable,
            long variantsVerified,
            long variantsEstimated,
            long variantsPending,
            long variantsOther,
            long portionsTotal,
            long cookHomeRecipes,
            long ingredientReferencePrices,
            long recognitionSessionsTotal,
            long recognitionFeedbackTotal,
            long auditLogsTotal,
            boolean writeCapabilityEnabled,
            List<String> notices) {}

    @Transactional(readOnly=true,isolation=Isolation.REPEATABLE_READ)
    public Summary summary() {
        Instant now=clock.instant();
        var catalog=catalogs==null?null:catalogs.getIfAvailable();
        if(catalog!=null && hasTable("recipes") && hasTable("ingredients")){
            return legacyData02Summary(now,catalog);
        }
        return hitlSummary(now);
    }

    private Summary legacyData02Summary(Instant now,com.foodai.backend.recommendation.RecommendationCatalog catalog) {
        var row=jdbc.queryForMap("SELECT (SELECT COUNT(*) FROM users) AS users, "
                +"(SELECT COUNT(*) FROM recognition_sessions) AS recognitions, "
                +"(SELECT COUNT(*) FROM recognition_sessions WHERE status='COMPLETED') AS success, "
                +"(SELECT COUNT(*) FROM recognition_sessions WHERE status IN ('REJECTED','FAILED')) AS failure, "
                +"(SELECT COUNT(*) FROM recognition_sessions WHERE status IN ('UPLOADED','PROCESSING')) AS pending, "
                +"(SELECT COUNT(*) FROM foods) AS foods,(SELECT COUNT(*) FROM recipes) AS recipes, "
                +"(SELECT COUNT(*) FROM ingredients) AS ingredients,(SELECT COUNT(*) FROM recipes WHERE status='PUBLISHED') AS published");
        Counts counts=new Counts(count(row,"users"),count(row,"recognitions"),count(row,"success"),count(row,"failure"),count(row,"pending"),
                count(row,"foods"),count(row,"recipes"),count(row,"ingredients"));
        if(counts.recognitions()!=counts.recognitionSuccess()+counts.recognitionFailure()+counts.recognitionPending())
            throw new AdminFailure(503,"ADMIN_DATA_UNAVAILABLE");
        String region=priceRegion==null||priceRegion.isBlank()?null:priceRegion.strip();
        var snapshot=catalog.load(region,com.foodai.backend.recommendation.RecommendationContract.PricingMode.PRICE_AWARE_V1,now);
        if(snapshot.truncated())throw new AdminFailure(503,"ADMIN_DATA_UNAVAILABLE");
        var priceSnapshot=prices==null?com.foodai.backend.recommendation.DataAlgorithmPriceSource.Snapshot.unavailable():prices.load(snapshot.candidates(),region,now,false);
        long nutritionReady=0,priceReady=0,total=count(row,"published");
        for(var candidate:snapshot.candidates()){
            var inputs=candidate.recipe().ingredients().stream().map(line->{var d=candidate.ingredients().get(line.ingredientKey());
                if(d==null)throw new AdminFailure(503,"ADMIN_DATA_UNAVAILABLE");
                return new com.foodai.backend.datafoundation.RecipeCalculator.Input(line.quantity(),line.unit(),d.ingredient().state(),com.foodai.backend.recommendation.DataAlgorithmConversions.forIngredient(line.ingredientKey(),line.unit()),d.nutrition(),null);}).toList();
            var calculated=new com.foodai.backend.datafoundation.RecipeCalculator().calculate(inputs,candidate.recipe().servings(),region==null?"VN":region,now,java.time.Duration.ofDays(7));
            var n=com.foodai.backend.recommendation.DataAlgorithmMetadata.nutrition(candidate,calculated,1);
            if(n.status().equals("COMPLETE"))nutritionReady++;
            var cost=com.foodai.backend.recommendation.DataAlgorithmMetadata.costs(candidate,1,region,now,priceSnapshot.quotes(),Map.of(),priceSnapshot.catalogVersion()).consumption();
            if(region!=null&&cost.status()==com.foodai.backend.recommendation.DataAlgorithmAssessment.Coverage.COMPLETE
                    &&cost.verificationStatus()==com.foodai.backend.recommendation.DataAlgorithmAssessment.Verification.VERIFIED)priceReady++;
        }
        if(nutritionReady>total||priceReady>total)throw new AdminFailure(503,"ADMIN_DATA_UNAVAILABLE");
        return new Summary(now,counts,new Coverage(nutritionReady,total,total-nutritionReady,"PUBLISHED_RECIPES",null,now),
                new Coverage(priceReady,total,total-priceReady,"PUBLISHED_RECIPES_CONSUMPTION",region,now),
                region==null?List.of("PRICE_REGION_NOT_CONFIGURED"):priceSnapshot.catalogVersion()==null?List.of("PRICE_CATALOG_UNAVAILABLE"):List.of());
    }

    private Summary hitlSummary(Instant now) {
        var row=jdbc.queryForMap("SELECT (SELECT COUNT(*) FROM users) AS users, "
                +"(SELECT COUNT(*) FROM recognition_sessions) AS recognitions, "
                +"(SELECT COUNT(*) FROM recognition_sessions WHERE status='COMPLETED') AS success, "
                +"(SELECT COUNT(*) FROM recognition_sessions WHERE status IN ('REJECTED','FAILED')) AS failure, "
                +"(SELECT COUNT(*) FROM recognition_sessions WHERE status IN ('UPLOADED','PROCESSING')) AS pending, "
                +"(SELECT COUNT(*) FROM foods) AS foods, "
                +"(SELECT COUNT(*) FROM food_variants) AS variantsTotal, "
                +"(SELECT COUNT(*) FROM food_variants WHERE nutrition_status='AVAILABLE') AS variantsAvailable");
        var cookService=hitlCookHome==null?null:hitlCookHome.getIfAvailable();
        long recipeCount=0, ingredientPriceCount=0, totalRecipeLines=0, pricedRecipeLines=0;
        String region=priceRegion==null||priceRegion.isBlank()?"DN_PILOT":priceRegion.strip();
        if(cookService!=null){
            var cat=cookService.catalog();
            recipeCount=cat.homeCookedRecipesCount();
            ingredientPriceCount=cookService.adminIngredientPriceCount();
            region=cat.priceRegionDefault();
            for(var r:cat.recipes()){
                totalRecipeLines+=r.ingredientCount();
                pricedRecipeLines+=r.pricedIngredientCount();
            }
        }
        Counts counts=new Counts(count(row,"users"),count(row,"recognitions"),count(row,"success"),count(row,"failure"),count(row,"pending"),
                count(row,"foods"),recipeCount,ingredientPriceCount);
        if(counts.recognitions()!=counts.recognitionSuccess()+counts.recognitionFailure()+counts.recognitionPending())
            throw new AdminFailure(503,"ADMIN_DATA_UNAVAILABLE");
        long variantsTotal=count(row,"variantsTotal");
        long variantsAvailable=count(row,"variantsAvailable");
        if(variantsAvailable>variantsTotal)throw new AdminFailure(503,"ADMIN_DATA_UNAVAILABLE");
        List<String> notices=new ArrayList<>();
        notices.add("HITL_CATALOG_ACTIVE");
        if(!hasAdminMutationTables())notices.add("ADMIN_MUTATIONS_READ_ONLY_UNTIL_MIGRATION");
        return new Summary(
                now,
                counts,
                new Coverage(variantsAvailable,variantsTotal,variantsTotal-variantsAvailable,"HITL_FOOD_VARIANTS",null,now),
                new Coverage(pricedRecipeLines,totalRecipeLines,Math.max(0,totalRecipeLines-pricedRecipeLines),"COOK_HOME_INGREDIENT_LINES",region,now),
                List.copyOf(notices));
    }

    @Transactional(readOnly=true,isolation=Isolation.REPEATABLE_READ)
    public HitlOverview hitlOverview() {
        Instant now=clock.instant();
        var row=jdbc.queryForMap("SELECT "
                +"(SELECT COUNT(*) FROM users) AS usersTotal, "
                +"(SELECT COUNT(*) FROM users WHERE account_status='ACTIVE') AS usersActive, "
                +"(SELECT COUNT(*) FROM users WHERE account_status='SUSPENDED') AS usersSuspended, "
                +"(SELECT COUNT(*) FROM users WHERE role='ADMIN' AND account_status='ACTIVE') AS adminUsersActive, "
                +"(SELECT COUNT(*) FROM foods) AS baseFoods, "
                +"(SELECT COUNT(*) FROM model_food_classes) AS modelClassMappings, "
                +"(SELECT COUNT(*) FROM food_variants) AS variantsTotal, "
                +"(SELECT COUNT(*) FROM food_variants WHERE nutrition_status='AVAILABLE') AS variantsAvailable, "
                +"(SELECT COUNT(*) FROM food_variants WHERE nutrition_status='AVAILABLE' AND data_quality='VERIFIED') AS variantsVerified, "
                +"(SELECT COUNT(*) FROM food_variants WHERE nutrition_status='AVAILABLE' AND data_quality<>'VERIFIED') AS variantsEstimated, "
                +"(SELECT COUNT(*) FROM food_variants WHERE nutrition_status='PENDING') AS variantsPending, "
                +"(SELECT COUNT(*) FROM food_variants WHERE is_other=1) AS variantsOther, "
                +"(SELECT COUNT(*) FROM food_portions) AS portionsTotal, "
                +"(SELECT COUNT(*) FROM recognition_sessions) AS recognitionSessionsTotal, "
                +"(SELECT COUNT(*) FROM recognition_feedback) AS recognitionFeedbackTotal, "
                +"(SELECT COUNT(*) FROM audit_logs) AS auditLogsTotal");
        var cookService=hitlCookHome==null?null:hitlCookHome.getIfAvailable();
        long cookRecipes=cookService==null?0:cookService.catalog().homeCookedRecipesCount();
        long ingredientPrices=cookService==null?0:cookService.adminIngredientPriceCount();
        boolean writeReady=hasAdminMutationTables();
        List<String> notices=new ArrayList<>();
        notices.add("HITL_ARCHITECTURE_FROZEN");
        if(!writeReady)notices.add("ADMIN_MUTATIONS_READ_ONLY_UNTIL_MIGRATION");
        return new HitlOverview(
                now,
                count(row,"usersTotal"),
                count(row,"usersActive"),
                count(row,"usersSuspended"),
                count(row,"adminUsersActive"),
                count(row,"baseFoods"),
                count(row,"modelClassMappings"),
                count(row,"variantsTotal"),
                count(row,"variantsAvailable"),
                count(row,"variantsVerified"),
                count(row,"variantsEstimated"),
                count(row,"variantsPending"),
                count(row,"variantsOther"),
                count(row,"portionsTotal"),
                cookRecipes,
                ingredientPrices,
                count(row,"recognitionSessionsTotal"),
                count(row,"recognitionFeedbackTotal"),
                count(row,"auditLogsTotal"),
                writeReady,
                List.copyOf(notices));
    }

    private boolean hasTable(String tableName) {
        Integer present=jdbc.queryForObject(
                "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema=DATABASE() AND table_name=?",
                Integer.class, tableName);
        return present!=null && present>0;
    }

    private boolean hasAdminMutationTables() {
        Integer present=jdbc.queryForObject(
                "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema=DATABASE() AND table_name IN ('admin_request_receipts','admin_catalog_metadata','admin_catalog_metadata_history')",
                Integer.class);
        return present!=null && present==3;
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Trends trends(int days) {
        if (days < 1 || days > 90) throw new AdminFailure(400, "INVALID_ADMIN_REQUEST");
        Instant now = clock.instant();
        LocalDate today = now.atOffset(ZoneOffset.UTC).toLocalDate();
        LocalDate first = today.minusDays(days - 1L);
        // DATETIME defaults do not prove a UTC writer/session. Require the verified
        // fixed source offset instead of guessing from the JVM or JDBC timezone.
        ZoneOffset source;
        try {
            if(operationalOffset==null||operationalOffset.isBlank())throw new java.time.DateTimeException("Unverified operational timestamp offset");
            source=ZoneOffset.of(operationalOffset);
        } catch(java.time.DateTimeException unverified) { throw new AdminFailure(503,"ADMIN_DATA_UNAVAILABLE"); }
        String sourceSql=source.getTotalSeconds()==0?"+00:00":source.getId();
        var format=java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS");
        String start=first.atStartOfDay().toInstant(ZoneOffset.UTC).atOffset(source).format(format);
        String end=now.atOffset(source).format(format);
        List<Map<String, Object>> users = jdbc.queryForList(
                "SELECT DATE(CONVERT_TZ(created_at,?,'+00:00')) AS day, COUNT(*) AS users_created FROM users "
                + "WHERE created_at >= ? AND created_at <= ? GROUP BY day",sourceSql,start,end);
        List<Map<String, Object>> sessions = jdbc.queryForList(
                "SELECT DATE(CONVERT_TZ(created_at,?,'+00:00')) AS day, COUNT(*) AS recognitions, "
                + "SUM(CASE WHEN status='COMPLETED' THEN 1 ELSE 0 END) AS success, "
                + "SUM(CASE WHEN status IN ('REJECTED','FAILED') THEN 1 ELSE 0 END) AS failure, "
                + "SUM(CASE WHEN status IN ('UPLOADED','PROCESSING') THEN 1 ELSE 0 END) AS pending "
                + "FROM recognition_sessions WHERE created_at >= ? AND created_at <= ? GROUP BY day",sourceSql,start,end);
        Map<LocalDate, Map<String, Object>> userDays = index(users);
        Map<LocalDate, Map<String, Object>> sessionDays = index(sessions);
        List<Point> points = new ArrayList<>();
        for (LocalDate date = first; !date.isAfter(today); date = date.plusDays(1)) {
            Map<String, Object> user = userDays.get(date), session = sessionDays.get(date);
            long total = count(session, "recognitions"), success = count(session, "success");
            long failure = count(session, "failure"), pending = count(session, "pending");
            if (total != Math.addExact(Math.addExact(success, failure), pending))
                throw new AdminFailure(503, "ADMIN_DATA_UNAVAILABLE");
            points.add(new Point(date, count(user, "users_created"), total, success, failure, pending));
        }
        return new Trends("UTC", first, today, now, points);
    }

    private static Map<LocalDate, Map<String, Object>> index(List<Map<String, Object>> rows) {
        Map<LocalDate, Map<String, Object>> result = new HashMap<>();
        for (var row : rows) {
            Object value = row.get("day");
            LocalDate date = value instanceof java.sql.Date d ? d.toLocalDate()
                    : value instanceof LocalDate d ? d : LocalDate.parse(String.valueOf(value));
            if (result.put(date, row) != null) throw new AdminFailure(503, "ADMIN_DATA_UNAVAILABLE");
        }
        return result;
    }
    private static long count(Map<String, Object> row, String key) {
        // Missing day is zero activity; missing SQL column or malformed count is not.
        if (row == null) return 0;
        Object value = row.get(key);
        if (!(value instanceof Number number)) throw new AdminFailure(503, "ADMIN_DATA_UNAVAILABLE");
        long result;
        try { result = new java.math.BigDecimal(number.toString()).longValueExact(); }
        catch (ArithmeticException | NumberFormatException invalid) { throw new AdminFailure(503, "ADMIN_DATA_UNAVAILABLE"); }
        if (result < 0) throw new AdminFailure(503, "ADMIN_DATA_UNAVAILABLE");
        return result;
    }
}
