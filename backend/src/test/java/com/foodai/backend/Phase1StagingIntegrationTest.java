package com.foodai.backend;

import com.foodai.backend.entity.User;
import com.foodai.backend.repository.UserRepository;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.sql.DriverManager;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import javax.sql.DataSource;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.ApplicationContextInitializer;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Opt-in integration tests. Only the newly owned foodai_staging schema may be used. */
@EnabledIfEnvironmentVariable(named="FOODAI_PHASE1_STAGING_OWNER",matches="[a-f0-9-]{36}")
@SpringBootTest(webEnvironment=SpringBootTest.WebEnvironment.RANDOM_PORT,properties={
    "spring.jpa.hibernate.ddl-auto=validate", "spring.sql.init.mode=never", "spring.jpa.show-sql=false",
    "server.address=127.0.0.1", "foodai.ai.mock=false", "foodai.ai.fallback.enabled=false",
    "foodai.jwt.secret="+TestSupport.JWT_SECRET,
    "cloudinary.cloud-name=staging-disabled", "cloudinary.api-key=staging-disabled", "cloudinary.api-secret=staging-disabled",
    "FOODAI_AI_INTERNAL_KEY=phase1-staging-only-key-at-least-32-characters"})
@AutoConfigureMockMvc
@ContextConfiguration(initializers=Phase1StagingIntegrationTest.ScopeGuard.class)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class Phase1StagingIntegrationTest {
    static final String URL="jdbc:mysql://127.0.0.1:3306/foodai_staging?useUnicode=true&characterEncoding=UTF-8&serverTimezone=Asia/Ho_Chi_Minh";
    static HttpServer predictor;
    static final AtomicInteger aiRequests=new AtomicInteger();
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate jdbc;
    @Autowired UserRepository users;
    @Autowired DataSource dataSource;
    @LocalServerPort int serverPort;
    String token;

    public static class ScopeGuard implements ApplicationContextInitializer<ConfigurableApplicationContext> {
        @Override public void initialize(ConfigurableApplicationContext context) {
            String expectedServer=StagingTestEnvironment.required("FOODAI_STAGING_SERVER_UUID");
            String expectedHostname=StagingTestEnvironment.required("FOODAI_STAGING_HOSTNAME");
            String expectedOwner=StagingTestEnvironment.required("FOODAI_PHASE1_STAGING_OWNER");
            if (!URL.equals(System.getenv("DB_URL")) ||
                    !URL.equals(context.getEnvironment().getProperty("spring.datasource.url")) ||
                    System.getenv("DB_PASSWORD")==null)
                throw new IllegalStateException("STOP: explicit staging connection required before Spring initialization");
            try (var connection=DriverManager.getConnection(URL,System.getenv("DB_USERNAME"),System.getenv("DB_PASSWORD"));
                 var statement=connection.createStatement()) {
                try(var result=statement.executeQuery("SELECT DATABASE(),@@hostname,@@port,@@server_uuid")) {
                    if(!result.next() || !"foodai_staging".equals(result.getString(1)) ||
                            !expectedHostname.equals(result.getString(2)) || result.getInt(3)!=3306 || !expectedServer.equals(result.getString(4)))
                        throw new IllegalStateException("STOP: unexpected database/server identity");
                }
                try(var result=statement.executeQuery("SELECT owner FROM _phase1_scope")) {
                    if(!result.next() || !result.getString(1).equals(expectedOwner))
                        throw new IllegalStateException("STOP: not this run's staging schema");
                }
            } catch(Exception e) { throw new IllegalStateException("Staging isolation verification failed; driver details suppressed."); }
        }
    }
    @DynamicPropertySource static void stagingProperties(DynamicPropertyRegistry registry) throws Exception {
        if (!URL.equals(System.getenv("DB_URL"))) throw new IllegalStateException("No staging opt-in URL");
        registry.add("spring.datasource.url",()->URL);
        registry.add("spring.datasource.username",()->System.getenv("DB_USERNAME"));
        registry.add("spring.datasource.password",()->System.getenv("DB_PASSWORD"));
        predictor=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        predictor.createContext("/predict",exchange->{
            aiRequests.incrementAndGet();
            exchange.getRequestBody().readAllBytes();
            byte[] body=("{\"modelVersion\":\"foodai-yolov8-v1\",\"predictions\":["+
                "{\"label\":\"pho_bo\",\"confidence\":0.91,\"estimatedGrams\":null,\"bboxX\":0.25,\"bboxY\":0.5,\"bboxWidth\":0.4,\"bboxHeight\":0.4},"+
                "{\"label\":\"banh_xeo\",\"confidence\":0.92,\"estimatedGrams\":null,\"bboxX\":0.75,\"bboxY\":0.5,\"bboxWidth\":0.4,\"bboxHeight\":0.4}]}").getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type","application/json");
            exchange.sendResponseHeaders(200,body.length);exchange.getResponseBody().write(body);exchange.close();
        });
        predictor.start();
        registry.add("foodai.ai.base-url",()->"http://127.0.0.1:"+predictor.getAddress().getPort()+"/predict");
    }
    @AfterAll static void stopPredictor() { if(predictor!=null) predictor.stop(0); }
    @BeforeEach void ownFixtureUser() throws Exception {
        try(var connection=dataSource.getConnection();var statement=connection.createStatement()) {
            statement.execute("CALL _phase1_assert_scope()");
        }
        User user=new User();user.setFullName("STAGING FIXTURE ONLY");
        user.setEmail("phase1-"+UUID.randomUUID()+"@example.invalid");user.setPasswordHash("staging-only-not-a-login-hash");
        user=users.saveAndFlush(user);token=TestSupport.validToken(user.getId(),user.getEmail(),0);
    }
    JsonNode api(MockHttpServletRequestBuilder request,int code) throws Exception {
        return json.readTree(mvc.perform(request.header("Authorization","Bearer "+token))
                .andExpect(status().is(code)).andReturn().getResponse().getContentAsString());
    }
    JsonNode postJson(String path,String body,int code) throws Exception { return api(post(path).contentType("application/json").content(body),code); }
    long pendingFood() { return jdbc.queryForObject("SELECT food_id FROM model_food_classes WHERE class_label='pho_bo' AND model_version='foodai-yolov8-v1'",Long.class); }
    long egg() { return jdbc.queryForObject("SELECT id FROM foods WHERE name_vi='STAGING USDA egg hard-boiled'",Long.class); }
    JsonNode meal(String items) throws Exception {
        return postJson("/api/v1/diary/meals","{\"mealType\":\"LUNCH\",\"eatenAt\":\"2026-11-08T12:00:00+07:00\",\"items\":"+items+"}",201).get("data");
    }
    @Test @Order(1) void bootValidateCatalogAndTwentyMappings() throws Exception {
        assertEquals(20,jdbc.queryForObject("SELECT COUNT(*) FROM model_food_classes WHERE model_version='foodai-yolov8-v1'",Integer.class));
        var page=api(get("/api/v1/foods").param("q","STAGING ONLY").param("size","100"),200).get("data");
        assertEquals(20,page.get("totalElements").asInt());
        for(var item:page.get("items")) assertEquals("PENDING",item.get("nutritionStatus").asString());
        assertEquals("AVAILABLE",jdbc.queryForObject("SELECT nutrition_status FROM foods WHERE id=?",String.class,egg()));
    }
    @Test @Order(2) void pendingAndUnknownWeightCanBeSaved() throws Exception {
        var result=meal("[{\"foodId\":"+pendingFood()+"}]");
        assertEquals("UNKNOWN",result.get("nutritionSummary").get("status").asString());
        assertTrue(result.get("total").isNull());
        assertTrue(result.get("items").get(0).get("nutrition").isNull());
        assertTrue(result.get("items").get(0).get("consumedGrams").isNull());
    }
    @Test @Order(3) void availablePer100gFromUsdaComputesComplete() throws Exception {
        var result=meal("[{\"foodId\":"+egg()+",\"consumedGrams\":100}]");
        assertEquals("COMPLETE",result.get("nutritionSummary").get("status").asString());
        assertEquals(155,result.get("total").get("caloriesKcal").asDouble(),0.001);
        assertEquals(12.58,result.get("total").get("proteinG").asDouble(),0.001);
    }
    @Test @Order(4) void mixedMealAndDailySummaryRemainPartial() throws Exception {
        meal("[{\"foodId\":"+egg()+",\"consumedGrams\":100},{\"foodId\":"+pendingFood()+",\"consumedGrams\":100}]");
        var day=api(get("/api/v1/diary/daily").param("date","2026-11-08"),200).get("data");
        var summary=day.get("nutritionSummary");
        assertEquals("PARTIAL",summary.get("status").asString());assertTrue(day.get("total").isNull());
        assertEquals(155,summary.get("knownSubtotal").get("caloriesKcal").asDouble(),0.001);
        assertEquals(1,summary.get("missingItemCount").asInt());
    }
    @Test @Order(5) void emptyDiaryIsDistinctFromUnknown() throws Exception {
        var result=api(get("/api/v1/diary/daily").param("date","2026-11-08"),200).get("data");
        assertEquals("EMPTY",result.get("nutritionSummary").get("status").asString());
        assertEquals(0,result.get("total").get("caloriesKcal").asDouble());
    }
    @Test @Order(6) void realHttpAiClientToMultiItemConfirmationAndDiary() throws Exception {
        int before=aiRequests.get();
        var created=postJson("/api/v1/recognitions/sessions","{\"imageUrl\":\"https://res.cloudinary.com/phase1-fixture/image/upload/test.jpg\",\"mimeType\":\"image/jpeg\",\"fileSizeBytes\":100}",201).get("data");
        long session=created.get("sessionId").asLong();JsonNode result=null;
        for(int i=0;i<100;i++) {
            result=api(get("/api/v1/recognitions/"+session),200).get("data");
            if("COMPLETED".equals(result.get("status").asString())) break;
            if("FAILED".equals(result.get("status").asString())) fail("Staging fixture AI pipeline failed");
            Thread.sleep(100);
        }
        assertEquals("COMPLETED",result.get("status").asString());assertEquals(2,result.get("items").size());
        assertTrue(aiRequests.get()>before);assertFalse(result.get("isMocked").asBoolean());
        long first=result.get("items").get(0).get("id").asLong(),second=result.get("items").get(1).get("id").asLong();
        assertNotEquals(first,second);assertFalse(result.get("items").get(0).get("predictedFoodId").isNull());
        api(patch("/api/v1/recognitions/"+session+"/items/"+first+"/review").contentType("application/json")
                .content("{\"status\":\"CONFIRMED\",\"consumedGrams\":100}"),200);
        api(patch("/api/v1/recognitions/"+session+"/items/"+second+"/review").contentType("application/json")
                .content("{\"status\":\"CONFIRMED\"}"),200);
        var logged=meal("[{\"recognitionItemId\":"+first+"},{\"recognitionItemId\":"+second+"}]");
        assertEquals(2,logged.get("items").size());assertEquals("UNKNOWN",logged.get("nutritionSummary").get("status").asString());
        assertEquals(100,logged.get("items").get(0).get("consumedGrams").asDouble());
        postJson("/api/v1/diary/meals","{\"mealType\":\"LUNCH\",\"eatenAt\":\"2026-11-08T12:00:00+07:00\",\"items\":[{\"recognitionItemId\":"+first+"}]}",409);
    }
    @Test @Order(7) void archivedLegacyHistoryCanBeEditedUsingItsOwnSnapshot() throws Exception {
        var logged=meal("[{\"foodId\":"+egg()+",\"consumedGrams\":100}]");
        long mealId=logged.get("id").asLong(),item=logged.get("items").get(0).get("id").asLong();
        jdbc.update("UPDATE diary_items SET nutrition_snapshot=NULL WHERE id=?",item); // legacy fixture, no real data
        var profile=jdbc.queryForMap("SELECT nutrition_status,calories_per_100g_kcal,protein_per_100g_g,carbs_per_100g_g,fat_per_100g_g,data_quality,nutrition_source FROM foods WHERE id=?",egg());
        // Remove current catalog nutrition entirely: legacy edits must still use recorded amounts.
        jdbc.update("UPDATE foods SET catalog_status='ARCHIVED',nutrition_status='PENDING',calories_per_100g_kcal=NULL,protein_per_100g_g=NULL,carbs_per_100g_g=NULL,fat_per_100g_g=NULL,data_quality=NULL,nutrition_source=NULL WHERE id=?",egg());
        try {
            var catalog=api(get("/api/v1/foods").param("q","STAGING USDA"),200).get("data");assertEquals(0,catalog.get("totalElements").asInt());
            var edited=api(put("/api/v1/diary/meals/"+mealId+"/items/"+item).contentType("application/json")
                    .content("{\"consumedGrams\":200}"),200).get("data");
            assertEquals(310,edited.get("total").get("caloriesKcal").asDouble(),0.001);
            assertTrue(edited.get("nutritionSummary").get("containsUnverifiedData").asBoolean());
            api(get("/api/v1/diary/meals/"+mealId),200);
            postJson("/api/v1/diary/meals","{\"mealType\":\"LUNCH\",\"eatenAt\":\"2026-11-08T12:00:00+07:00\",\"items\":[{\"foodId\":"+egg()+"}]}",400);
        } finally {
            jdbc.update("UPDATE foods SET catalog_status='PUBLISHED',nutrition_status=?,calories_per_100g_kcal=?,protein_per_100g_g=?,carbs_per_100g_g=?,fat_per_100g_g=?,data_quality=?,nutrition_source=? WHERE id=?",
                    profile.get("nutrition_status"),profile.get("calories_per_100g_kcal"),profile.get("protein_per_100g_g"),
                    profile.get("carbs_per_100g_g"),profile.get("fat_per_100g_g"),profile.get("data_quality"),profile.get("nutrition_source"),egg());
        }
    }
    @Test @Order(8) void availableProfileWithoutGramsCanBeCompletedLater() throws Exception {
        var logged=meal("[{\"foodId\":"+egg()+"}]");
        assertTrue(logged.get("total").isNull());
        var edited=api(put("/api/v1/diary/meals/"+logged.get("id").asLong()+"/items/"+logged.get("items").get(0).get("id").asLong())
                .contentType("application/json").content("{\"consumedGrams\":100}"),200).get("data");
        assertEquals(155,edited.get("total").get("caloriesKcal").asDouble(),0.001);
    }
    @Test @Order(9) void mysqlConstraintsRejectPartialNutrition() {
        var failure=assertThrows(org.springframework.dao.DataAccessException.class,()->jdbc.update(
                "INSERT INTO foods(name_vi,standard_serving_label,nutrition_status,catalog_status,calories_per_100g_kcal) VALUES('STAGING invalid','Weigh in grams','PENDING','PUBLISHED',155)"));
        var sqlFailure=assertInstanceOf(java.sql.SQLException.class,failure.getMostSpecificCause());
        assertEquals(3819,sqlFailure.getErrorCode()); // Connector/J reports CHECK failure as HY000.
        assertEquals(0,jdbc.queryForObject("SELECT COUNT(*) FROM foods WHERE name_vi='STAGING invalid'",Integer.class));
    }
    @Test @Order(10) void actualHttpCatalogContractWorksForFrontend() throws Exception {
        var client=java.net.http.HttpClient.newHttpClient();
        var request=java.net.http.HttpRequest.newBuilder(java.net.URI.create(
                "http://127.0.0.1:"+serverPort+"/api/v1/foods?q=STAGING%20ONLY&size=100"))
                .header("Authorization","Bearer "+token).GET().build();
        var response=client.send(request,java.net.http.HttpResponse.BodyHandlers.ofString());
        assertEquals(200,response.statusCode());var body=json.readTree(response.body());
        assertTrue(body.get("success").asBoolean());assertEquals(20,body.get("data").get("items").size());
        assertTrue(body.get("data").get("items").get(0).get("standardServingGrams").isNull());
        System.out.println("PHASE1_HTTP_PORT="+serverPort+" DATABASE=foodai_staging DDL_AUTO=validate");
    }
}
