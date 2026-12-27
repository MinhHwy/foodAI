package com.foodai.backend;

import com.foodai.backend.entity.User;
import com.foodai.backend.exception.FoodApiException;
import com.foodai.backend.repository.UserRepository;
import com.foodai.backend.security.HealthAccessAuditAdapter;
import com.foodai.backend.service.CurrentFoodUser;
import com.foodai.backend.service.RecognitionResultIngestionService;
import com.foodai.backend.service.RecognitionResultIngestionService.Prediction;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.doThrow;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@EnabledIfEnvironmentVariable(named="FOODAI_PHASE1_STAGING_OWNER", matches="[a-f0-9-]{36}")
@SpringBootTest(properties={
    "spring.jpa.hibernate.ddl-auto=validate", "spring.sql.init.mode=never",
    "foodai.jwt.secret="+TestSupport.JWT_SECRET, "spring.jpa.show-sql=false",
    "cloudinary.cloud-name=disabled", "cloudinary.api-key=disabled", "cloudinary.api-secret=disabled"})
@AutoConfigureMockMvc
@ContextConfiguration(initializers=Phase1StagingIntegrationTest.ScopeGuard.class)
class RecognitionDemoIntegrationTest {
    static final String SCANS = "/api/v1/recognitions/";
    static final String MEALS = "/api/v1/diary/meals";
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate db;
    @Autowired UserRepository users;
    @Autowired CurrentFoodUser current;
    @Autowired RecognitionResultIngestionService ingestion;
    @Autowired DataSource source;
    @MockitoSpyBean HealthAccessAuditAdapter audit;

    private User fixture() {
        User u = new User();
        u.setFullName("Scanner QA");
        u.setEmail("demo20-"+UUID.randomUUID()+"@example.invalid");
        u.setPasswordHash("fixture-login-disabled");
        return users.saveAndFlush(u);
    }

    private String token(User u) {
        return "Bearer "+TestSupport.validToken(u.getId(), u.getEmail(), 0);
    }

    private JsonNode api(User u, MockHttpServletRequestBuilder request, int expected) throws Exception {
        var response = mvc.perform(request.header("Authorization",token(u)))
                .andExpect(status().is(expected)).andReturn().getResponse().getContentAsByteArray();
        JsonNode result = json.readTree(response);
        if (expected >= 400) {
            assertFalse(result.toString().contains("bboxX"));
            assertFalse(result.toString().contains("res.cloudinary.com"));
            assertFalse(result.toString().contains("consumedGrams\":"));
        }
        return result.path("data");
    }

    private long session(User u, String version, Prediction... predictions) {
        String url = "https://res.cloudinary.com/qa/image/upload/"+UUID.randomUUID()+".jpg";
        db.update("INSERT INTO recognition_sessions(user_id,image_url) VALUES (?,?)", u.getId(), url);
        long id = db.queryForObject("SELECT id FROM recognition_sessions WHERE user_id=? AND image_url=?",
                Long.class, u.getId(), url);
        ingestion.saveAiResults(id,version,List.of(predictions));
        return id;
    }

    private Prediction box(String label, String x) {
        return new Prediction(label,new BigDecimal("0.91"),null,new BigDecimal(x),
                new BigDecimal("0.5"),new BigDecimal("0.5"),BigDecimal.ONE);
    }

    private MockHttpServletRequestBuilder review(long sid, long rid, String grams) {
        return patch(SCANS+sid+"/items/"+rid+"/review").contentType("application/json")
                .content("{\"status\":\"CONFIRMED\",\"consumedGrams\":"+grams+"}");
    }

    @Test void sessionIsolationAndPersistence__AC1_AC3_AC5_AC6() throws Exception {
        User a = fixture(), b = fixture();
        long sid = session(a,"foodai-scanner-v3.1",box("pho_bo","0.25"),box("pho_bo","0.75"));
        String url = SCANS+sid;
        mvc.perform(get(url)).andExpect(status().isUnauthorized());
        api(b,get(url),404);
        var items = api(a,get(url),200).get("items");
        assertEquals(2,items.size());
        long rid = items.get(0).get("id").asLong();
        long other = items.get(1).get("id").asLong();
        assertNotEquals(rid,other);
        assertTrue(items.get(0).get("estimatedGrams").isNull());
        assertEquals("pho_bo", items.get(0).get("predictedLabel").asString());
        long empty = session(a,"foodai-scanner-v3.1");
        assertEquals(0,api(a,get(SCANS+empty),200).get("items").size());
        api(b,review(sid,rid,"100"),404);
        api(a,review(empty,rid,"100"),404);
        api(a,review(sid,rid,"0"),400);
        var reviewed = api(a,review(sid,rid,"0.01"),200).get("items");
        assertEquals(items.get(0).get("bboxX"),reviewed.get(0).get("bboxX"));
        assertEquals(items.get(1),reviewed.get(1));
        api(a,review(sid,rid,"150"),409);
        assertEquals(0,db.queryForObject("SELECT COUNT(*) FROM diary_meals WHERE user_id=?",Integer.class,a.getId()));
        String body = """
                {"mealType":"LUNCH","eatenAt":"2026-12-15T12:00:00+07:00","items":[{"recognitionItemId":%d}]}
                """.formatted(rid);
        var meal = api(a,post(MEALS).contentType("application/json").content(body),201);
        long mid = meal.get("id").asLong();
        assertEquals(1,meal.get("items").size());
        assertEquals(rid,meal.get("items").get(0).get("recognitionItemId").asLong());
        api(a,post(MEALS).contentType("application/json").content(body),409);
        assertEquals(1,db.queryForObject("SELECT COUNT(*) FROM diary_items WHERE recognition_item_id IN (?,?)",
                Integer.class,rid,other));
        assertEquals(1,db.queryForObject("SELECT COUNT(*) FROM diary_items WHERE meal_id=? AND recognition_item_id=? AND consumed_grams=0.01",
                Integer.class,mid,rid));
        String detail = MEALS+"/"+mid;
        api(a,get(detail),200);
        api(b,get(detail),404);
        for (User actor : List.of(a,b)) {
            String action = actor == a ? "HEALTH_ACCESS_ALLOWED" : "HEALTH_ACCESS_DENIED";
            assertEquals(1,db.queryForObject("SELECT COUNT(*) FROM audit_logs WHERE actor_user_id=? AND object_id=? AND action_code=? AND object_type='HEALTH_DIARY_READ'",
                    Integer.class,actor.getId(),mid,action));
        }
        doThrow(new IllegalStateException("QA audit offline")).when(audit).record(any(),any(),any(),any(),anyBoolean());
        api(a,get(detail),503);
        api(b,get(detail),503);
        a.setAccountStatus(User.AccountStatus.SUSPENDED);
        users.saveAndFlush(a);
        api(a,get(url),401);
        assertEquals(403,assertThrows(FoodApiException.class,()->current.require(a::getEmail)).getStatus().value());
    }

    @Test void simultaneousReviewHasOneWinner__AC5() throws Exception {
        var a = fixture();
        long sid = session(a,"foodai-scanner-v3.1",box("pho_bo","0.25"));
        long rid = api(a,get(SCANS+sid),200).get("items").get(0).get("id").asLong();
        var start = new CyclicBarrier(2);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var calls = List.of("120","240").stream().map(g -> pool.submit(()->{
                start.await(10,TimeUnit.SECONDS);
                return mvc.perform(review(sid,rid,g).header("Authorization",token(a)))
                        .andReturn().getResponse().getStatus();
            })).toList();
            int first = calls.get(0).get(20,TimeUnit.SECONDS);
            int second = calls.get(1).get(20,TimeUnit.SECONDS);
            assertEquals(List.of(200,409),List.of(first,second).stream().sorted().toList());
            assertEquals(first==200 ? 120 : 240,db.queryForObject(
                    "SELECT estimated_grams FROM recognition_items WHERE id=?",Integer.class,rid));
        }
    }

    @Test void genericBreadAndLegacyBox__AC2_AC6() throws Exception {
        var a = fixture();
        long sid = session(a,"foodai-yolov8-v2",box("banh_mi","0.25"));
        var item = api(a,get(SCANS+sid),200).get("items").get(0);
        assertTrue(item.get("predictedFoodId").isNull());
        api(a,review(sid,item.get("id").asLong(),"90"),400);
        long old = session(a,"foodai-yolov8-v1",new Prediction("pho_bo",BigDecimal.ONE,null,null,null,null,null));
        var legacy = api(a,get(SCANS+old),200).get("items").get(0);
        assertTrue(legacy.get("bboxX").isNull());
        assertTrue(legacy.get("predictedFoodId").asLong()>0);
    }

    @Test void unknownGramsAndUnselectedRowsStayNull__AC5() throws Exception {
        User a = fixture();
        long sid = session(a,"foodai-scanner-v3.1",box("pho_bo","0.25"),box("banh_xeo","0.75"));
        var items = api(a,get(SCANS+sid),200).get("items");
        long first = items.get(0).get("id").asLong(), second = items.get(1).get("id").asLong();
        long changed = items.get(1).get("predictedFoodId").asLong();
        var result = api(a,patch(SCANS+sid+"/items/"+first+"/review").contentType("application/json")
                .content("{\"status\":\"CONFIRMED\",\"foodId\":"+changed+"}"),200).get("items");
        assertEquals(items.get(1),result.get(1));
        assertEquals(changed,result.get(0).get("selectedFoodId").asLong());
        assertTrue(result.get(0).get("estimatedGrams").isNull());
        api(a,patch(SCANS+sid+"/items/"+second+"/review").contentType("application/json")
                .content("{\"status\":\"REJECTED\"}"),200);
        var meal = api(a,post(MEALS).contentType("application/json").content("""
                {"mealType":"LUNCH","eatenAt":"2026-12-16T12:00:00+07:00","items":[{"recognitionItemId":%d}]}
                """.formatted(first)),201);
        assertEquals(1,meal.get("items").size());
        assertTrue(meal.get("items").get(0).get("consumedGrams").isNull());
        assertEquals(1,db.queryForObject("SELECT COUNT(*) FROM diary_items WHERE recognition_item_id=? AND food_id=? AND consumed_grams IS NULL AND calories_kcal IS NULL",
                Integer.class,first,changed));
        assertEquals(0,db.queryForObject("SELECT COUNT(*) FROM diary_items WHERE recognition_item_id=?",Integer.class,second));
    }

    @Test void stagingMapDryRunLeavesCatalogIntact__AC1_AC2() throws Exception {
        String script = Files.readString(Path.of("../Database/catalog/ai-demo-20.sql"))
                .replaceAll("(?m)^--.*$","");
        String query = "SELECT class_label,food_id FROM model_food_classes WHERE model_version='foodai-yolov8-v2' ORDER BY class_label";
        var before = db.queryForList(query);
        try (var connection = source.getConnection(); var stmt = connection.createStatement()) {
            try (var init = connection.prepareStatement("SET @expected_host=?,@expected_uuid=?,@expected_owner=?,@apply_demo=0,@plain_key=NULL,@meat_key=NULL")) {
                init.setString(1,System.getenv("FOODAI_STAGING_HOSTNAME"));
                init.setString(2,System.getenv("FOODAI_STAGING_SERVER_UUID"));
                init.setString(3,System.getenv("FOODAI_PHASE1_STAGING_OWNER"));
                init.execute();
            }
            try {
                for (String sql : script.split(";")) if (!sql.isBlank()) stmt.execute(sql);
                try (var result = stmt.executeQuery("SELECT @verified,@ready,@complete,@finish")) {
                    assertTrue(result.next());
                    for (int i=1;i<=3;i++) assertEquals(1,result.getInt(i));
                    assertEquals("ROLLBACK",result.getString(4));
                }
            } finally {
                stmt.execute("ROLLBACK");
                stmt.execute("DROP TEMPORARY TABLE IF EXISTS demo20_map");
            }
        }
        assertEquals(before,db.queryForList(query));
    }
}
