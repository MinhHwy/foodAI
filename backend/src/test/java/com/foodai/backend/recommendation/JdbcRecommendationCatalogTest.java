package com.foodai.backend.recommendation;

import java.math.BigDecimal;
import java.sql.*;
import java.time.*;
import java.util.*;
import java.util.stream.Stream;
import org.junit.jupiter.api.*;
import org.springframework.jdbc.UncategorizedSQLException;
import org.springframework.jdbc.core.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import com.foodai.backend.datafoundation.DataModel.Provenance;

/** SELECT result doubles only; no database, provider or process-wide timezone mutation. */
class JdbcRecommendationCatalogTest {
    @Test void catalogGrowthKeepsAuthoredAndYoloRecipesAccessible() {
        for(int size:List.of(50,75,125)) {
            var f=new Fixture("UTC");f.headerCount=size;
            var result=new JdbcRecommendationCatalog(f).load("QA");
            assertEquals(size,result.candidates().size());
            assertEquals(size,result.candidates().getLast().id());
            assertFalse(result.truncated());
            assertTrue(result.candidates().subList(0,30).stream().allMatch(c->c.id()<=30));
            assertEquals(20,result.candidates().stream().filter(c->c.id()>30&&c.id()<=50).count());
        }
    }
    @Test void directDishLookupBindsBothIdentitiesAndKeepsPublicationChecks() {
        var f=new Fixture("UTC");f.header.put("id",999L);f.header.put("food_id",32L);
        var result=new JdbcRecommendationCatalog(f).loadDish("QA",LEGACY,32L,999L);
        assertEquals(999L,result.candidates().getFirst().id());
        String selector=f.sql.stream().filter(s->s.startsWith("SELECT r.id FROM recipes")).findFirst().orElseThrow();
        assertTrue(selector.contains("r.id=? AND r.food_id=?"));
        assertTrue(selector.contains("r.status='PUBLISHED' AND r.permission_verified=1"));
        assertTrue(selector.contains("f.catalog_status='PUBLISHED'"));
        assertTrue(f.parameters.contains(List.of(999L,32L)));
    }
    @Test void adminPendingOrUnpromotedPricesAreExcludedBeforeNewestQuoteSelection(){
        var f=new Fixture("UTC");f.adminMetadataCount=1;f.load();
        String sql=f.sql.stream().filter(s->s.contains("FROM recipe_ingredients ri")).findFirst().orElseThrow();
        assertTrue(sql.contains("am.resource_type='prices'"));assertTrue(sql.contains("$.runtimePromoted"));
        assertTrue(sql.indexOf("$.runtimePromoted")<sql.indexOf("ORDER BY px.observed_at"));
    }
    @Test void cookSelectedRecipeBeyondFirstThirtyUsesBoundParameters(){
        var f=new Fixture("UTC");f.header.put("id",999L);
        var selected=new JdbcRecommendationCatalog(f).loadSelectedRecipes("QA",LEGACY,List.of(999L));
        assertEquals(999L,selected.candidates().getFirst().id());
        assertTrue(f.sql.stream().anyMatch(sql->sql.contains("r.id IN (?)")));
        assertTrue(f.parameters.stream().anyMatch(args->args.equals(List.of(999L))));
        assertThrows(IllegalArgumentException.class,()->new JdbcRecommendationCatalog(f).loadSelectedRecipes("QA",LEGACY,List.of(999L,999L)));
    }
    @Test void rh1ScopedHydrationNeverDefaultsMissingBasisBoundsOrConditions()throws Exception{
        for(String fault:List.of("cost_basis","amount_upper","price_conditions","legacy_basis")){
            var f=new Fixture("UTC");f.metadataCount=4;f.chainMetadataCount=5;
            var registry=ChainPricingServiceTest.registry();
            var scope=new com.foodai.backend.datafoundation.ChainPriceCatalog.Scope("CHAIN_REFERENCE","DN_PILOT","RETAIL","CHAIN_PUBLICATION",null,"https://example.invalid/qa","b".repeat(64),"QA_ONLY","UNVERIFIED","NOT_ASSERTED");
            f.line.putAll(Map.of("cost_basis","PURCHASE_MASS_ESTIMATE","amount_upper",new BigDecimal("10000"),"price_conditions","REGULAR_RETAIL","chain_id","qa-a","chain_registry_sha256",registry.hash(),"price_channel","RETAIL","source_policy_sha256","c".repeat(64),"price_scope",new tools.jackson.databind.ObjectMapper().writeValueAsString(scope),"region_code","DN_PILOT"));
            f.line.put(fault.equals("legacy_basis")?"cost_basis":fault,fault.equals("legacy_basis")?"LEGACY_UNSPECIFIED":null);
            try(var schema=mockStatic(com.foodai.backend.datafoundation.PriceBatchImporter.class)){
                var data=new JdbcRecommendationCatalog(f).loadChain("DN_PILOT","RETAIL","qa-a",registry,LEGACY,List.of(1L)).candidates().getFirst().ingredients().get("qa-mushroom");
                assertNull(data.quote(),"scoped hydration fault="+fault);assertNull(data.price());
            }
        }
    }
    @Test void rh1ScopedSelectorRejectsNullableTypedRowsBeforeNewestLimit()throws Exception{
        var f=new Fixture("UTC");f.metadataCount=4;f.chainMetadataCount=5;
        try(var schema=mockStatic(com.foodai.backend.datafoundation.PriceBatchImporter.class)){
            new JdbcRecommendationCatalog(f).loadChain("DN_PILOT","RETAIL","qa-a",ChainPricingServiceTest.registry(),LEGACY,List.of(1L));
        }
        String sql=f.sql.stream().filter(s->s.contains("FROM recipe_ingredients ri")).findFirst().orElseThrow();
        for(String predicate:List.of("px.cost_basis IN ('PURCHASE_MASS_ESTIMATE','EDIBLE_MASS_REFERENCE')","px.amount_upper IS NOT NULL","px.price_conditions IS NOT NULL")){
            assertTrue(sql.contains(predicate),predicate);assertTrue(sql.indexOf(predicate)<sql.indexOf("ORDER BY px.observed_at DESC"));
        }
    }
    @Test void fc01SelectorBindsCanonicalScopeAndHydratesOneRepeatableSnapshot()throws Exception{
        var f=new Fixture("UTC");f.metadataCount=4;f.chainMetadataCount=5;
        var registry=new com.foodai.backend.datafoundation.ChainPriceCatalog.Registry("a".repeat(64),"QA_ONLY",LEGACY,Map.of("qa-chain",new com.foodai.backend.datafoundation.ChainPriceCatalog.Chain("qa-chain","QA ONLY")));
        var scope=new com.foodai.backend.datafoundation.ChainPriceCatalog.Scope("CHAIN_REFERENCE","DN_PILOT","RETAIL","CHAIN_PUBLICATION",null,"https://example.invalid/qa","b".repeat(64),"QA_ONLY","UNVERIFIED","NOT_ASSERTED");
        f.line.putAll(Map.of("cost_basis","PURCHASE_MASS_ESTIMATE","amount_upper",new BigDecimal("10000"),"price_conditions","REGULAR_RETAIL","chain_id","qa-chain","chain_registry_sha256",registry.hash(),"price_channel","RETAIL","source_policy_sha256","c".repeat(64),"price_scope",new tools.jackson.databind.ObjectMapper().writeValueAsString(scope),"region_code","DN_PILOT"));
        try(var schema=mockStatic(com.foodai.backend.datafoundation.PriceBatchImporter.class)){
            var result=new JdbcRecommendationCatalog(f).loadChain("DN_PILOT","RETAIL","qa-chain",registry,LEGACY,List.of(1L));
            assertEquals("qa-chain",result.candidates().getFirst().ingredients().get("qa-mushroom").quote().chain().chain().id());
            String sql=f.sql.stream().filter(s->s.contains("FROM recipe_ingredients ri")).findFirst().orElseThrow();
            assertTrue(sql.contains("px.chain_id=?")&&sql.contains("px.chain_registry_sha256=?")&&sql.contains("px.price_channel=?"));
            assertFalse(sql.contains("qa-chain"));assertTrue(f.parameters.stream().anyMatch(a->a.containsAll(List.of("qa-chain",registry.hash(),"DN_PILOT","RETAIL"))));
            schema.verify(()->com.foodai.backend.datafoundation.PriceBatchImporter.verifyChainSchema(f));
            var method=JdbcRecommendationCatalog.class.getMethod("loadChains",String.class,String.class,List.class,com.foodai.backend.datafoundation.ChainPriceCatalog.Registry.class,Instant.class,List.class);
            assertEquals(org.springframework.transaction.annotation.Isolation.REPEATABLE_READ,method.getAnnotation(org.springframework.transaction.annotation.Transactional.class).isolation());
        }
    }
    @Test void fc01RowsNeverBecomeUnscopedLegacyPricesAndPartialSchemaFailsClosed(){
        var f=new Fixture("UTC");f.metadataCount=4;f.chainMetadataCount=5;
        new JdbcRecommendationCatalog(f).load("QA",RecommendationContract.PricingMode.PRICE_AWARE_V1,LEGACY);
        assertTrue(f.sql.stream().anyMatch(s->s.contains("px.chain_id IS NULL")&&s.contains("px.source_policy_sha256 IS NULL")));
        f.chainMetadataCount=3;assertThrows(IllegalStateException.class,()->new JdbcRecommendationCatalog(f).load("QA"));
    }
    @Test void data08TypedExpiryAndBoundsKeepUtcAndLegacyProjectionSafe(){
        var f=new Fixture("Asia/Ho_Chi_Minh");f.metadataCount=4;
        f.line.put("cost_basis","PURCHASE_MASS_ESTIMATE");f.line.put("amount_upper",new BigDecimal("20000"));
        f.line.put("price_conditions","UNCONDITIONAL_PROMOTION");f.line.put("valid_until",LocalDateTime.ofInstant(LEGACY.plusSeconds(60),ZoneOffset.UTC));
        var result=new JdbcRecommendationCatalog(f).load("QA",RecommendationContract.PricingMode.PRICE_AWARE_V1,LEGACY.plusSeconds(1));
        var data=result.candidates().getFirst().ingredients().get("qa-mushroom");
        assertNull(data.price());assertNotNull(data.quote());assertEquals(new BigDecimal("20000"),data.quote().upper());assertEquals(LEGACY.plusSeconds(60),data.quote().validUntil());
        assertEquals("UNCONDITIONAL_PROMOTION",data.quote().conditions());assertEquals(LEGACY,data.quote().observedAt());
        assertTrue(f.sql.stream().anyMatch(sql->sql.contains("px.valid_until>?")&&sql.contains("px.observed_at>=?")&&sql.contains("px.price_conditions='UNCONDITIONAL_PROMOTION'")));
    }
    @Test void rec04MetadataIsReadWithOneInstantAndLegacyExcludesPurchaseRows(){
        var f=new Fixture("UTC");f.metadataCount=4;
        f.line.put("cost_basis","PURCHASE_MASS_ESTIMATE");f.line.put("amount_upper",new BigDecimal("20000"));f.line.put("price_conditions","REGULAR_RETAIL");
        var result=new JdbcRecommendationCatalog(f).load("QA",RecommendationContract.PricingMode.PRICE_AWARE_V1,LEGACY.plusSeconds(1));
        var data=result.candidates().getFirst().ingredients().get("qa-mushroom");assertNotNull(data.quote());assertNull(data.price());
        assertEquals(RecommendationPricing.Basis.PURCHASE_MASS_ESTIMATE,data.quote().basis());
        String sql=f.sql.stream().filter(x->x.contains("FROM recipe_ingredients ri")).findFirst().orElseThrow();
        assertTrue(sql.contains("px.valid_until>?")&&sql.contains("px.observed_at<=?")&&sql.contains("ORDER BY px.observed_at DESC"));
        f.sql.clear();new JdbcRecommendationCatalog(f).load("QA",RecommendationContract.PricingMode.LEGACY_SCALAR,LEGACY.plusSeconds(1));
        assertTrue(f.sql.stream().anyMatch(x->x.contains("px.amount_upper=px.amount")&&x.contains("EDIBLE_MASS_REFERENCE")));
    }
    @Test void rec04PartialOrMissingSchemaNeverPretendsConfigured(){
        var f=new Fixture("UTC");f.metadataCount=2;
        assertThrows(IllegalStateException.class,()->new JdbcRecommendationCatalog(f).load("QA"));
        f.metadataCount=0;
        assertEquals(503,assertThrows(RecommendationController.Failure.class,()->new JdbcRecommendationCatalog(f).load("QA",RecommendationContract.PricingMode.PRICE_AWARE_V1,LEGACY)).status);
    }
    static final Instant RETRIEVED=Instant.parse("2026-11-26T10:44:50.286Z");
    static final Instant UPDATED=Instant.parse("2026-10-01T00:00:00.123Z");
    static final Instant LEGACY=Instant.parse("2026-11-16T15:53:38.016Z");

    @Test void data08PriceTimestampsRetainUtcWithoutChangingOtherSourceConventions() {
        var fixture=new Fixture("Asia/Ho_Chi_Minh");fixture.line.put("p_source_updated_at",LocalDateTime.ofInstant(UPDATED,ZoneOffset.UTC));
        var price=fixture.load().ingredients().get("qa-mushroom").price();
        assertEquals(LEGACY,price.observedAt());assertEquals(LEGACY,price.provenance().retrievedAt());assertEquals(UPDATED,price.provenance().updatedAt());
        assertTrue(fixture.reads.contains("observed_at:UTC"));assertTrue(fixture.reads.contains("p_source_updated_at:UTC"));assertTrue(fixture.reads.contains("p_retrieved_at:UTC"));
    }

    static Fixture reviewedIngredient(String zone) {
        var fixture=new Fixture(zone);
        fixture.line.putAll(Map.of("i_source_name","FoodAI Owner-reviewed USDA reference definition",
                "i_license_code","OWNER_AUTHORIZED_REFERENCE_DEFINITION",
                "i_source_record_id","qa-mushroom:169251",
                "i_source_url","https://fdc.nal.usda.gov/food-details/169251",
                "i_retrieved_at",LocalDateTime.ofInstant(RETRIEVED,fixture.writerZone),
                "i_source_updated_at",LocalDateTime.ofInstant(UPDATED,fixture.writerZone)));
        return fixture;
    }
    @TestFactory Stream<DynamicTest> reviewedIngredientUsesWriterCalendar() {
        return Stream.of("Asia/Ho_Chi_Minh","America/New_York","UTC").map(zone->DynamicTest.dynamicTest(zone,()->{
            var source=reviewedIngredient(zone).load().ingredients().get("qa-mushroom").ingredient().provenance();
            assertEquals(RETRIEVED,source.retrievedAt());assertEquals(UPDATED,source.updatedAt());
        }));
    }
    @Test void reviewedIngredientPreservesNullUpdatedTimestamp() {
        var fixture=reviewedIngredient("Asia/Ho_Chi_Minh");fixture.line.put("i_source_updated_at",null);
        var source=fixture.load().ingredients().get("qa-mushroom").ingredient().provenance();
        assertNull(source.updatedAt());assertEquals(RETRIEVED,source.retrievedAt());
    }
    @Test void reviewedIngredientReadFailurePropagates() {
        var fixture=reviewedIngredient("Asia/Ho_Chi_Minh");fixture.failDefaultIngredientRead=true;
        assertThrows(UncategorizedSQLException.class,fixture::load);
    }
    @TestFactory Stream<DynamicTest> inconsistentReviewedIdentityFailsClosed() {
        return Map.of("i_source_name","wrong source","i_license_code","wrong license",
                "i_source_record_id","other-key:169251","i_source_url","https://example.invalid/169251",
                "i_permission_verified",false).entrySet().stream().map(entry->DynamicTest.dynamicTest(entry.getKey(),()->{
            var fixture=reviewedIngredient("Asia/Ho_Chi_Minh");fixture.line.put(entry.getKey(),entry.getValue());
            assertTrue(new JdbcRecommendationCatalog(fixture).load("QA").candidates().isEmpty());
        }));
    }

    @TestFactory Stream<DynamicTest> nutritionRetrievalRoundTripsWriterInstantThroughDefaultJdbcCalendar() {
        return Stream.of("Asia/Ho_Chi_Minh","America/New_York","UTC").map(zone->DynamicTest.dynamicTest(zone,()->{
            var fixture=new Fixture(zone);var nutrition=fixture.load().ingredients().get("qa-mushroom").nutrition();
            assertNotNull(nutrition);
            assertEquals(RETRIEVED,nutrition.provenance().retrievedAt());
            assertEquals(UPDATED,nutrition.provenance().updatedAt());
        }));
    }
    @Test void legacyRecipeIngredientAndPriceProvenanceRetainUtcCalendarInterpretation() {
        var fixture=new Fixture("Asia/Ho_Chi_Minh");var candidate=fixture.load();
        assertEquals(LEGACY,candidate.recipe().provenance().retrievedAt());
        var ingredient=candidate.ingredients().get("qa-mushroom");
        assertEquals(LEGACY,ingredient.ingredient().provenance().retrievedAt());
        assertEquals(LEGACY,ingredient.price().provenance().retrievedAt());
        assertEquals(LEGACY,ingredient.price().observedAt());
        for(String field:List.of("r_retrieved_at","i_retrieved_at","p_retrieved_at","observed_at"))
            assertTrue(fixture.reads.contains(field+":UTC"),field);
    }
    @Test void nutritionUpdatedAtRemainsNullWithoutDroppingReference() {
        var fixture=new Fixture("Asia/Ho_Chi_Minh");fixture.line.put("n_source_updated_at",null);
        var nutrition=fixture.load().ingredients().get("qa-mushroom").nutrition();
        assertNotNull(nutrition);assertNull(nutrition.provenance().updatedAt());
        assertEquals(RETRIEVED,nutrition.provenance().retrievedAt());
    }
    @Test void exactSourceFieldsQuantitiesAndNutrientsArePreserved() {
        var fixture=new Fixture("Asia/Ho_Chi_Minh");var candidate=fixture.load();
        var nutrition=candidate.ingredients().get("qa-mushroom").nutrition();
        assertEquals(new Provenance("QA nutrition source","169251","https://example.invalid/qa/n","CC0-1.0",true,UPDATED,RETRIEVED),nutrition.provenance());
        assertEquals(new BigDecimal("22.000000"),nutrition.kcal());
        assertEquals(new BigDecimal("3.090000"),nutrition.protein());
        assertEquals(new BigDecimal("0.340000"),nutrition.fat());
        assertNull(nutrition.carbs()); // missing nutrients must never become zero
        assertEquals(new BigDecimal("200.000000"),candidate.recipe().ingredients().getFirst().quantity());
        assertEquals(new BigDecimal("2.0000"),candidate.recipe().servings());
        assertEquals("QA energy method",nutrition.energyMethod());
    }
    @Test void missingNutritionIsNotReplacedByLegacySourceOrZero() {
        var fixture=new Fixture("Asia/Ho_Chi_Minh");fixture.line.put("nutrition_id",null);
        assertNull(fixture.load().ingredients().get("qa-mushroom").nutrition());
        assertTrue(fixture.reads.stream().noneMatch(read->read.startsWith("n_")));
    }
    @Test void nullRetrievedAtDoesNotFallBackToUtcOrInventProvenance() {
        var fixture=new Fixture("Asia/Ho_Chi_Minh");fixture.line.put("n_retrieved_at",null);
        assertNull(fixture.load().ingredients().get("qa-mushroom").nutrition());
    }
    @Test void failedDefaultNutritionReadPropagatesInsteadOfFallingBackToUtc() {
        var fixture=new Fixture("Asia/Ho_Chi_Minh");fixture.failDefaultNutritionRead=true;
        assertThrows(UncategorizedSQLException.class,fixture::load);
    }

    static final class Fixture extends JdbcTemplate {
        final ZoneId writerZone;
        final Map<String,Object> header=new HashMap<>(),line=new HashMap<>();
        final List<String> reads=new ArrayList<>();
        boolean failDefaultNutritionRead,failDefaultIngredientRead;
        int metadataCount=0;
        int headerCount=1;
        int adminMetadataCount=0;
        int chainMetadataCount=0;
        final List<String> sql=new ArrayList<>();
        final List<List<Object>> parameters=new ArrayList<>();
        Fixture(String zone) {
            writerZone=ZoneId.of(zone);
            header.putAll(Map.of("id",1L,"recipe_key","qa-recipe","title","QA recipe; synthetic only","yield_servings",new BigDecimal("2.0000")));
            source(header,"r",LEGACY,ZoneOffset.UTC,"recipe");
            line.putAll(Map.of("ingredient_key","qa-mushroom","name_vi","QA mushroom","food_state","RAW","quantity",new BigDecimal("200.000000"),"unit_code","G","nutrition_id",4L,"price_id",1L));
            source(line,"i",LEGACY,ZoneOffset.UTC,"ingredient");
            source(line,"n",RETRIEVED,writerZone,"nutrition");
            source(line,"p",LEGACY,ZoneOffset.UTC,"price");
            line.put("n_source_record_id","169251");line.put("n_source_updated_at",LocalDateTime.ofInstant(UPDATED,writerZone));
            line.putAll(Map.of("kcal",new BigDecimal("22.000000"),"protein_g",new BigDecimal("3.090000"),"fat_g",new BigDecimal("0.340000"),"nutrition_state","RAW","energy_method","QA energy method"));
            line.putAll(Map.of("amount",new BigDecimal("10000"),"basis_quantity",BigDecimal.ONE,"price_unit","KG","currency_code","VND","region_code","QA","observed_at",LocalDateTime.ofInstant(LEGACY,ZoneOffset.UTC)));
        }
        static void source(Map<String,Object> row,String prefix,Instant instant,ZoneId storageZone,String kind) {
            row.put(prefix+"_source_name","QA "+kind+" source");row.put(prefix+"_source_record_id",kind);
            row.put(prefix+"_source_url","https://example.invalid/qa/"+prefix);row.put(prefix+"_license_code","CC0-1.0");
            row.put(prefix+"_permission_verified",true);row.put(prefix+"_retrieved_at",LocalDateTime.ofInstant(instant,storageZone));
        }
        RecommendationContract.Candidate load() {
            var catalog=new JdbcRecommendationCatalog(this).load("QA");
            assertEquals(1,catalog.candidates().size());assertFalse(catalog.truncated());
            return catalog.candidates().getFirst();
        }
        ResultSet row(Map<String,Object> values) {
            return mock(ResultSet.class,invocation->{
                String method=invocation.getMethod().getName();Object[] args=invocation.getArguments();
                if(args.length==0)throw new AssertionError("Unexpected ResultSet method "+method);
                String field=String.valueOf(args[0]);Object value=values.get(field);
                return switch(method) {
                    case "getTimestamp" -> {
                        ZoneId zone=args.length==1?writerZone:((Calendar)args[1]).getTimeZone().toZoneId();
                        reads.add(field+":"+(args.length==1?"DEFAULT":zone.getId()));
                        if(failDefaultNutritionRead&&args.length==1&&field.startsWith("n_"))throw new SQLException("QA default temporal read failed");
                        if(failDefaultIngredientRead&&args.length==1&&field.startsWith("i_"))throw new SQLException("QA ingredient temporal read failed");
                        yield value==null?null:Timestamp.from(((LocalDateTime)value).atZone(zone).toInstant());
                    }
                    case "getString" -> value==null?null:value.toString();
                    case "getLong" -> value==null?0L:((Number)value).longValue();
                    case "getBoolean" -> Boolean.TRUE.equals(value);
                    case "getBigDecimal","getObject" -> value;
                    default -> throw new AssertionError("Unexpected ResultSet method "+method);
                };
            });
        }
        @Override public <T> T execute(ConnectionCallback<T> action) {
            try {
                var connection=mock(Connection.class);var metadata=mock(DatabaseMetaData.class);var statement=mock(Statement.class);var result=mock(ResultSet.class);
                when(connection.getMetaData()).thenReturn(metadata);when(metadata.getURL()).thenReturn("jdbc:mysql://127.0.0.1:3306/foodai_staging");
                when(connection.createStatement()).thenReturn(statement);when(statement.executeQuery("SELECT DATABASE()")).thenReturn(result);
                when(result.next()).thenReturn(true,false);when(result.getString(1)).thenReturn("foodai_staging");
                when(statement.executeQuery(org.mockito.ArgumentMatchers.startsWith("SELECT COUNT(*) FROM information_schema.tables"))).thenAnswer(a->{var admin=mock(ResultSet.class);when(admin.next()).thenReturn(true,false);when(admin.getInt(1)).thenReturn(adminMetadataCount);return admin;});
                var columns=mock(ResultSet.class);when(columns.next()).thenReturn(true,false);when(columns.getInt(1)).thenReturn(metadataCount);
                when(statement.executeQuery(org.mockito.ArgumentMatchers.startsWith("SELECT COUNT(*) FROM information_schema.columns"))).thenReturn(columns);
                when(statement.executeQuery(org.mockito.ArgumentMatchers.argThat(sql->sql!=null&&sql.contains("column_name IN ('chain_id'")))).thenAnswer(a->{var chain=mock(ResultSet.class);when(chain.next()).thenReturn(true,false);when(chain.getInt(1)).thenReturn(chainMetadataCount);return chain;});
                return action.doInConnection(connection);
            } catch(SQLException e) { throw new UncategorizedSQLException("QA guard double",null,e); }
        }
        @Override public <T> List<T> query(String sql,RowMapper<T> mapper) { return query(sql,mapper,new Object[0]); }
        @Override public <T> List<T> query(String sql,RowMapper<T> mapper,Object... args) {
            this.sql.add(sql);
            parameters.add(Arrays.asList(args));
            try {
                if(sql.contains("FROM recipes r")){
                    var results=new ArrayList<T>();
                    int count=sql.contains("LIMIT 31")?Math.min(headerCount,31):headerCount;
                    for(int i=0;i<count;i++){
                        var values=new HashMap<>(header);
                        if(headerCount>1){values.put("id",(long)i+1);values.put("recipe_key","qa-recipe-"+i);}
                        results.add(mapper.mapRow(row(values),i));
                    }
                    return results;
                }
                if(sql.contains("FROM recipe_ingredients ri"))return List.of(mapper.mapRow(row(line),0));
                if(sql.contains("FROM recipe_steps"))return List.of(mapper.mapRow(row(Map.of("1","QA synthetic cooking step")),0));
                throw new AssertionError("Unexpected query in bounded catalog fixture");
            } catch(SQLException e) { throw new UncategorizedSQLException("QA query double",sql,e); }
        }
    }
}
