package com.foodai.backend.datafoundation;

import java.sql.*;
import java.time.*;
import java.util.*;
import javax.sql.DataSource;
import org.springframework.jdbc.core.*;
import org.springframework.jdbc.support.JdbcUtils;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import static com.foodai.backend.datafoundation.DataModel.*;

/** Internal opt-in recipe transactions; no component, endpoint, startup task or automatic retry. */
public final class RecipeBatchImporter {
    static final List<String> TABLES=List.of("ingredients","nutrition_references","ingredient_reference_prices","recipes","recipe_ingredients","recipe_steps");
    private final JdbcTemplate jdbc;private final TransactionTemplate tx;private final Clock clock;
    static void require(boolean value){if(!value)throw new IllegalStateException("DATA07 guard/conflict rejected");}
    public record Snapshot(Map<String,List<Map<String,Object>>> tables) {
        public Snapshot {
            var copy=new LinkedHashMap<String,List<Map<String,Object>>>();
            tables.forEach((k,v)->copy.put(k,v.stream().map(r->Collections.unmodifiableMap(new TreeMap<>(r))).toList()));tables=Collections.unmodifiableMap(copy);
        }
        public String digest(){var all=new ArrayList<Map<String,Object>>();for(String t:TABLES){all.add(Map.of("table",t));all.addAll(tables.get(t));}return NutritionBatchImporter.hash(all);}
    }
    public record Permit(boolean approved,String operation,Instant expiresAt,NutritionBatchImporter.Identity identity,
                         String manifestHash,String contextHash,String approvalPin,String backupHash,String beforeHash,
                         List<String> keys,int maxNewRecipes,String receiptHash) {
        public Permit {keys=List.copyOf(keys);}
        void validate(Clock clock,String mode){
            require(approved && mode.equals(operation) && expiresAt!=null && clock.instant().isBefore(expiresAt) && expiresAt.isBefore(clock.instant().plusSeconds(86400)) && identity!=null);
            for(String hash:List.of(manifestHash,contextHash,approvalPin,backupHash,beforeHash))require(hash.matches("[0-9a-f]{64}"));
            require(!keys.isEmpty()&&keys.size()<=5&&new HashSet<>(keys).size()==keys.size()&&maxNewRecipes>=0&&maxNewRecipes<=keys.size());
            if(mode.equals("ROLLBACK"))require(receiptHash!=null&&receiptHash.matches("[0-9a-f]{64}"));
        }
    }
    public record Owned(long id,String key,List<Long> lineIds,List<Long> stepIds,String rowHash) {
        public Owned {lineIds=List.copyOf(lineIds);stepIds=List.copyOf(stepIds);}
    }
    public record Receipt(String manifestHash,List<String> keys,List<Owned> owned,int unchanged,String beforeHash,String afterHash) {
        public Receipt { keys=List.copyOf(keys);owned=List.copyOf(owned); }
        public String digest(){return ReferenceRecipePreparation.contentHash(new tools.jackson.databind.ObjectMapper().valueToTree(this));}
    }
    public RecipeBatchImporter(DataSource source,Clock clock){this(new JdbcTemplate(source),new TransactionTemplate(new DataSourceTransactionManager(source)),clock);}
    RecipeBatchImporter(JdbcTemplate jdbc,TransactionTemplate tx,Clock clock){this.jdbc=jdbc;this.tx=tx;this.clock=clock;tx.setTimeout(30);}
    void guard(NutritionBatchImporter.Identity expected){
        jdbc.execute((ConnectionCallback<Void>) c->{DataRepository.guard(c);
            require(c.getMetaData().getURL().contains("serverTimezone=UTC"));
            try(var s=c.createStatement();var r=s.executeQuery("SELECT @@hostname,@@server_uuid,CURRENT_USER(),CAST(CURRENT_ROLE() AS CHAR),@@mandatory_roles")){
                require(r.next()&&expected.hostname().equals(r.getString(1))&&expected.uuid().equals(r.getString(2))&&expected.principal().equals(r.getString(3))&&"NONE".equals(r.getString(4))&&"".equals(r.getString(5)));}
            return null;});
        require(jdbc.queryForList("SELECT owner FROM _phase1_scope",String.class).equals(List.of(expected.owner())));
        for(String table:TABLES){
            require(jdbc.queryForObject("SELECT COUNT(*) FROM INFORMATION_SCHEMA.TABLES WHERE TABLE_SCHEMA='foodai_staging' AND TABLE_NAME=? AND ENGINE='InnoDB' AND TABLE_TYPE='BASE TABLE'",Integer.class,table)==1);
            require(jdbc.queryForObject("SELECT COUNT(*) FROM INFORMATION_SCHEMA.TRIGGERS WHERE TRIGGER_SCHEMA='foodai_staging' AND EVENT_OBJECT_TABLE=?",Integer.class,table)==0);
        }
        // Any unexpected inbound reference could cascade or outlive our ownership: fail closed.
        require(jdbc.queryForObject("SELECT COUNT(*) FROM INFORMATION_SCHEMA.KEY_COLUMN_USAGE WHERE REFERENCED_TABLE_SCHEMA='foodai_staging' AND REFERENCED_TABLE_NAME IN ('recipes','recipe_ingredients','recipe_steps') AND NOT (REFERENCED_TABLE_NAME='recipes' AND TABLE_SCHEMA='foodai_staging' AND TABLE_NAME IN ('recipe_ingredients','recipe_steps') AND COLUMN_NAME='recipe_id' AND REFERENCED_COLUMN_NAME='id')",Integer.class)==0);
    }
    List<Map<String,Object>> rows(String table){
        require(TABLES.contains(table));
        String zone=table.equals("ingredients")||table.equals("nutrition_references")?"Asia/Ho_Chi_Minh":"UTC";
        return jdbc.query("SELECT * FROM "+table+" ORDER BY id",(rs,n)->{
            var row=new TreeMap<String,Object>();var md=rs.getMetaData();
            for(int i=1;i<=md.getColumnCount();i++){
                Object v=JdbcUtils.getResultSetValue(rs,i);
                if(v instanceof Timestamp||v instanceof LocalDateTime){var time=rs.getTimestamp(i,Calendar.getInstance(TimeZone.getTimeZone(zone)));require(time!=null);v=time.toInstant();}
                row.put(md.getColumnLabel(i),v==null?null:v.toString());
            }return row;});
    }
    Snapshot snapshot(){var data=new LinkedHashMap<String,List<Map<String,Object>>>();for(String table:TABLES)data.put(table,rows(table));return new Snapshot(data);}
    private void lock(){jdbc.queryForList("SELECT id FROM recipes ORDER BY id FOR UPDATE");}
    private void before(RecipeCatalogPreparation.Prepared prepared,Permit p,Snapshot before){
        require(p.manifestHash().equals(prepared.manifestHash())&&p.contextHash().equals(prepared.contextHash())&&p.beforeHash().equals(before.digest()));
        require(NutritionBatchImporter.hash(before.tables().get("ingredients")).equals(prepared.ingredientsHash())&&NutritionBatchImporter.hash(before.tables().get("nutrition_references")).equals(prepared.nutritionHash()));
        require(prepared.recipes().stream().map(Recipe::key).toList().containsAll(p.keys()));
    }
    public Snapshot inspect(NutritionBatchImporter.Identity identity){return tx.execute(s->{guard(identity);return snapshot();});}
    public Receipt apply(RecipeCatalogPreparation.Prepared prepared,byte[] approval,String trustedPin,Permit p){
        RecipeCatalogPreparation.authority(prepared,approval,trustedPin);p.validate(clock,"APPLY");require(trustedPin.equals(p.approvalPin()));
        return tx.execute(status->{guard(p.identity());lock();var before=snapshot();before(prepared,p,before);
            var owned=new ArrayList<Owned>();int unchanged=0;
            for(var recipe:prepared.recipes().stream().filter(r->p.keys().contains(r.key())).sorted(Comparator.comparing(Recipe::key)).toList()){
                p.validate(clock,"APPLY");var found=rows("recipes").stream().filter(r->recipe.key().equals(r.get("recipe_key"))).toList();require(found.size()<=1);
                if(!found.isEmpty()){require(same(recipe,found.getFirst()));unchanged++;continue;}
                require(owned.size()<p.maxNewRecipes());
                require(rows("recipes").stream().noneMatch(r->BulkNutritionPreparation.normalize(recipe.title()).equals(BulkNutritionPreparation.normalize(r.get("title").toString()))));
                require(rows("recipes").stream().filter(r->"PUBLISHED".equals(r.get("status"))).count()<30);
                // The outer Spring transaction binds the same JdbcTemplate connection for all inserts.
                long id=new DataRepository(jdbc).importRecipe(recipe);
                require(jdbc.update("UPDATE recipes SET status='PUBLISHED' WHERE id=? AND recipe_key=? AND status='DRAFT' AND source_name=? AND source_record_id=?",id,recipe.key(),recipe.provenance().source(),recipe.provenance().externalId())==1);
                var actual=rows("recipes").stream().filter(r->id(r)==id).findFirst().orElseThrow();require(same(recipe,actual));
                var lines=children("recipe_ingredients",id);var steps=children("recipe_steps",id);
                owned.add(new Owned(id,recipe.key(),lines.stream().map(RecipeBatchImporter::id).toList(),steps.stream().map(RecipeBatchImporter::id).toList(),recipeHash(actual,lines,steps)));
            }
            var after=snapshot();preserve(before,after,owned);guard(p.identity());p.validate(clock,"APPLY");
            return new Receipt(prepared.manifestHash(),p.keys(),owned,unchanged,before.digest(),after.digest());
        });
    }
    static long id(Map<String,Object> r){return Long.parseLong(r.get("id").toString());}
    List<Map<String,Object>> children(String table,long recipe){return rows(table).stream().filter(r->Long.parseLong(r.get("recipe_id").toString())==recipe).toList();}
    static String recipeHash(Map<String,Object> recipe,List<Map<String,Object>> lines,List<Map<String,Object>> steps){var all=new ArrayList<Map<String,Object>>();all.add(recipe);all.addAll(lines);all.addAll(steps);return NutritionBatchImporter.hash(all);}
    boolean same(Recipe recipe,Map<String,Object> row){
        var p=recipe.provenance();long id=id(row);
        if(!"PUBLISHED".equals(row.get("status"))||!recipe.title().equals(row.get("title"))||row.get("food_id")!=null||new java.math.BigDecimal(row.get("yield_servings").toString()).compareTo(recipe.servings())!=0)return false;
        if(!p.source().equals(row.get("source_name"))||!p.externalId().equals(row.get("source_record_id"))||!p.sourceUrl().equals(row.get("source_url"))||!p.license().equals(row.get("license_code"))||!"true".equals(row.get("permission_verified"))||row.get("source_updated_at")!=null||!p.retrievedAt().toString().equals(row.get("retrieved_at")))return false;
        var ingredients=rows("ingredients");var lines=children("recipe_ingredients",id);if(lines.size()!=recipe.ingredients().size())return false;
        for(int i=0;i<lines.size();i++){
            var line=lines.get(i);var expected=recipe.ingredients().get(i);var ingredient=ingredients.stream().filter(r->id(r)==Long.parseLong(line.get("ingredient_id").toString())).findFirst().orElseThrow();
            if(!expected.ingredientKey().equals(ingredient.get("ingredient_key"))||!expected.unit().name().equals(line.get("unit_code"))||new java.math.BigDecimal(line.get("quantity").toString()).compareTo(expected.quantity())!=0)return false;
        }
        var steps=children("recipe_steps",id).stream().sorted(Comparator.comparingInt(r->Integer.parseInt(r.get("step_number").toString()))).toList();
        for(int i=0;i<steps.size();i++)if(Integer.parseInt(steps.get(i).get("step_number").toString())!=i+1)return false;
        return steps.stream().map(r->r.get("instruction").toString()).toList().equals(recipe.steps());
    }
    static void preserve(Snapshot before,Snapshot after,List<Owned> owned){
        Set<Long> recipes=new HashSet<>(),lines=new HashSet<>(),steps=new HashSet<>();for(var o:owned){recipes.add(o.id());lines.addAll(o.lineIds());steps.addAll(o.stepIds());}
        for(String table:TABLES){Set<Long> excluded=table.equals("recipes")?recipes:table.equals("recipe_ingredients")?lines:table.equals("recipe_steps")?steps:Set.of();
            var kept=after.tables().get(table).stream().filter(r->!excluded.contains(id(r))).toList();require(NutritionBatchImporter.hash(kept).equals(NutritionBatchImporter.hash(before.tables().get(table))));}
    }
    public void rollback(RecipeCatalogPreparation.Prepared prepared,byte[] approval,String pin,Permit p,Receipt receipt){
        RecipeCatalogPreparation.authority(prepared,approval,pin);p.validate(clock,"ROLLBACK");require(pin.equals(p.approvalPin())&&receipt.digest().equals(p.receiptHash())&&receipt.manifestHash().equals(p.manifestHash())&&receipt.keys().equals(p.keys())&&!receipt.owned().isEmpty());
        require(receipt.owned().size()<=5&&receipt.owned().stream().allMatch(o->p.keys().contains(o.key())));
        tx.execute(s->{guard(p.identity());lock();var before=snapshot();before(prepared,p,before);
            var ids=new HashSet<Long>();
            for(var o:receipt.owned()){
                require(ids.add(o.id()));var row=rows("recipes").stream().filter(r->id(r)==o.id()&&o.key().equals(r.get("recipe_key"))).findFirst().orElseThrow();
                var lines=children("recipe_ingredients",o.id());var steps=children("recipe_steps",o.id());
                require(lines.stream().map(RecipeBatchImporter::id).toList().equals(o.lineIds())&&steps.stream().map(RecipeBatchImporter::id).toList().equals(o.stepIds())&&recipeHash(row,lines,steps).equals(o.rowHash()));
                require(jdbc.update("DELETE FROM recipe_steps WHERE recipe_id=?",o.id())==o.stepIds().size());
                require(jdbc.update("DELETE FROM recipe_ingredients WHERE recipe_id=?",o.id())==o.lineIds().size());
                require(jdbc.update("DELETE FROM recipes WHERE id=? AND recipe_key=?",o.id(),o.key())==1);p.validate(clock,"ROLLBACK");
            }
            var after=snapshot();require(after.digest().equals(receipt.beforeHash()));guard(p.identity());return null;
        });
    }
}
