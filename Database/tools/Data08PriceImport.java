import com.foodai.backend.datafoundation.*;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import tools.jackson.databind.*;
import java.nio.file.*;
import java.time.*;
import java.util.*;

/** Internal opt-in CLI. Never obtains credentials for offline validation or unapproved data. */
public class Data08PriceImport {
    static void require(boolean ok){if(!ok)throw new IllegalArgumentException("DATA08 authority/permit rejected");}
    static String env(String key){var value=System.getenv(key);require(value!=null&&!value.isBlank());return value;}
    public static void main(String[] args){try{run(args);}catch(Exception error){System.err.println("DATA08 BLOCKED: "+error.getClass().getSimpleName()+"; private details suppressed");System.exit(2);}}
    static void run(String[] args)throws Exception{
        byte[] registry=null;
        if(args.length>=5&&args[3].equals("--registry")){
            registry=Files.readAllBytes(Path.of(args[4]));var normalized=new ArrayList<String>(Arrays.asList(args));normalized.subList(3,5).clear();args=normalized.toArray(String[]::new);
        }
        require(args.length==3||args.length==5);String mode=args[0];require(Set.of("--validate","--validate-receipt","--validate-recovery-receipt","--inspect-staging","--apply","--rollback").contains(mode));
        var document=Files.readAllBytes(Path.of(args[1]));var context=Files.readAllBytes(Path.of(args[2]));
        boolean recovery=mode.equals("--rollback")||mode.equals("--validate-recovery-receipt");
        var prepared=recovery?PriceCatalogPreparation.parseForRecovery(document,context,registry,Clock.systemUTC()):PriceCatalogPreparation.parse(document,context,registry,Clock.systemUTC());var mapper=new ObjectMapper();
        if(mode.equals("--validate-receipt")||mode.equals("--validate-recovery-receipt")){
            require(args.length==5);var selected=PriceCatalogPreparation.authority(prepared,Files.readAllBytes(Path.of(args[3])),args[4]);
            System.out.println("DATA08 OFFLINE RECEIPT VALIDATED; selected="+selected.size()+"; recoveryOnly="+prepared.recoveryOnly()+"; databaseAccess=false");return;
        }
        if(mode.equals("--validate")){
            require(args.length==3);System.out.println("DATA08 OFFLINE VALIDATED; targets="+prepared.targetHashes().size()+"; proposedPoints="+prepared.points().size()+"; rangeRecords="+prepared.ranges().size()+"; "+(prepared.points().isEmpty()?"NO_APPROVED_QUOTES":"OWNER_APPROVAL_REQUIRED")+"; databaseAccess=false");return;
        }
        require(!prepared.points().isEmpty()); // Empty/interval-only catalogs stop before any credential or receipt input.
        require(args.length==5);Path output=Path.of(args[4]);require(!Files.exists(output));
        byte[] approval=Files.readAllBytes(Path.of(env("DATA08_OWNER_RECEIPT_PATH")));String pin=env("DATA08_OWNER_RECEIPT_SHA256");
        var selected=PriceCatalogPreparation.authority(prepared,approval,pin);
        var auth=mapper.readTree(Files.readAllBytes(Path.of(args[3])));
        require((prepared.version()==3?"FEATURE-COMPLETION-01":"DATA-08").equals(auth.path("task").asString())&&auth.path("approved").isBoolean()&&auth.path("approved").asBoolean()&&mode.equals(auth.path("operation").asString()));
        Instant expiry=Instant.parse(auth.path("expiresAt").asString());require(Instant.now().isBefore(expiry)&&expiry.isBefore(Instant.now().plus(Duration.ofDays(1))));
        byte[] expectedBytes=Files.readAllBytes(Path.of(auth.path("identityEvidencePath").asString()));
        require(ReferenceRecipePreparation.bytesHash(expectedBytes).equals(auth.path("identityEvidenceSha256").asString()));
        var expected=mapper.readTree(expectedBytes).path("expected");
        require("127.0.0.1".equals(expected.path("host").asString())&&expected.path("port").asInt()==3306&&"foodai_staging".equals(expected.path("database").asString()));
        var identity=mapper.treeToValue(auth.path("identity"),NutritionBatchImporter.Identity.class);
        require(identity.hostname().equals(expected.path("hostname").asString())&&identity.uuid().equals(expected.path("serverUuid").asString())&&identity.owner().equals(expected.path("owner").asString())&&identity.principal().equals(expected.path("principal").asString()));
        PriceBatchImporter.Permit permit=null;PriceBatchImporter.Receipt receipt=null;
        if(!mode.equals("--inspect-staging")){
            permit=mapper.treeToValue(auth.path("permit"),PriceBatchImporter.Permit.class);
            require(permit.identity().equals(identity)&&permit.expiresAt().equals(expiry)&&permit.documentHash().equals(prepared.documentHash())&&permit.contextHash().equals(prepared.contextHash())&&permit.approvalPin().equals(pin));
            require(selected.containsAll(permit.ids())&&!permit.ids().isEmpty());
            byte[] backup=Files.readAllBytes(Path.of(auth.path("backupPath").asString()));require(ReferenceRecipePreparation.bytesHash(backup).equals(permit.backupHash()));
            var saved=mapper.readTree(backup);require(mapper.treeToValue(saved.path("identity"),NutritionBatchImporter.Identity.class).equals(identity));
            Instant created=Instant.parse(saved.path("createdAt").asString());require(!created.isAfter(Instant.now())&&created.isAfter(Instant.now().minus(Duration.ofDays(1))));
            require(mapper.treeToValue(saved.path("snapshot"),RecipeBatchImporter.Snapshot.class).digest().equals(permit.beforeHash()));
            if(mode.equals("--rollback")){
                byte[] bytes=Files.readAllBytes(Path.of(auth.path("receiptPath").asString()));require(ReferenceRecipePreparation.bytesHash(bytes).equals(auth.path("receiptFileSha256").asString()));
                receipt=mapper.readValue(bytes,PriceBatchImporter.Receipt.class);require(receipt.digest().equals(permit.receiptHash()));
            }
        }
        // No source/credential fallback. Existing recipe/price UTC convention remains intact.
        var ds=new DriverManagerDataSource("jdbc:mysql://127.0.0.1:3306/foodai_staging?serverTimezone=UTC&useUnicode=true&characterEncoding=UTF-8&useSSL=true&requireSSL=true&connectTimeout=5000&socketTimeout=20000",env("DATA08_DB_USERNAME"),env("DATA08_DB_PASSWORD"));
        var importer=new PriceBatchImporter(ds,Clock.systemUTC());
        try(var stream=Files.newOutputStream(output,StandardOpenOption.CREATE_NEW)){
            Object value;
            if(mode.equals("--inspect-staging"))value=Map.of("identity",identity,"createdAt",Instant.now(),"snapshot",importer.inspect(identity,prepared.version()));
            else if(mode.equals("--apply"))value=importer.apply(prepared,approval,pin,permit);
            else{importer.rollback(prepared,approval,pin,permit,receipt);value=Map.of("result","OWNED_PRICE_RECOVERY_COMPLETE","receiptDigest",receipt.digest());}
            stream.write(mapper.writerWithDefaultPrettyPrinter().writeValueAsBytes(value));
        }
        System.out.println("DATA08 "+mode+" COMPLETE; reconcile immutable receipt before next operation");
    }
}
