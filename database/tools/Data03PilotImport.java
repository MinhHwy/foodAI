import com.foodai.backend.datafoundation.*;
import static com.foodai.backend.datafoundation.DataModel.*;
import tools.jackson.databind.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.*;
import org.springframework.transaction.support.TransactionTemplate;
import java.nio.file.*;
import java.time.Instant;
import java.math.BigDecimal;
import java.util.*;

/** Trusted, reviewed CC-BY pilot only. No remote data calls or existing-table updates. */
public class Data03PilotImport {
    private static void require(boolean value) { if(!value) throw new IllegalStateException("DATA03 document or ownership mismatch"); }
    private static Provenance provenance(JsonNode document,String id) {
        require(document.path("source").path("permissionVerified").asBoolean());
        return new Provenance(document.path("sourceName").asString(),id,document.path("sourceUrl").asString(),
                document.path("license").asString(),true,null,Instant.parse(document.path("retrievedAt").asString()));
    }
    public static void main(String[] args) {
        try { run(args); }
        catch(Exception ignored) { System.err.println("DATA03 BLOCKED: validation/import failed; private diagnostics suppressed"); System.exit(1); }
    }
    private static void run(String[] args) throws Exception {
        require(args.length==1 && "true".equals(System.getenv("DATA03_APPLY")));
        JsonNode document=new ObjectMapper().readTree(Files.readAllBytes(Path.of(args[0])));
        require("DATA03_SAPA_2024_V1".equals(document.path("pilotId").asString()));
        require("CC-BY-4.0".equals(document.path("license").asString()));
        List<Ingredient> ingredients=new ArrayList<>();
        for(var row:document.path("ingredients")) {
            var value=new Ingredient(row.path("key").asString(),row.path("name").asString(),FoodState.valueOf(row.path("state").asString()),provenance(document,row.path("sourceId").asString()));
            value.validate(); require(value.key().startsWith("data03-")); ingredients.add(value);
        }
        List<Recipe> recipes=new ArrayList<>();
        for(var row:document.path("recipes")) {
            require(row.path("foodId").isNull());
            List<RecipeLine> lines=new ArrayList<>();List<String> steps=new ArrayList<>();
            for(var line:row.path("lines")) lines.add(new RecipeLine(line.path("ingredientKey").asString(),new BigDecimal(line.path("quantity").toString()),Unit.valueOf(line.path("unit").asString())));
            for(var step:row.path("steps")) steps.add(step.asString());
            var recipe=new Recipe(row.path("key").asString(),null,row.path("title").asString(),new BigDecimal(row.path("servings").toString()),lines,steps,provenance(document,row.path("sourceId").asString()));
            recipe.validate();require(recipe.key().startsWith("data03-"));recipes.add(recipe);
        }
        require(ingredients.size()==2 && recipes.size()==1);
        var ds=new DriverManagerDataSource("jdbc:mysql://127.0.0.1:3306/foodai_staging?useUnicode=true&characterEncoding=UTF-8&serverTimezone=UTC",
                System.getenv("DATA03_DB_USER"),System.getenv("DATA03_DB_PASSWORD"));
        var jdbc=new JdbcTemplate(ds);var repository=new DataRepository(jdbc);
        new TransactionTemplate(new DataSourceTransactionManager(ds)).execute(transaction -> {
            for(var ingredient:ingredients) {
                List<Map<String,Object>> found=jdbc.queryForList("SELECT * FROM ingredients WHERE ingredient_key=?",ingredient.key());
                if(found.isEmpty()) repository.importIngredient(ingredient);
                else {
                    require(found.size()==1);var row=found.getFirst();
                    require(ingredient.name().equals(row.get("name_vi")) && ingredient.state().name().equals(row.get("food_state")));
                    verifySource(row,ingredient.provenance());
                }
            }
            for(var recipe:recipes) {
                List<Map<String,Object>> found=jdbc.queryForList("SELECT * FROM recipes WHERE recipe_key=?",recipe.key());
                long id;
                if(found.isEmpty()) id=repository.importRecipe(recipe);
                else {
                    require(found.size()==1);var row=found.getFirst();id=((Number)row.get("id")).longValue();
                    require(recipe.title().equals(row.get("title")) && row.get("food_id")==null);
                    require(recipe.servings().compareTo((BigDecimal)row.get("yield_servings"))==0);
                    require(Set.of("DRAFT","PUBLISHED").contains(row.get("status"))); verifySource(row,recipe.provenance());
                    var stored=jdbc.queryForList("SELECT i.ingredient_key,ri.quantity,ri.unit_code FROM recipe_ingredients ri JOIN ingredients i ON i.id=ri.ingredient_id WHERE ri.recipe_id=? ORDER BY ri.id",id);
                    require(stored.size()==recipe.ingredients().size());
                    for(int i=0;i<stored.size();i++) {
                        var line=recipe.ingredients().get(i);var saved=stored.get(i);
                        require(line.ingredientKey().equals(saved.get("ingredient_key")) && line.unit().name().equals(saved.get("unit_code")) && line.quantity().compareTo((BigDecimal)saved.get("quantity"))==0);
                    }
                    require(recipe.steps().equals(jdbc.query("SELECT instruction FROM recipe_steps WHERE recipe_id=? ORDER BY step_number",(r,n)->r.getString(1),id)));
                }
                // Publication only of the exact reviewed, owned pilot document; never legacy foods.
                jdbc.update("UPDATE recipes SET status='PUBLISHED' WHERE id=? AND recipe_key=? AND status='DRAFT' AND source_name=? AND source_record_id=? AND permission_verified=1",
                        id,recipe.key(),recipe.provenance().source(),recipe.provenance().externalId());
            }
            return null;
        });
        System.out.println("DATA03 PASS: reviewed pilot present; no nutrition or prices imported");
    }
    private static void verifySource(Map<String,Object> row,Provenance source) {
        Object permission=row.get("permission_verified");
        require(Boolean.TRUE.equals(permission) || permission instanceof Number n && n.intValue()==1);
        require(source.source().equals(row.get("source_name")) && source.externalId().equals(row.get("source_record_id"))
                && source.sourceUrl().equals(row.get("source_url")) && source.license().equals(row.get("license_code")));
    }
}
