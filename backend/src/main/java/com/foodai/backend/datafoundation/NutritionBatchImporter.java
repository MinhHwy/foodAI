package com.foodai.backend.datafoundation;

import java.math.BigDecimal;
import java.sql.*;
import java.time.*;
import java.util.*;
import javax.sql.DataSource;
import org.springframework.jdbc.core.*;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.support.JdbcUtils;
import org.springframework.transaction.support.TransactionTemplate;
import static com.foodai.backend.datafoundation.DataModel.*;

/** Explicit internal nutrition-only transaction. No Spring bean, startup hook or HTTP endpoint. */
public final class NutritionBatchImporter {
    public record Identity(String hostname, String uuid, String owner, String principal) {}
    public record Row(long id, String disposition, String ingredientKey) {}
    public record Receipt(List<Row> rows, String integrityScope, String beforeHash, String afterHash) {}
    public record Permit(boolean approved, Instant expiresAt, String batchId, String subsetHash,
                         String expectedSubsetHash, String backupHash, Identity identity,
                         String nutritionBeforeHash, String dependenciesBeforeHash) {
        public void validate(Clock clock) {
            require(approved && expiresAt!=null && clock.instant().isBefore(expiresAt)
                    && expiresAt.isBefore(clock.instant().plus(Duration.ofHours(24)))
                    && batchId!=null && batchId.matches("[a-zA-Z0-9_-]{1,80}")
                    && subsetHash!=null && subsetHash.matches("[0-9a-f]{64}") && subsetHash.equals(expectedSubsetHash)
                    && backupHash!=null && backupHash.matches("[0-9a-f]{64}") && identity!=null);
            require(nutritionBeforeHash!=null && nutritionBeforeHash.matches("[0-9a-f]{64}")
                    && dependenciesBeforeHash!=null && dependenciesBeforeHash.matches("[0-9a-f]{64}"));
            require(identity.hostname()!=null && !identity.hostname().isBlank() && identity.uuid()!=null && !identity.uuid().isBlank()
                    && identity.owner()!=null && !identity.owner().isBlank() && identity.principal()!=null && !identity.principal().isBlank());
        }
    }
    private final JdbcTemplate jdbc;
    private final TransactionTemplate transaction;
    private final Clock clock;
    private static void require(boolean ok) { if(!ok) throw new IllegalStateException("DATA05 guard/conflict blocked"); }
    public NutritionBatchImporter(DataSource source, Clock clock) {
        this.jdbc=new JdbcTemplate(source) {
            @Override protected RowMapper<Map<String,Object>> getColumnMapRowMapper() {
                return new ColumnMapRowMapper() {
                    @Override protected Object getColumnValue(ResultSet rs,int column) throws SQLException {
                        Object value=JdbcUtils.getResultSetValue(rs,column);
                        if(value instanceof Timestamp || value instanceof LocalDateTime) {
                            // Let JDBC apply its connection/calendar semantics, consistently with
                            // the existing Timestamp write path. Never guess a zone for LocalDateTime.
                            Timestamp typed=rs.getTimestamp(column);
                            if(typed==null) throw new SQLException("DATA05 inconsistent temporal column");
                            return typed.toInstant();
                        }
                        return value;
                    }
                };
            }
        };
        this.transaction=new TransactionTemplate(new DataSourceTransactionManager(source));this.clock=clock;
        transaction.setTimeout(30);
    }
    NutritionBatchImporter(JdbcTemplate jdbc,TransactionTemplate transaction,Clock clock) {
        this.jdbc=jdbc;this.transaction=transaction;this.clock=clock;
    }
    void guard(Identity expected) {
        jdbc.execute((ConnectionCallback<Void>) c->{
            DataRepository.guard(c);
            try(var s=c.createStatement();var r=s.executeQuery("SELECT @@hostname,@@server_uuid,CURRENT_USER(),CAST(CURRENT_ROLE() AS CHAR),@@mandatory_roles")) {
                require(r.next() && expected.hostname().equals(r.getString(1)) && expected.uuid().equals(r.getString(2))
                        && expected.principal().equals(r.getString(3)) && "NONE".equals(r.getString(4)) && "".equals(r.getString(5)));
            }
            return null;
        });
        var owners=jdbc.queryForList("SELECT owner FROM _phase1_scope",String.class);
        require(owners.size()==1 && expected.owner().equals(owners.getFirst()));
        // No hidden trigger writes, views, alternate engines or incoming reference dependencies.
        require(jdbc.queryForObject("SELECT COUNT(*) FROM INFORMATION_SCHEMA.TRIGGERS WHERE TRIGGER_SCHEMA='foodai_staging' AND EVENT_OBJECT_TABLE='nutrition_references'",Integer.class)==0);
        require(jdbc.queryForObject("SELECT COUNT(*) FROM INFORMATION_SCHEMA.TABLES WHERE TABLE_SCHEMA='foodai_staging' AND TABLE_NAME='nutrition_references' AND TABLE_TYPE='BASE TABLE' AND ENGINE='InnoDB'",Integer.class)==1);
        require(jdbc.queryForObject("SELECT COUNT(*) FROM INFORMATION_SCHEMA.KEY_COLUMN_USAGE WHERE REFERENCED_TABLE_SCHEMA='foodai_staging' AND REFERENCED_TABLE_NAME='nutrition_references'",Integer.class)==0);
    }
    /** All existing nutrition rows are part of conflict and integrity inspection, never user data. */
    List<Map<String,Object>> projection() {
        return jdbc.queryForList("SELECT * FROM nutrition_references ORDER BY id");
    }
    String dependencies() {
        var values=new ArrayList<Map<String,Object>>();
        for(String table:List.of("ingredients","recipes","recipe_ingredients","recipe_steps")) {
            values.add(Map.of("table",table));values.addAll(jdbc.queryForList("SELECT * FROM "+table+" ORDER BY id"));
        }
        return hash(values);
    }
    public static String hash(List<Map<String,Object>> rows) {
        try {
            var normalized=new StringBuilder();
            for(var row:rows) {
                var ordered=new TreeMap<>(row);
                for(var e:ordered.entrySet()) {
                    Object value=e.getValue();
                    if(value instanceof LocalDateTime) throw new IllegalArgumentException("DATA05 unnormalized JDBC time");
                    String v=value==null?"<NULL>":value instanceof Timestamp timestamp?timestamp.toInstant().toString():value.toString();
                    normalized.append(e.getKey().length()).append(':').append(e.getKey()).append(v.length()).append(':').append(v);
                }
                normalized.append('\n');
            }
            return HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(normalized.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        } catch(java.security.NoSuchAlgorithmException e) {throw new IllegalStateException(e);}
    }
    static boolean number(Object actual,BigDecimal expected) {
        return actual==null?expected==null:expected!=null && new BigDecimal(actual.toString()).compareTo(expected)==0;
    }
    static boolean sameTime(Object actual,Instant expected) {
        if(actual==null)return expected==null;
        if(actual instanceof Instant instant)return instant.equals(expected);
        if(actual instanceof Timestamp timestamp)return timestamp.toInstant().equals(expected);
        throw new IllegalArgumentException("DATA05 unnormalized JDBC time");
    }
    static boolean same(Map<String,Object> r,Nutrition n) {
        var p=n.provenance();
        return number(r.get("basis_grams"),new BigDecimal("100")) && number(r.get("kcal"),n.kcal())
            && number(r.get("protein_g"),n.protein()) && number(r.get("fat_g"),n.fat()) && number(r.get("carbs_g"),n.carbs())
            && n.state().name().equals(r.get("food_state")) && n.energyMethod().equals(r.get("energy_method"))
            && p.source().equals(r.get("source_name")) && p.externalId().equals(r.get("source_record_id"))
            && p.sourceUrl().equals(r.get("source_url")) && p.license().equals(r.get("license_code"))
            && (Boolean.TRUE.equals(r.get("permission_verified")) || Integer.valueOf(1).equals(r.get("permission_verified")))
            && sameTime(r.get("source_updated_at"),p.updatedAt());
    }
    public Receipt execute(List<UsdaOfflineNutrition.Selected> batch,Permit permit,boolean apply) {
        // Must happen before transaction, connection acquisition or any SQL.
        permit.validate(clock); require(!batch.isEmpty());
        var keys=new HashSet<String>();
        for(var s:batch) {require(keys.add(s.ingredientKey()));s.nutrition().validate();require(s.nutrition().state()!=FoodState.UNKNOWN);}
        return transaction.execute(status->{
            guard(permit.identity());
            var before=projection();String beforeHash=hash(before);
            require(beforeHash.equals(permit.nutritionBeforeHash()));
            String dependencyHash=dependencies();require(dependencyHash.equals(permit.dependenciesBeforeHash()));
            var result=new ArrayList<Row>();
            DataRepository repository=apply?new DataRepository(jdbc):null;
            for(var s:batch) {
                permit.validate(clock);
                // Ingredient row serializes competing DATA05 batches before checking refs.
                var ingredient=jdbc.queryForMap("SELECT id,food_state FROM ingredients WHERE ingredient_key=? FOR UPDATE",s.ingredientKey());
                long id=((Number)ingredient.get("id")).longValue();var n=s.nutrition();
                require(n.state().name().equals(ingredient.get("food_state")));
                var existing=jdbc.queryForList("SELECT * FROM nutrition_references WHERE ingredient_id=? ORDER BY id FOR UPDATE",id);
                if(!existing.isEmpty()) {
                    // Conservative: never shadow any other reference without a separate policy decision.
                    require(existing.size()==1 && same(existing.getFirst(),n));
                    result.add(new Row(((Number)existing.getFirst().get("id")).longValue(),"UNCHANGED",s.ingredientKey()));
                } else {
                    long added=apply?repository.importNutrition(id,n):0;
                    result.add(new Row(added,apply?"INSERTED":"NEW",s.ingredientKey()));
                }
            }
            guard(permit.identity());
            var after=projection();
            var created=result.stream().filter(r->r.disposition().equals("INSERTED")).map(Row::id).toList();
            var retained=after.stream().filter(r->!created.contains(((Number)r.get("id")).longValue())).toList();
            require(hash(retained).equals(beforeHash));
            require(dependencyHash.equals(dependencies()));
            permit.validate(clock);
            return new Receipt(List.copyOf(result),"NUTRITION_REFERENCES_ONLY",beforeHash,hash(after));
        });
    }

    public record BulkPermit(Permit base,String operation,String ingredientsBeforeHash,String recipesBeforeHash,
                             String receiptHash,int maxNewIngredients,int maxNewReferences) {
        void validate(Clock clock,String expected) {
            base.validate(clock);require(expected.equals(operation));
            require(ingredientsBeforeHash!=null&&ingredientsBeforeHash.matches("[0-9a-f]{64}")&&recipesBeforeHash!=null&&recipesBeforeHash.matches("[0-9a-f]{64}"));
            require(maxNewIngredients>=0&&maxNewIngredients<=20&&maxNewReferences>=0&&maxNewReferences<=20);
            if(expected.equals("ROLLBACK"))require(receiptHash!=null&&receiptHash.matches("[0-9a-f]{64}"));
        }
    }
    public record Owned(long ingredientId,long nutritionId,boolean ingredientCreated,String ingredientHash,String nutritionHash) {}
    public record BulkSnapshot(Identity identity,Instant createdAt,List<Map<String,Object>> ingredients,
                               List<Map<String,Object>> nutrition,String recipesHash,String dependenciesHash) {}
    public BulkSnapshot inspectBulk(Permit permit) {
        permit.validate(clock);
        return transaction.execute(status->{
            bulkGuard(permit.identity());
            return new BulkSnapshot(permit.identity(),clock.instant(),ingredientsProjection(),projection(),recipesProjection(),dependencies());
        });
    }
    public record BulkReceipt(String batchId,String subsetHash,List<Owned> owned,List<Row> rows,
                              String ingredientsBefore,String nutritionBefore,String recipesHash) {
        public BulkReceipt { owned=List.copyOf(owned);rows=List.copyOf(rows); }
        public String digest() {
            var values=new ArrayList<Map<String,Object>>();
            values.add(Map.of("batch",batchId,"subset",subsetHash,"ingredients",ingredientsBefore,"nutrition",nutritionBefore,"recipes",recipesHash));
            for(var o:owned)values.add(Map.of("ingredient",o.ingredientId(),"nutrition",o.nutritionId(),"created",o.ingredientCreated(),"ingredientHash",o.ingredientHash(),"nutritionHash",o.nutritionHash()));
            for(var row:rows)values.add(Map.of("id",row.id(),"key",row.ingredientKey(),"disposition",row.disposition()));
            return hash(values);
        }
    }
    List<Map<String,Object>> ingredientsProjection() { return jdbc.queryForList("SELECT * FROM ingredients ORDER BY id FOR UPDATE"); }
    String recipesProjection() {
        var values=new ArrayList<Map<String,Object>>();
        for(String table:List.of("recipes","recipe_ingredients","recipe_steps")) { values.add(Map.of("table",table));values.addAll(jdbc.queryForList("SELECT * FROM "+table+" ORDER BY id")); }
        return hash(values);
    }
    void bulkGuard(Identity identity) {
        guard(identity);
        require(jdbc.queryForObject("SELECT COUNT(*) FROM INFORMATION_SCHEMA.TRIGGERS WHERE TRIGGER_SCHEMA='foodai_staging' AND EVENT_OBJECT_TABLE='ingredients'",Integer.class)==0);
        require(jdbc.queryForObject("SELECT COUNT(*) FROM INFORMATION_SCHEMA.TABLES WHERE TABLE_SCHEMA='foodai_staging' AND TABLE_NAME='ingredients' AND TABLE_TYPE='BASE TABLE' AND ENGINE='InnoDB'",Integer.class)==1);
        require(jdbc.queryForObject("SELECT COUNT(*) FROM INFORMATION_SCHEMA.KEY_COLUMN_USAGE WHERE REFERENCED_TABLE_SCHEMA='foodai_staging' AND REFERENCED_TABLE_NAME='ingredients' AND TABLE_NAME NOT IN ('nutrition_references','recipe_ingredients','ingredient_reference_prices')",Integer.class)==0);
    }
    private static boolean sameIngredient(Map<String,Object> row,Ingredient ingredient) {
        var p=ingredient.provenance();
        return ingredient.key().equals(row.get("ingredient_key"))&&ingredient.name().equals(row.get("name_vi"))&&ingredient.state().name().equals(row.get("food_state"))
            &&p.source().equals(row.get("source_name"))&&p.externalId().equals(row.get("source_record_id"))&&p.sourceUrl().equals(row.get("source_url"))
            &&p.license().equals(row.get("license_code"))&&(Boolean.TRUE.equals(row.get("permission_verified"))||Integer.valueOf(1).equals(row.get("permission_verified")))
            &&sameTime(row.get("source_updated_at"),p.updatedAt())&&sameTime(row.get("retrieved_at"),p.retrievedAt());
    }
    public BulkReceipt executeBulk(List<BulkNutritionPreparation.Entry> entries,BulkPermit permit) {
        permit.validate(clock,"APPLY");BulkNutritionPreparation.validate(entries);
        var sorted=entries.stream().sorted(Comparator.comparing(e->e.ingredient().key())).toList();
        return transaction.execute(status->{
            bulkGuard(permit.base().identity());
            var beforeI=ingredientsProjection();var beforeN=projection();String recipeHash=recipesProjection();
            require(hash(beforeI).equals(permit.ingredientsBeforeHash())&&hash(beforeN).equals(permit.base().nutritionBeforeHash())&&recipeHash.equals(permit.recipesBeforeHash()));
            require(dependencies().equals(permit.base().dependenciesBeforeHash()));
            // Existing names participate in alias collision detection; aliases otherwise live only in reviewed manifests.
            var names=new HashMap<String,String>();
            for(var row:beforeI) {String token=BulkNutritionPreparation.normalize(row.get("name_vi").toString());String previous=names.putIfAbsent(token,row.get("ingredient_key").toString());require(previous==null||previous.equals(row.get("ingredient_key")));}
            for(var e:sorted)for(var alias:e.aliases()) {String previous=names.putIfAbsent(BulkNutritionPreparation.normalize(alias),e.ingredient().key());require(previous==null||previous.equals(e.ingredient().key()));}
            var writer=new DataRepository(jdbc);var owned=new ArrayList<Owned>();var results=new ArrayList<Row>();
            int newIngredients=0,newReferences=0;
            for(var entry:sorted) {
                permit.validate(clock,"APPLY");var i=entry.ingredient();var n=entry.nutrition();
                var matches=jdbc.queryForList("SELECT * FROM ingredients WHERE ingredient_key=? FOR UPDATE",i.key());
                require(matches.size()<=1);boolean created=matches.isEmpty();long id;
                if(created) {require(++newIngredients<=permit.maxNewIngredients());id=writer.importIngredient(i);}
                else {require(sameIngredient(matches.getFirst(),i));id=((Number)matches.getFirst().get("id")).longValue();}
                for(var prior:projection()) {
                    if(n.provenance().sourceUrl().equals(prior.get("source_url"))&&n.provenance().externalId().equals(prior.get("source_record_id"))&&n.state().name().equals(prior.get("food_state")))
                        require(((Number)prior.get("ingredient_id")).longValue()==id);
                }
                var refs=jdbc.queryForList("SELECT * FROM nutrition_references WHERE ingredient_id=? ORDER BY id FOR UPDATE",id);
                if(!refs.isEmpty()) {require(refs.size()==1&&same(refs.getFirst(),n)&&sameTime(refs.getFirst().get("retrieved_at"),n.provenance().retrievedAt()));results.add(new Row(((Number)refs.getFirst().get("id")).longValue(),"UNCHANGED",i.key()));}
                else {
                    require(++newReferences<=permit.maxNewReferences());long nutritionId=writer.importNutrition(id,n);
                    var actualI=jdbc.queryForMap("SELECT * FROM ingredients WHERE id=?",id);var actualN=jdbc.queryForMap("SELECT * FROM nutrition_references WHERE id=?",nutritionId);
                    require(sameIngredient(actualI,i)&&same(actualN,n)&&sameTime(actualN.get("retrieved_at"),n.provenance().retrievedAt()));
                    owned.add(new Owned(id,nutritionId,created,hash(List.of(actualI)),hash(List.of(actualN))));results.add(new Row(nutritionId,"INSERTED",i.key()));
                }
            }
            var newI=owned.stream().filter(Owned::ingredientCreated).map(Owned::ingredientId).toList();var newN=owned.stream().map(Owned::nutritionId).toList();
            require(hash(ingredientsProjection().stream().filter(r->!newI.contains(((Number)r.get("id")).longValue())).toList()).equals(hash(beforeI)));
            require(hash(projection().stream().filter(r->!newN.contains(((Number)r.get("id")).longValue())).toList()).equals(hash(beforeN)));
            require(recipeHash.equals(recipesProjection()));bulkGuard(permit.base().identity());permit.validate(clock,"APPLY");
            return new BulkReceipt(permit.base().batchId(),permit.base().subsetHash(),owned,results,hash(beforeI),hash(beforeN),recipeHash);
        });
    }
    public void rollbackBulk(BulkReceipt receipt,BulkPermit permit) {
        permit.validate(clock,"ROLLBACK");require(receipt.digest().equals(permit.receiptHash())&&receipt.batchId().equals(permit.base().batchId())&&receipt.subsetHash().equals(permit.base().subsetHash()));
        require(!receipt.owned().isEmpty()&&receipt.owned().size()<=20);
        transaction.execute(status->{
            bulkGuard(permit.base().identity());
            require(hash(ingredientsProjection()).equals(permit.ingredientsBeforeHash())&&hash(projection()).equals(permit.base().nutritionBeforeHash())&&recipesProjection().equals(permit.recipesBeforeHash())&&dependencies().equals(permit.base().dependenciesBeforeHash()));
            var ids=new HashSet<Long>();
            for(var row:receipt.owned()) {
                require(ids.add(row.nutritionId())&&row.ingredientId()>0&&row.nutritionId()>0);permit.validate(clock,"ROLLBACK");
                require(hash(List.of(jdbc.queryForMap("SELECT * FROM nutrition_references WHERE id=? FOR UPDATE",row.nutritionId()))).equals(row.nutritionHash()));
                require(hash(List.of(jdbc.queryForMap("SELECT * FROM ingredients WHERE id=? FOR UPDATE",row.ingredientId()))).equals(row.ingredientHash()));
                require(jdbc.update("DELETE FROM nutrition_references WHERE id=? AND ingredient_id=?",row.nutritionId(),row.ingredientId())==1);
                if(row.ingredientCreated()) {
                    require(jdbc.queryForObject("SELECT (SELECT COUNT(*) FROM recipe_ingredients WHERE ingredient_id=?)+(SELECT COUNT(*) FROM nutrition_references WHERE ingredient_id=?)+(SELECT COUNT(*) FROM ingredient_reference_prices WHERE ingredient_id=?)",Integer.class,row.ingredientId(),row.ingredientId(),row.ingredientId())==0);
                    require(jdbc.update("DELETE FROM ingredients WHERE id=?",row.ingredientId())==1);
                }
            }
            require(hash(ingredientsProjection()).equals(receipt.ingredientsBefore())&&hash(projection()).equals(receipt.nutritionBefore())&&recipesProjection().equals(receipt.recipesHash()));
            bulkGuard(permit.base().identity());permit.validate(clock,"ROLLBACK");return null;
        });
    }
}
