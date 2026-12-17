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

/** Real browser/frontend/backend/MySQL, with test-only AI and external image-storage adapters. */
@EnabledIfEnvironmentVariable(named="FOODAI_BROWSER_E2E",matches="true")
@SpringBootTest(webEnvironment=SpringBootTest.WebEnvironment.RANDOM_PORT,properties={
    "spring.jpa.hibernate.ddl-auto=validate","spring.sql.init.mode=never","server.address=127.0.0.1",
    "foodai.ai.mock=false","foodai.ai.fallback.enabled=false","foodai.jwt.secret="+TestSupport.JWT_SECRET,
    "cloudinary.cloud-name=e2e-disabled","cloudinary.api-key=e2e-disabled","cloudinary.api-secret=e2e-disabled",
    "logging.level.org.springframework.web=INFO","logging.level.org.springframework.jdbc=INFO",
    "logging.level.org.hibernate.SQL=INFO","spring.jpa.show-sql=false"})
@ContextConfiguration(initializers=Phase1StagingIntegrationTest.ScopeGuard.class)
@Import(Phase2BrowserE2EHostTest.FixtureStorage.class)
class Phase2BrowserE2EHostTest {
    static final String RUN=UUID.randomUUID().toString();
    static final Path REPO=findRepo();
    static final Path ARTIFACTS=StagingTestEnvironment.artifacts(REPO,"stub",RUN);
    static HttpServer frontend,ai;
    static volatile int backendPort;
    @LocalServerPort int port;
    @Autowired JdbcTemplate jdbc;
    @Autowired ObjectMapper json;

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
        ai=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        ai.createContext("/predict",exchange->{
            exchange.getRequestBody().readAllBytes();
            byte[] response=("{\"modelVersion\":\"foodai-yolov8-v1\",\"predictions\":["+
                "{\"label\":\"pho_bo\",\"confidence\":0.91,\"estimatedGrams\":null,\"bboxX\":0.2,\"bboxY\":0.5,\"bboxWidth\":0.2,\"bboxHeight\":0.4},"+
                "{\"label\":\"banh_xeo\",\"confidence\":0.92,\"estimatedGrams\":null,\"bboxX\":0.5,\"bboxY\":0.5,\"bboxWidth\":0.2,\"bboxHeight\":0.4},"+
                "{\"label\":\"com_tam\",\"confidence\":0.93,\"estimatedGrams\":null,\"bboxX\":0.8,\"bboxY\":0.5,\"bboxWidth\":0.2,\"bboxHeight\":0.4}]}")
                .getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type","application/json");
            exchange.sendResponseHeaders(200,response.length);exchange.getResponseBody().write(response);exchange.close();
        });ai.start();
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
        r.add("foodai.ai.base-url",()->"http://127.0.0.1:"+ai.getAddress().getPort()+"/predict");
        r.add("foodai.cors.allowed-origin-patterns",()->"http://127.0.0.1:"+frontend.getAddress().getPort());
    }

    @TestConfiguration static class FixtureStorage {
        @Bean @Primary CloudinaryService e2eStorageAdapter() {
            return new CloudinaryService() {
                public ImageUploadResponse uploadFoodImage(MultipartFile file) {
                    try {
                        if(file.isEmpty()||file.getSize()>10485760||!"image/png".equals(file.getContentType()))
                            throw new IllegalArgumentException("Only valid PNG test fixtures are accepted");
                        BufferedImage image=ImageIO.read(file.getInputStream());
                        if(image==null) throw new IllegalArgumentException("Fixture is not an image");
                        Path directory=ARTIFACTS.resolve("uploads");Files.createDirectories(directory);
                        String name=UUID.randomUUID()+".png";Files.write(directory.resolve(name),file.getBytes());
                        return new ImageUploadResponse("foodai-e2e/"+RUN+"/"+name,
                            "https://res.cloudinary.com/foodai-e2e/image/upload/"+RUN+"/"+name,
                            file.getOriginalFilename(),"png",file.getSize(),image.getWidth(),image.getHeight());
                    } catch(Exception e) { throw new IllegalStateException("Fixture-only storage upload failed",e); }
                }
                public Map<String,Object> deleteImage(String id) { throw new UnsupportedOperationException("E2E does not delete images"); }
            };
        }
    }
    @AfterAll static void stop() { if(frontend!=null)frontend.stop(0);if(ai!=null)ai.stop(0); }
    @Test void runRealBrowser() throws Exception {
        backendPort=port;jdbc.execute("CALL _phase1_assert_scope()");
        assertEquals("foodai_staging",jdbc.queryForObject("SELECT DATABASE()",String.class));
        Map<String,Long> cutoffs=new LinkedHashMap<>();Map<String,String> original=new LinkedHashMap<>();
        for(String table:List.of("foods","users","recognition_sessions","recognition_items","diary_meals","diary_items")) {
            long max=jdbc.queryForObject("SELECT COALESCE(MAX(id),0) FROM "+table,Long.class);
            cutoffs.put(table,max);original.put(table,hashRows(table,max));
        }
        String name="E2E ONLY ARCHIVED "+RUN;
        jdbc.update("INSERT INTO foods(catalog_key,name_vi,standard_serving_label,nutrition_status,catalog_status) VALUES(?,?,'Weigh in grams','PENDING','ARCHIVED')",
                "e2e/"+RUN+"/archived",name);
        long archived=jdbc.queryForObject("SELECT id FROM foods WHERE catalog_key=?",Long.class,"e2e/"+RUN+"/archived");
        long available=jdbc.queryForObject("SELECT id FROM foods WHERE name_vi='STAGING USDA egg hard-boiled' AND nutrition_status='AVAILABLE' AND nutrition_source LIKE '%173424%'",Long.class);
        BufferedImage image=new BufferedImage(400,240,BufferedImage.TYPE_INT_RGB);var g=image.createGraphics();
        g.setColor(Color.WHITE);g.fillRect(0,0,400,240);g.setColor(Color.ORANGE);g.fillRect(20,70,100,100);
        g.setColor(Color.GREEN);g.fillRect(150,70,100,100);g.setColor(Color.CYAN);g.fillRect(280,70,100,100);
        g.setColor(Color.BLACK);g.drawString("E2E FIXTURE - AI STUB - NOT A FOOD PHOTO",20,35);g.dispose();
        Path fixture=ARTIFACTS.resolve("fixture.png");ImageIO.write(image,"png",fixture.toFile());
        var config=Map.of("runId",RUN,"frontend","http://127.0.0.1:"+frontend.getAddress().getPort(),
                "backend","http://127.0.0.1:"+port,"fixture",fixture.toString(),"artifacts",ARTIFACTS.toString(),
                "archivedFoodId",archived,"archivedFoodName",name,"availableFoodId",available,
                "database","foodai_staging","aiMode","HTTP_STUB_AND_LOCAL_STORAGE_ADAPTER");
        Path configFile=ARTIFACTS.resolve("config.json");Files.writeString(configFile,json.writeValueAsString(config));
        var builder=new ProcessBuilder("node",REPO.resolve("frontend/tests/staging-e2e.cjs").toString());
        builder.directory(REPO.toFile());
        builder.environment().keySet().removeIf(key->key.startsWith("DB_")||key.startsWith("MYSQL")||key.startsWith("CLOUDINARY")||key.startsWith("AWS_"));
        builder.environment().put("FOODAI_E2E_CONFIG",configFile.toString());
        builder.redirectErrorStream(true).redirectOutput(ARTIFACTS.resolve("playwright.log").toFile());
        Process process=builder.start();
        boolean finished=process.waitFor(8,java.util.concurrent.TimeUnit.MINUTES);
        if(!finished)process.destroyForcibly();
        assertTrue(finished,"Browser runner timed out");
        System.out.println("E2E_ARTIFACTS="+ARTIFACTS);
        var outcome=json.readTree(Files.readString(ARTIFACTS.resolve("results.json")));
        if(outcome.has("userA")) {
            long uid=jdbc.queryForObject("SELECT id FROM users WHERE email=?",Long.class,outcome.get("userA").asString());
            var proof=jdbc.queryForList("SELECT dm.id,COUNT(di.id) items FROM diary_meals dm JOIN diary_items di ON di.meal_id=dm.id WHERE dm.user_id=? GROUP BY dm.id ORDER BY dm.id",uid);
            Files.writeString(ARTIFACTS.resolve("mysql-persistence.json"),json.writeValueAsString(Map.of(
                "database",jdbc.queryForObject("SELECT DATABASE()",String.class),"userId",uid,"meals",proof)));
            if(process.exitValue()==0) {
                assertEquals(3,proof.size(),"Retry or rejected archived food created an unexpected meal");
                assertEquals(5,proof.stream().mapToInt(row->((Number)row.get("items")).intValue()).sum());
            }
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
