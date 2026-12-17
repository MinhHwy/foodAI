package com.foodai.backend;

import com.foodai.backend.dto.response.ImageUploadResponse;
import com.foodai.backend.service.CloudinaryService;
import com.sun.net.httpserver.HttpServer;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.Duration;
import java.util.*;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.*;
import org.springframework.web.multipart.MultipartFile;
import tools.jackson.databind.ObjectMapper;
import static org.junit.jupiter.api.Assertions.*;

/** Real production CloudinaryService, real FastAPI YOLO and browser; staging guard mandatory. */
@EnabledIfEnvironmentVariable(named="FOODAI_REAL_SERVICES_E2E",matches="true")
@SpringBootTest(webEnvironment=SpringBootTest.WebEnvironment.RANDOM_PORT,properties={
    "spring.jpa.hibernate.ddl-auto=validate","spring.sql.init.mode=never","server.address=127.0.0.1",
    "foodai.ai.mock=false","foodai.ai.fallback.enabled=false","debug=false",
    "logging.level.root=INFO","logging.level.org.springframework.boot.security.autoconfigure.UserDetailsServiceAutoConfiguration=ERROR","logging.level.org.springframework=INFO",
    "logging.level.org.springframework.security=INFO","logging.level.com.foodai=INFO",
    "logging.level.org.springframework.web=INFO","logging.level.org.springframework.jdbc=INFO",
    "logging.level.org.hibernate.SQL=INFO","spring.jpa.show-sql=false"})
@ContextConfiguration(initializers=Phase1StagingIntegrationTest.ScopeGuard.class)
class Phase11RealServicesE2EHostTest {
    static final String RUN=UUID.randomUUID().toString();
    static final Path REPO=findRepo();
    static final Path ARTIFACTS=StagingTestEnvironment.artifacts(REPO,"real-services",RUN);
    static HttpServer frontend,ai;
    static volatile int backendPort;
    @LocalServerPort int port;
    @Autowired JdbcTemplate jdbc;
    @Autowired ObjectMapper json;
    @Autowired CloudinaryService storage;

    static Path findRepo() {
        Path path=Path.of(System.getProperty("user.dir")).toAbsolutePath();
        while(path!=null && !Files.exists(path.resolve("frontend/index.html"))) path=path.getParent();
        if(path==null) throw new IllegalStateException("Repository not found");
        return path;
    }
    @DynamicPropertySource static void properties(DynamicPropertyRegistry r) throws Exception {
        if(!Phase1StagingIntegrationTest.URL.equals(System.getenv("DB_URL"))) throw new IllegalStateException("Staging URL required");
        r.add("spring.datasource.url",()->Phase1StagingIntegrationTest.URL);
        r.add("spring.datasource.username",()->System.getenv("DB_USERNAME"));
        r.add("spring.datasource.password",()->System.getenv("DB_PASSWORD"));
        Files.createDirectories(ARTIFACTS);
        frontend=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        frontend.createContext("/",exchange->{
            String relative=exchange.getRequestURI().getPath();
            if(relative.equals("/"))relative="/index.html";
            Path file=REPO.resolve("frontend").resolve(relative.substring(1)).normalize();
            if(!file.startsWith(REPO.resolve("frontend"))||!Files.isRegularFile(file)) {
                exchange.sendResponseHeaders(404,-1);exchange.close();return;
            }
            byte[] bytes=Files.readAllBytes(file);
            String type=relative.endsWith(".js")?"application/javascript":relative.endsWith(".css")?"text/css":
                    relative.endsWith(".html")?"text/html":relative.endsWith(".png")?"image/png":"application/octet-stream";
            if(relative.endsWith("index.html")) {
                String html=new String(bytes,StandardCharsets.UTF_8).replace("<head>",
                    "<head><script>window.FOODAI_API_BASE_URL='http://127.0.0.1:"+backendPort+"';</script>");
                bytes=html.getBytes(StandardCharsets.UTF_8);
            }
            exchange.getResponseHeaders().set("Content-Type",type+(type.startsWith("image/")?"":"; charset=utf-8"));
            exchange.sendResponseHeaders(200,bytes.length);exchange.getResponseBody().write(bytes);exchange.close();
        });frontend.start();
        r.add("foodai.ai.base-url",()->StagingTestEnvironment.aiEndpoint("http://127.0.0.1:8000/predict"));
        r.add("foodai.cors.allowed-origin-patterns",()->"http://127.0.0.1:"+frontend.getAddress().getPort());
    }

    @AfterAll static void stop() { if(frontend!=null)frontend.stop(0);if(ai!=null)ai.stop(0); }
    @Test void runRealBrowser() throws Exception {
        assertInstanceOf(com.foodai.backend.service.impl.CloudinaryServiceImpl.class,storage);
        backendPort=port;jdbc.execute("CALL _phase1_assert_scope()");
        assertEquals("foodai_staging",jdbc.queryForObject("SELECT DATABASE()",String.class));
        Map<String,Long> cutoffs=new LinkedHashMap<>();Map<String,String> original=new LinkedHashMap<>();
        for(String table:List.of("foods","users","recognition_sessions","recognition_items","diary_meals","diary_items","model_food_classes")) {
            long max=jdbc.queryForObject("SELECT COALESCE(MAX(id),0) FROM "+table,Long.class);
            cutoffs.put(table,max);original.put(table,hashRows(table,max));
        }
        var mappings=jdbc.queryForList("SELECT m.id,m.class_label,m.food_id,f.catalog_status,f.nutrition_status FROM model_food_classes m JOIN foods f ON f.id=m.food_id WHERE m.model_version='foodai-yolov8-v1' ORDER BY m.id");
        assertEquals(20,mappings.size());
        Files.writeString(ARTIFACTS.resolve("mapping.json"),json.writeValueAsString(mappings));
        var config=Map.of("runId",RUN,"frontend","http://127.0.0.1:"+frontend.getAddress().getPort(),
                "backend","http://127.0.0.1:"+port,"fixtures",StagingTestEnvironment.fixtures(REPO).toString(),"artifacts",ARTIFACTS.toString(),
                "database","foodai_staging","aiMode","REAL_YOLO_REAL_CLOUDINARY");
        Path configFile=ARTIFACTS.resolve("config.json");Files.writeString(configFile,json.writeValueAsString(config));
        var builder=new ProcessBuilder("node",REPO.resolve("frontend/tests/phase11-real-services.cjs").toString());
        builder.directory(REPO.toFile());
        builder.environment().keySet().removeIf(key->key.startsWith("DB_")||key.startsWith("MYSQL")||key.startsWith("CLOUDINARY")||key.startsWith("AWS_")||key.contains("SECRET"));
        builder.environment().put("FOODAI_E2E_CONFIG",configFile.toString());
        builder.redirectErrorStream(true).redirectOutput(ARTIFACTS.resolve("playwright.log").toFile());
        Process process=builder.start();
        boolean finished=process.waitFor(8,java.util.concurrent.TimeUnit.MINUTES);
        if(!finished)process.destroyForcibly();
        assertTrue(finished,"Browser runner timed out");
        System.out.println("E2E_ARTIFACTS="+ARTIFACTS);
        var outcome=json.readTree(Files.readString(ARTIFACTS.resolve("results.json")));
        if(outcome.has("userA") && jdbc.queryForObject("SELECT COUNT(*) FROM users WHERE email=?",Integer.class,outcome.get("userA").asString())>0) {
            long uid=jdbc.queryForObject("SELECT id FROM users WHERE email=?",Long.class,outcome.get("userA").asString());
            var proof=jdbc.queryForList("SELECT dm.id meal_id,dm.user_id,dm.source_type,di.id diary_item_id,di.food_id,di.recognition_item_id,di.consumed_grams,di.calories_kcal,ri.session_id,ri.predicted_label,ri.predicted_food_id,ri.selected_food_id,ri.item_status,rs.model_version FROM diary_meals dm JOIN diary_items di ON di.meal_id=dm.id JOIN recognition_items ri ON ri.id=di.recognition_item_id JOIN recognition_sessions rs ON rs.id=ri.session_id WHERE dm.user_id=? ORDER BY di.id",uid);
            if(process.exitValue()==0) {
                assertEquals(1,proof.size());
                assertEquals("pho_bo",proof.getFirst().get("predicted_label"));
                assertEquals("CONFIRMED",proof.getFirst().get("item_status"));
                assertEquals(proof.getFirst().get("food_id"),proof.getFirst().get("selected_food_id"));
                assertEquals(proof.getFirst().get("food_id"),proof.getFirst().get("predicted_food_id"));
            }
            Files.writeString(ARTIFACTS.resolve("mysql-persistence.json"),json.writeValueAsString(Map.of(
                "database",jdbc.queryForObject("SELECT DATABASE()",String.class),"userId",uid,"meals",proof)));

        }
        Map<String,String> after=new LinkedHashMap<>();
        for(var entry:cutoffs.entrySet()) after.put(entry.getKey(),hashRows(entry.getKey(),entry.getValue()));
        Files.writeString(ARTIFACTS.resolve("preexisting-data-preservation.json"),json.writeValueAsString(Map.of(
            "database","foodai_staging","maxIdBefore",cutoffs,"sha256Before",original,"sha256After",after,"unchanged",original.equals(after))));
        assertEquals(original,after,"Pre-existing staging records must remain untouched");
        assertEquals(0,process.exitValue(),"See results.json and playwright.log under "+ARTIFACTS);
    }
    String hashRows(String table,long max) throws Exception {
        byte[] values=json.writeValueAsString(jdbc.queryForList("SELECT * FROM "+table+" WHERE id<=? ORDER BY id",max)).getBytes(StandardCharsets.UTF_8);
        return HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(values));
    }
}
