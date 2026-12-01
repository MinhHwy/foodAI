import com.foodai.backend.datafoundation.*;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import tools.jackson.databind.*;
import java.nio.file.*;
import java.time.*;
import java.util.*;

/** Explicit internal recipe CLI. Offline by default, no credential fallback or retry. */
public class Data07RecipeImport {
    static void require(boolean ok){if(!ok)throw new IllegalArgumentException("DATA07 authority/permit rejected");}
    static String env(String key){String v=System.getenv(key);require(v!=null&&!v.isBlank());return v;}
    public static void main(String[] args){try{run(args);}catch(Exception e){System.err.println("DATA07 BLOCKED: "+e.getClass().getSimpleName()+"; private details suppressed");System.exit(2);}}
    static void run(String[] args)throws Exception{
        require(args.length==3||args.length==5);String mode=args[0];require(Set.of("--validate","--inspect-staging","--apply","--rollback").contains(mode));
        byte[] document=Files.readAllBytes(Path.of(args[1])),context=Files.readAllBytes(Path.of(args[2]));
        var prepared=RecipeCatalogPreparation.parse(document,context);var mapper=new ObjectMapper();
        if(mode.equals("--validate")){require(args.length==3);System.out.println("DATA07 OFFLINE VALIDATED; recipes="+prepared.recipes().size()+"; databaseAccess=false; recipeApproval=false");return;}
        require(args.length==5);Path output=Path.of(args[4]);require(!Files.exists(output));
        byte[] approval=Files.readAllBytes(Path.of(env("DATA07_OWNER_RECEIPT_PATH")));String pin=env("DATA07_OWNER_RECEIPT_SHA256");RecipeCatalogPreparation.authority(prepared,approval,pin);
        var auth=mapper.readTree(Files.readAllBytes(Path.of(args[3])));
        require("DATA-07".equals(auth.path("task").asString())&&auth.path("approved").isBoolean()&&auth.path("approved").asBoolean()&&mode.equals(auth.path("operation").asString()));
        Instant expiry=Instant.parse(auth.path("expiresAt").asString());require(Instant.now().isBefore(expiry)&&expiry.isBefore(Instant.now().plusSeconds(86400)));
        byte[] expectedBytes=Files.readAllBytes(Path.of(auth.path("identityEvidencePath").asString()));require(ReferenceRecipePreparation.bytesHash(expectedBytes).equals(auth.path("identityEvidenceSha256").asString()));
        var expected=mapper.readTree(expectedBytes).path("expected");require("127.0.0.1".equals(expected.path("host").asString())&&expected.path("port").asInt()==3306&&"foodai_staging".equals(expected.path("database").asString()));
        var identity=mapper.treeToValue(auth.path("identity"),NutritionBatchImporter.Identity.class);
        require(identity.hostname().equals(expected.path("hostname").asString())&&identity.uuid().equals(expected.path("serverUuid").asString())&&identity.owner().equals(expected.path("owner").asString())&&identity.principal().equals(expected.path("principal").asString()));
        RecipeBatchImporter.Permit permit=null;RecipeBatchImporter.Receipt receipt=null;
        if(!mode.equals("--inspect-staging")){
            permit=mapper.treeToValue(auth.path("permit"),RecipeBatchImporter.Permit.class);
            require(permit.identity().equals(identity)&&permit.expiresAt().equals(expiry)&&permit.manifestHash().equals(prepared.manifestHash())&&permit.contextHash().equals(prepared.contextHash())&&permit.approvalPin().equals(pin));
            byte[] backup=Files.readAllBytes(Path.of(auth.path("backupPath").asString()));require(ReferenceRecipePreparation.bytesHash(backup).equals(permit.backupHash()));
            var saved=mapper.readTree(backup);require(mapper.treeToValue(saved.path("identity"),NutritionBatchImporter.Identity.class).equals(identity));
            Instant created=Instant.parse(saved.path("createdAt").asString());require(!created.isAfter(Instant.now())&&created.isAfter(Instant.now().minusSeconds(86400)));
            require(mapper.treeToValue(saved.path("snapshot"),RecipeBatchImporter.Snapshot.class).digest().equals(permit.beforeHash()));
            if(mode.equals("--rollback")){
                byte[] bytes=Files.readAllBytes(Path.of(auth.path("receiptPath").asString()));require(ReferenceRecipePreparation.bytesHash(bytes).equals(auth.path("receiptFileSha256").asString()));
                receipt=mapper.readValue(bytes,RecipeBatchImporter.Receipt.class);require(receipt.digest().equals(permit.receiptHash()));
            }
        }
        // UTC is the existing recipe writer convention. Ingredient/nutrition guards read their historical calendar separately.
        var source=new DriverManagerDataSource("jdbc:mysql://127.0.0.1:3306/foodai_staging?serverTimezone=UTC&useUnicode=true&characterEncoding=UTF-8&useSSL=true&requireSSL=true&connectTimeout=5000&socketTimeout=20000",env("DATA07_DB_USERNAME"),env("DATA07_DB_PASSWORD"));
        var importer=new RecipeBatchImporter(source,Clock.systemUTC());
        try(var stream=Files.newOutputStream(output,StandardOpenOption.CREATE_NEW)){
            Object result;
            if(mode.equals("--inspect-staging"))result=Map.of("identity",identity,"createdAt",Instant.now(),"snapshot",importer.inspect(identity));
            else if(mode.equals("--apply"))result=importer.apply(prepared,approval,pin,permit);
            else{importer.rollback(prepared,approval,pin,permit,receipt);result=Map.of("result","OWNED_RECOVERY_COMPLETE","receiptDigest",receipt.digest());}
            stream.write(mapper.writerWithDefaultPrettyPrinter().writeValueAsBytes(result));
        }
        System.out.println("DATA07 "+mode+" COMPLETE; reconcile immutable receipt before next operation");
    }
}
