import com.foodai.backend.datafoundation.*;
import tools.jackson.databind.*;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import java.security.MessageDigest;

/** Source-file CLI. Offline validation unless an explicit private permit is provided. */
public class Data05NutritionImport {
    static void require(boolean ok) {if(!ok) throw new IllegalArgumentException("DATA05 authorization/receipt blocked");}
    static String hash(byte[] bytes) throws Exception {return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));}
    static String env(String name) {String v=System.getenv(name);require(v!=null && !v.isBlank());return v;}
    public static void main(String[] args) {
        try {run(args);} catch(Exception failure) {
            // Never echo JDBC URLs, passwords, SQL exception messages, private documents or rows.
            System.err.println("DATA05 BLOCKED: "+failure.getClass().getSimpleName()+"; private details suppressed");System.exit(2);
        }
    }
    static void run(String[] args) throws Exception {
        if(args.length==4 && args[0].equals("--validate-reference-review")) {
            var mapper=new ObjectMapper();
            var summary=ReferenceRecipePreparation.validate(mapper.readTree(Files.readAllBytes(Path.of(args[1]))),
                mapper.readTree(Files.readAllBytes(Path.of(args[2]))),mapper.readTree(Files.readAllBytes(Path.of(args[3]))));
            System.out.println(mapper.writeValueAsString(summary));return;
        }
        require(args.length==2 || args.length==5);
        require(Set.of("--validate","--inspect-staging","--apply").contains(args[0]));
        var mapper=new ObjectMapper();byte[] bytes=Files.readAllBytes(Path.of(args[1]));
        var document=mapper.readTree(bytes);var selected=UsdaOfflineNutrition.reviewed(document);
        if(args[0].equals("--validate")) {
            require(args.length==2);
            System.out.println("DATA05 OFFLINE VALIDATED; approved mappings="+selected.size()+"; databaseAccess=false");return;
        }
        require(args.length==5);
        Path authPath=Path.of(args[2]),receiptPath=Path.of(args[3]),rollbackPath=Path.of(args[4]);
        require(!Files.exists(receiptPath) && !Files.exists(rollbackPath));
        var auth=mapper.readTree(Files.readAllBytes(authPath));
        require(auth.path("approved").isBoolean() && auth.path("approved").asBoolean() && "DATA-05".equals(auth.path("task").asString()));
        require(auth.path("operation").asString().equals(args[0]));
        require(hash(bytes).equals(auth.path("subsetSha256").asString()));
        // Identity comes from an independent historical evidence file, pinned by Owner permit.
        byte[] identityBytes=Files.readAllBytes(Path.of(auth.path("identityEvidencePath").asString()));
        require(hash(identityBytes).equals(auth.path("identityEvidenceSha256").asString()));
        var identity=mapper.readTree(identityBytes);
        require(!auth.path("identityEvidencePath").asString().equals(args[1]));
        var target=identity.path("expected");
        require("127.0.0.1".equals(target.path("host").asString()) && target.path("port").asInt()==3306
                && "foodai_staging".equals(target.path("database").asString()));
        var expected=new NutritionBatchImporter.Identity(target.path("hostname").asString(),target.path("serverUuid").asString(),
                target.path("owner").asString(),auth.path("principal").asString());
        byte[] backup=Files.readAllBytes(Path.of(auth.path("backupPath").asString()));
        require(hash(backup).equals(auth.path("backupSha256").asString()));
        var backupJson=mapper.readTree(backup);
        require("DATA-05".equals(backupJson.path("task").asString()) && backupJson.path("nutritionReferences").isArray()
                && backupJson.path("ingredients").isArray() && backupJson.path("recipeIngredients").isArray()
                && backupJson.path("recipes").isArray() && backupJson.path("recipeSteps").isArray());
        require(backupJson.path("expected").equals(target));
        var savedRows=new ArrayList<Map<String,Object>>();
        for(var r:backupJson.path("nutritionReferences")) savedRows.add(mapper.convertValue(r,new tools.jackson.core.type.TypeReference<Map<String,Object>>(){}));
        require(NutritionBatchImporter.hash(savedRows).equals(backupJson.path("nutritionBeforeHash").asString()));
        var savedDependencies=new ArrayList<Map<String,Object>>();
        String[] tables={"ingredients","recipes","recipe_ingredients","recipe_steps"};
        String[] fields={"ingredients","recipes","recipeIngredients","recipeSteps"};
        for(int i=0;i<tables.length;i++) {
            savedDependencies.add(Map.of("table",tables[i]));
            for(var r:backupJson.path(fields[i])) savedDependencies.add(mapper.convertValue(r,new tools.jackson.core.type.TypeReference<Map<String,Object>>(){}));
        }
        require(NutritionBatchImporter.hash(savedDependencies).equals(backupJson.path("dependenciesBeforeHash").asString()));
        var backupTime=Instant.parse(backupJson.path("createdAt").asString());
        require(!backupTime.isAfter(Instant.now()) && backupTime.isAfter(Instant.now().minus(Duration.ofHours(24))));
        var selectedKeys=selected.stream().map(s->s.ingredientKey()+":"+s.nutrition().provenance().externalId()+":"+s.archiveHash()).sorted().toList();
        var permitted=new ArrayList<String>();for(var k:auth.path("selectedMappings")) permitted.add(k.asString());
        require(!selectedKeys.isEmpty() && selectedKeys.equals(permitted.stream().sorted().toList()));
        var permit=new NutritionBatchImporter.Permit(true,Instant.parse(auth.path("expiresAt").asString()),auth.path("batchId").asString(),
                hash(bytes),auth.path("subsetSha256").asString(),hash(backup),expected,
                backupJson.path("nutritionBeforeHash").asString(),backupJson.path("dependenciesBeforeHash").asString());
        permit.validate(Clock.systemUTC()); // Before credential reads/connection.
        String url=env("DATA05_DB_URL");
        require(url.startsWith("jdbc:mysql://127.0.0.1:3306/foodai_staging?") && url.contains("useSSL=true") && url.contains("requireSSL=true"));
        // Only dedicated explicit environment; never fall back to foodai/default application config.
        var ds=new DriverManagerDataSource(url,env("DATA05_DB_USERNAME"),env("DATA05_DB_PASSWORD"));
        var importer=new NutritionBatchImporter(ds,Clock.systemUTC());
        // Preallocate output paths before any transaction; a collision cannot lose the receipt.
        try(var receiptOut=Files.newOutputStream(receiptPath,StandardOpenOption.CREATE_NEW);
            var rollbackOut=Files.newOutputStream(rollbackPath,StandardOpenOption.CREATE_NEW)) {
            var receipt=importer.execute(selected,permit,args[0].equals("--apply"));
            var result=new LinkedHashMap<String,Object>();result.put("task","DATA-05");result.put("batchId",permit.batchId());
            result.put("subsetSha256",hash(bytes));result.put("backupSha256",hash(backup));result.put("result",receipt);
            result.put("sourceHashes",selected.stream().map(UsdaOfflineNutrition.Selected::archiveHash).distinct().toList());
            receiptOut.write(mapper.writerWithDefaultPrettyPrinter().writeValueAsBytes(result));
            // Rollback is a draft, never executed. Only inserted IDs with original source/payload predicates.
            var sql=new StringBuilder("-- DATA05 DRAFT ONLY; separate Owner authorization required.\nSTART TRANSACTION;\n");
            for(var row:receipt.rows()) if(row.disposition().equals("INSERTED")) {
                var s=selected.stream().filter(x->x.ingredientKey().equals(row.ingredientKey())).findFirst().orElseThrow();var n=s.nutrition();var p=n.provenance();
                sql.append("-- Verify exactly one unchanged batch-owned row before deletion.\nDELETE FROM nutrition_references WHERE id=").append(row.id())
                    .append(" AND ingredient_id=(SELECT id FROM ingredients WHERE ingredient_key='").append(s.ingredientKey()).append("')")
                    .append(" AND source_name='").append(p.source()).append("' AND source_record_id='").append(p.externalId())
                    .append("' AND energy_method='").append(n.energyMethod()).append("' AND food_state='").append(n.state()).append("' AND basis_grams=100")
                    .append(" AND source_url='").append(p.sourceUrl()).append("' AND license_code='CC0-1.0' AND permission_verified=1");
                String[] columns={"kcal","protein_g","fat_g","carbs_g"};var values=Arrays.asList(n.kcal(),n.protein(),n.fat(),n.carbs());
                for(int i=0;i<4;i++) sql.append(" AND ").append(columns[i]).append(" <=> ").append(values.get(i)==null?"NULL":values.get(i).toPlainString());
                sql.append(" AND retrieved_at='").append(java.sql.Timestamp.from(p.retrievedAt())).append("'")
                    .append(" AND source_updated_at <=> ").append(p.updatedAt()==null?"NULL":"'"+java.sql.Timestamp.from(p.updatedAt())+"'").append(";\n");
            }
            sql.append("ROLLBACK; -- Deliberately not COMMIT\n");rollbackOut.write(sql.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
        }
        System.out.println("DATA05 scoped execution complete; private receipt written; no rollback executed");
    }
}
