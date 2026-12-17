import com.foodai.backend.datafoundation.*;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import tools.jackson.databind.*;
import java.nio.file.*;
import java.time.*;
import java.security.MessageDigest;
import java.util.*;

/** Local explicit CLI. No Spring startup hook, credential fallback, retry or HTTP endpoint. */
public class Data06NutritionImport {
    static void require(boolean value) { if(!value)throw new IllegalArgumentException("DATA06 permit/evidence rejected"); }
    static String hash(byte[] value)throws Exception {return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value));}
    static String env(String name) {String value=System.getenv(name);require(value!=null&&!value.isBlank());return value;}
    public static void main(String[] args) {
        try {run(args);}catch(Exception failure){System.err.println("DATA06 BLOCKED: "+failure.getClass().getSimpleName()+"; private details suppressed");System.exit(2);}
    }
    static void run(String[] args)throws Exception {
        require(args.length==2||args.length==4);var mapper=new ObjectMapper();
        String mode=args[0];require(Set.of("--validate","--inspect-staging","--apply","--rollback").contains(mode));
        byte[] payload=Files.readAllBytes(Path.of(args[1]));JsonNode document=mapper.readTree(payload);
        // Receipt pin is supplied out-of-band by the Owner-controlled invocation, never payload/auth JSON.
        String receiptPin=env("DATA06_APPROVAL_RECEIPT_SHA256");
        var context=ReferenceRecipePreparation.ApprovedDefinitions.fromTrusted(
            Files.readAllBytes(Path.of(env("DATA06_PROPOSAL_PATH"))),Files.readAllBytes(Path.of(env("DATA06_APPROVED_DEFINITIONS_PATH"))),
            Files.readAllBytes(Path.of(env("DATA06_APPROVED_SUBSET_PATH"))),Files.readAllBytes(Path.of(env("DATA06_APPROVAL_RECEIPT_PATH"))),receiptPin);
        List<BulkNutritionPreparation.Entry> entries=null;
        if(!mode.equals("--rollback"))entries=BulkNutritionPreparation.reviewed(document,context);
        if(mode.equals("--validate")) {require(args.length==2);System.out.println("DATA06 OFFLINE VALIDATED; entries="+entries.size()+"; databaseAccess=false");return;}
        require(args.length==4);Path output=Path.of(args[3]);require(!Files.exists(output));
        var auth=mapper.readTree(Files.readAllBytes(Path.of(args[2])));
        require("DATA-06".equals(auth.path("task").asString())&&auth.path("approved").isBoolean()&&auth.path("approved").asBoolean(false)&&mode.equals(auth.path("operation").asString()));
        require(receiptPin.equals(auth.path("approvalReceiptSha256").asString()));
        byte[] identityBytes=Files.readAllBytes(Path.of(auth.path("identityEvidencePath").asString()));
        require(hash(identityBytes).equals(auth.path("identityEvidenceSha256").asString()));
        var expected=mapper.readTree(identityBytes).path("expected");
        require("127.0.0.1".equals(expected.path("host").asString())&&3306==expected.path("port").asInt()&&"foodai_staging".equals(expected.path("database").asString()));
        var permit=mapper.treeToValue(auth.path("permit"),NutritionBatchImporter.BulkPermit.class);
        var identity=permit.base().identity();
        require(identity.hostname().equals(expected.path("hostname").asString())&&identity.uuid().equals(expected.path("serverUuid").asString())&&identity.owner().equals(expected.path("owner").asString()));
        permit.base().validate(Clock.systemUTC());
        NutritionBatchImporter.BulkReceipt rollback=null;
        if(mode.equals("--rollback")) {
            rollback=mapper.treeToValue(document,NutritionBatchImporter.BulkReceipt.class);
            require(hash(payload).equals(auth.path("receiptFileSha256").asString())&&rollback.digest().equals(permit.receiptHash()));
        } else require(hash(payload).equals(permit.base().subsetHash())&&permit.base().subsetHash().equals(permit.base().expectedSubsetHash()));
        if(!mode.equals("--inspect-staging")) {
            byte[] backupBytes=Files.readAllBytes(Path.of(auth.path("backupPath").asString()));
            require(hash(backupBytes).equals(permit.base().backupHash()));
            var backup=mapper.treeToValue(mapper.readTree(backupBytes),NutritionBatchImporter.BulkSnapshot.class);
            require(backup.identity().equals(identity)&&!backup.createdAt().isAfter(Instant.now())&&backup.createdAt().isAfter(Instant.now().minus(Duration.ofHours(24))));
            require(NutritionBatchImporter.hash(backup.ingredients()).equals(permit.ingredientsBeforeHash())&&NutritionBatchImporter.hash(backup.nutrition()).equals(permit.base().nutritionBeforeHash())&&backup.recipesHash().equals(permit.recipesBeforeHash())&&backup.dependenciesHash().equals(permit.base().dependenciesBeforeHash()));
        }
        String url=env("DATA06_DB_URL");
        require(url.startsWith("jdbc:mysql://127.0.0.1:3306/foodai_staging?")&&url.contains("requireSSL=true")&&url.contains("useSSL=true"));
        // Parse strictly: no URL authority/path ambiguity or another schema via parameters.
        var uri=java.net.URI.create(url.substring(5));require(uri.getHost().equals("127.0.0.1")&&uri.getPort()==3306&&uri.getPath().equals("/foodai_staging")&&uri.getUserInfo()==null&&uri.getFragment()==null);
        var source=new DriverManagerDataSource(url,env("DATA06_DB_USERNAME"),env("DATA06_DB_PASSWORD"));
        var importer=new NutritionBatchImporter(source,Clock.systemUTC());
        // Reserve output before any transaction. Never overwrite or automatically retry a committed apply.
        try(var stream=Files.newOutputStream(output,StandardOpenOption.CREATE_NEW)) {
            Object result;
            if(mode.equals("--inspect-staging")) {require(permit.operation().equals("INSPECT"));result=importer.inspectBulk(permit.base());}
            else if(mode.equals("--apply"))result=importer.executeBulk(entries,permit);
            else {importer.rollbackBulk(rollback,permit);result=Map.of("result","ROLLED_BACK","receiptDigest",rollback.digest());}
            stream.write(mapper.writerWithDefaultPrettyPrinter().writeValueAsBytes(result));
        }
        System.out.println("DATA06 "+mode+" COMPLETE; inspect immutable output before any next operation");
    }
}
