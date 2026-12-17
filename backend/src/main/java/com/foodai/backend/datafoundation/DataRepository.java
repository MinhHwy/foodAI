package com.foodai.backend.datafoundation;

import java.net.URI;
import java.sql.*;
import java.util.*;
import org.springframework.jdbc.core.*;
import org.springframework.transaction.annotation.Transactional;
import static com.foodai.backend.datafoundation.DataModel.*;

/** Internal reviewed imports only; no HTTP write endpoint and no production write path. */
public class DataRepository {
    private final JdbcTemplate jdbc;
    private static final String SOURCE_COLUMNS="source_name,source_record_id,source_url,license_code,permission_verified,source_updated_at,retrieved_at";
    public DataRepository(JdbcTemplate jdbc) {
        this.jdbc=jdbc;
        jdbc.execute((ConnectionCallback<Void>) connection -> { guard(connection); return null; });
        // JDBC models are opt-in: validate their required columns before accepting any import.
        for (String sql:List.of(
                "SELECT ingredient_key,name_vi,food_state FROM ingredients WHERE 1=0",
                "SELECT recipe_key,food_id,title,yield_servings,status FROM recipes WHERE 1=0",
                "SELECT recipe_id,ingredient_id,quantity,unit_code FROM recipe_ingredients WHERE 1=0",
                "SELECT recipe_id,step_number,instruction FROM recipe_steps WHERE 1=0",
                "SELECT ingredient_id,basis_grams,kcal,protein_g,fat_g,carbs_g,energy_method FROM nutrition_references WHERE 1=0",
                "SELECT ingredient_id,amount,basis_quantity,unit_code,currency_code,region_code,observed_at,reference_only FROM ingredient_reference_prices WHERE 1=0")) jdbc.queryForList(sql);
        for (String table:List.of("ingredients","recipes","nutrition_references","ingredient_reference_prices"))
            jdbc.queryForList("SELECT "+SOURCE_COLUMNS+" FROM "+table+" WHERE 1=0");
    }
    static void guard(Connection connection) throws SQLException {
        URI endpoint=URI.create(connection.getMetaData().getURL().substring("jdbc:".length()));
        if (!"mysql".equals(endpoint.getScheme()) || !"127.0.0.1".equals(endpoint.getHost())
                || endpoint.getPort()!=3306 || !"/foodai_staging".equals(endpoint.getPath())) throw new IllegalStateException("DATA02 staging scope required");
        try (var statement=connection.createStatement();var rows=statement.executeQuery("SELECT DATABASE(), @@port")) {
            if (!rows.next() || !"foodai_staging".equals(rows.getString(1)) || rows.getInt(2)!=3306) throw new IllegalStateException("DATA02 database guard failed");
        }
    }
    private long insert(String table,String columns,List<Object> values,Provenance source) {
        source.validate();
        var args=new ArrayList<>(values);
        args.addAll(Arrays.asList(source.source(),source.externalId(),source.sourceUrl(),source.license(),true,
                source.updatedAt()==null ? null : Timestamp.from(source.updatedAt()),Timestamp.from(source.retrievedAt())));
        String sql="INSERT INTO "+table+" ("+columns+","+SOURCE_COLUMNS+") VALUES ("+String.join(",",Collections.nCopies(args.size(),"?"))+")";
        return jdbc.execute((ConnectionCallback<Long>) connection -> {
            guard(connection);
            try (var statement=connection.prepareStatement(sql,Statement.RETURN_GENERATED_KEYS)) {
                for (int i=0;i<args.size();i++) statement.setObject(i+1,args.get(i));
                statement.executeUpdate();
                try (var keys=statement.getGeneratedKeys()) { if (!keys.next()) throw new SQLException("Missing generated identity"); return keys.getLong(1); }
            }
        });
    }
    @Transactional public long importIngredient(Ingredient item) {
        item.validate();
        return insert("ingredients","ingredient_key,name_vi,food_state",List.of(item.key(),item.name(),item.state().name()),item.provenance());
    }
    @Transactional public long importRecipe(Recipe recipe) {
        recipe.validate();
        // Resolve all identities first: no guessed ingredient, food mapping or fuzzy lookup.
        List<Long> ids=recipe.ingredients().stream().map(line -> jdbc.queryForObject(
                "SELECT id FROM ingredients WHERE ingredient_key=?",Long.class,line.ingredientKey())).toList();
        long id=insert("recipes","recipe_key,food_id,title,yield_servings",Arrays.asList(recipe.key(),recipe.foodId(),recipe.title(),recipe.servings()),recipe.provenance());
        for (int i=0;i<ids.size();i++) {
            var line=recipe.ingredients().get(i);
            jdbc.update("INSERT INTO recipe_ingredients (recipe_id,ingredient_id,quantity,unit_code) VALUES (?,?,?,?)",id,ids.get(i),line.quantity(),line.unit().name());
        }
        for (int i=0;i<recipe.steps().size();i++) jdbc.update("INSERT INTO recipe_steps (recipe_id,step_number,instruction) VALUES (?,?,?)",id,i+1,recipe.steps().get(i));
        return id; // DRAFT only: publication is deliberately a separate future workflow.
    }
    @Transactional public long importNutrition(long ingredientId,Nutrition nutrition) {
        if (ingredientId<=0) throw invalid(); nutrition.validate();
        return insert("nutrition_references","ingredient_id,basis_grams,kcal,protein_g,fat_g,carbs_g,food_state,energy_method",
                Arrays.asList(ingredientId,100,nutrition.kcal(),nutrition.protein(),nutrition.fat(),nutrition.carbs(),nutrition.state().name(),nutrition.energyMethod()),nutrition.provenance());
    }
    @Transactional public long importPrice(long ingredientId,Price price) {
        if (ingredientId<=0) throw invalid(); price.validate();
        return insert("ingredient_reference_prices","ingredient_id,amount,basis_quantity,unit_code,currency_code,region_code,observed_at",
                List.of(ingredientId,price.amount(),price.basisQuantity(),price.unit().name(),price.currency(),price.region(),Timestamp.from(price.observedAt())),price.provenance());
    }
    @Transactional(readOnly=true) public List<Map<String,Object>> recipes() {
        return jdbc.queryForList("SELECT id,recipe_key,title,yield_servings,status FROM recipes ORDER BY id LIMIT 100");
    }
}
