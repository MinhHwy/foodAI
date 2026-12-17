package com.foodai.backend.recommendation;

import java.net.URI;
import java.sql.*;
import java.time.Instant;
import java.util.*;
import org.springframework.jdbc.core.*;
import org.springframework.transaction.annotation.Transactional;
import static com.foodai.backend.datafoundation.DataModel.*;
import static com.foodai.backend.recommendation.RecommendationContract.*;
import com.foodai.backend.datafoundation.ChainPriceCatalog;
import com.foodai.backend.datafoundation.PriceBatchImporter;

/** Snapshot read with bounded lines/steps per recipe. Search budgets belong to consumers. */
public class JdbcRecommendationCatalog implements RecommendationCatalog {
    private final JdbcTemplate jdbc;
    public JdbcRecommendationCatalog(JdbcTemplate jdbc) { this.jdbc=jdbc; }
    private static final List<String> SOURCE=List.of("source_name","source_record_id","source_url","license_code","permission_verified","source_updated_at","retrieved_at");
    private static String projection(String prefix) {
        return String.join(",",SOURCE.stream().map(name->prefix+"."+name+" AS "+prefix+"_"+name).toList());
    }
    private static Instant instant(ResultSet row,String field) throws SQLException {
        Timestamp value=row.getTimestamp(field,Calendar.getInstance(TimeZone.getTimeZone("UTC")));
        return value==null?null:value.toInstant();
    }
    private static Provenance source(ResultSet row,String prefix) throws SQLException {
        return new Provenance(row.getString(prefix+"_source_name"),row.getString(prefix+"_source_record_id"),
                row.getString(prefix+"_source_url"),row.getString(prefix+"_license_code"),row.getBoolean(prefix+"_permission_verified"),
                instant(row,prefix+"_source_updated_at"),instant(row,prefix+"_retrieved_at"));
    }
    private static Instant writerInstant(ResultSet row,String field) throws SQLException {
        Timestamp value=row.getTimestamp(field);
        return value==null?null:value.toInstant();
    }
    private static Provenance ingredientSource(ResultSet row) throws SQLException {
        String name=row.getString("i_source_name"),license=row.getString("i_license_code");
        boolean named="FoodAI Owner-reviewed USDA reference definition".equals(name);
        boolean licensed="OWNER_AUTHORIZED_REFERENCE_DEFINITION".equals(license);
        if(!named&&!licensed) return source(row,"i");
        String key=row.getString("ingredient_key"),record=row.getString("i_source_record_id");
        String prefix=key+":";
        if(!named||!licensed||!row.getBoolean("i_permission_verified")||record==null||!record.startsWith(prefix))
            throw new IllegalArgumentException("Inconsistent reviewed ingredient provenance");
        String fdc=record.substring(prefix.length());
        if(!fdc.matches("[1-9][0-9]*")||!("https://fdc.nal.usda.gov/food-details/"+fdc).equals(row.getString("i_source_url")))
            throw new IllegalArgumentException("Inconsistent reviewed ingredient source identity");
        return new Provenance(name,record,row.getString("i_source_url"),license,true,
                writerInstant(row,"i_source_updated_at"),writerInstant(row,"i_retrieved_at"));
    }
    private static Provenance nutritionSource(ResultSet row) throws SQLException {
        // Nutrition DATETIME imports use DataRepository's default JDBC Timestamp binding.
        // Match that reader/writer convention without changing legacy UTC source reads.
        return new Provenance(row.getString("n_source_name"),row.getString("n_source_record_id"),
                row.getString("n_source_url"),row.getString("n_license_code"),row.getBoolean("n_permission_verified"),
                writerInstant(row,"n_source_updated_at"),writerInstant(row,"n_retrieved_at"));
    }
    private static List<String> allergenTags(String raw) {
        if (raw == null || raw.isBlank()) return List.of();
        return Arrays.stream(raw.split(",")).map(String::strip).filter(s -> !s.isEmpty())
                .map(s -> s.equalsIgnoreCase("NONE") ? "NONE" : s.toLowerCase(Locale.ROOT)).distinct().toList();
    }
    private static AllergenStatus allergenStatus(String raw) {
        if (raw == null) return AllergenStatus.UNKNOWN;
        try { return AllergenStatus.valueOf(raw); }
        catch (IllegalArgumentException invalid) { return AllergenStatus.UNKNOWN; }
    }
    private record Header(long id,String key,Long foodId,String title,java.math.BigDecimal yield,Provenance source,String imageUrl) {}
    private record Line(RecipeLine line,IngredientData ingredient) {}
    @Override @Transactional(readOnly=true,isolation=org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
    public Catalog loadChain(String region,String channel,String chainId,ChainPriceCatalog.Registry registry,Instant now,List<Long> recipeIds){
        ChainPriceCatalog.require(ChainPriceCatalog.REGION.equals(region));ChainPriceCatalog.channel(channel);registry.required(chainId);
        ChainPriceCatalog.require(recipeIds!=null&&recipeIds.size()<=21&&new HashSet<>(recipeIds).size()==recipeIds.size()&&recipeIds.stream().allMatch(id->id!=null&&id>0&&id<=9007199254740991L));
        return loadSelected(region,PricingMode.CHAIN_REFERENCE_V1,now,registry,chainId,channel,recipeIds);
    }
    @Override @Transactional(readOnly=true,isolation=org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
    public ChainSnapshot loadChains(String region,String channel,List<String> chainIds,ChainPriceCatalog.Registry registry,Instant now,List<Long> recipeIds){
        ChainPriceCatalog.require(chainIds!=null&&!chainIds.isEmpty()&&chainIds.size()<=5&&new HashSet<>(chainIds).size()==chainIds.size());
        var snapshots=new TreeMap<String,Catalog>();
        for(String chain:chainIds)snapshots.put(chain,loadChain(region,channel,chain,registry,now,recipeIds));
        return new ChainSnapshot(snapshots.firstEntry().getValue(),snapshots);
    }
    @Override @Transactional(readOnly=true,isolation=org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
    public Map<String,Long> chainCounts(String region,String channel,ChainPriceCatalog.Registry registry,Instant now){
        ChainPriceCatalog.require(ChainPriceCatalog.REGION.equals(region));ChainPriceCatalog.channel(channel);
        jdbc.execute((ConnectionCallback<Void>)connection->{
            URI uri=URI.create(connection.getMetaData().getURL().substring(5));
            if(!"mysql".equals(uri.getScheme())||!"127.0.0.1".equals(uri.getHost())||uri.getPort()!=3306||!"/foodai_staging".equals(uri.getPath()))throw new IllegalStateException("FC01 staging scope required");
            try(var statement=connection.createStatement();var r=statement.executeQuery("SELECT DATABASE()")){if(!r.next()||!"foodai_staging".equals(r.getString(1)))throw new IllegalStateException("FC01 schema identity required");}
            return null;
        });
        PriceBatchImporter.verifyChainSchema(jdbc);
        var counts=new TreeMap<String,Long>();registry.chains().keySet().forEach(id->counts.put(id,0L));
        if(counts.isEmpty())return Map.copyOf(counts);
        String sql="SELECT chain_id,COUNT(*) AS eligible_count FROM ingredient_reference_prices WHERE chain_id IN ("+String.join(",",Collections.nCopies(counts.size(),"?"))+") AND chain_registry_sha256=? AND region_code=? AND price_channel=? AND permission_verified=1 AND reference_only=1 AND currency_code='VND' AND observed_at<=? AND observed_at>=? AND (valid_until IS NULL OR valid_until>?) AND cost_basis IN ('PURCHASE_MASS_ESTIMATE','EDIBLE_MASS_REFERENCE') AND amount>=0 AND amount_upper>=amount AND basis_quantity>0 AND unit_code IN ('G','KG','ML','L') AND (price_conditions='REGULAR_RETAIL' OR (price_conditions='UNCONDITIONAL_PROMOTION' AND valid_until IS NOT NULL)) AND source_url LIKE 'https://%' AND license_code NOT IN ('UNKNOWN','UNVERIFIED') GROUP BY chain_id";
        var args=new ArrayList<Object>(counts.keySet());args.add(registry.hash());args.add(region);args.add(channel);
        args.add(java.time.LocalDateTime.ofInstant(now,java.time.ZoneOffset.UTC));args.add(java.time.LocalDateTime.ofInstant(now.minus(java.time.Duration.ofDays(7)),java.time.ZoneOffset.UTC));args.add(java.time.LocalDateTime.ofInstant(now,java.time.ZoneOffset.UTC));
        jdbc.query(sql,(rs,n)->{String id=rs.getString("chain_id");if(!counts.containsKey(id))throw new IllegalStateException("Unknown chain in count");counts.put(id,rs.getLong("eligible_count"));return id;},args.toArray());
        return Map.copyOf(counts);
    }
    @Override @Transactional(readOnly=true,isolation=org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
    public Catalog load(String region) {
        return load(region,PricingMode.LEGACY_SCALAR,Instant.now());
    }
    @Override @Transactional(readOnly=true,isolation=org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
    public Catalog load(String region,PricingMode mode,Instant now) {
        if(mode==PricingMode.CHAIN_REFERENCE_V1)throw new IllegalArgumentException("Chain context required");
        return loadSelected(region,mode,now,null,null,null,List.of());
    }
    @Override @Transactional(readOnly=true,isolation=org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
    public Catalog loadSelectedRecipes(String region,Instant now,List<Long> recipeIds) {
        if(recipeIds==null || recipeIds.isEmpty() || recipeIds.size()>21 || recipeIds.stream().anyMatch(id->id==null||id<=0)
                || new HashSet<>(recipeIds).size()!=recipeIds.size())throw new IllegalArgumentException("Invalid selected recipes");
        return loadSelected(region,PricingMode.LEGACY_SCALAR,now,null,null,null,List.copyOf(recipeIds));
    }
    @Override @Transactional(readOnly=true,isolation=org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
    public Catalog loadDish(String region,Instant now,Long foodId,Long recipeId) {
        if((foodId==null && recipeId==null) || foodId!=null && foodId<=0 || recipeId!=null && recipeId<=0)
            throw new IllegalArgumentException("Invalid dish identity");
        // Select a single published identity before hydrating ingredients; never scan a search shortlist.
        var args=new ArrayList<Object>();
        String predicate="";
        if(recipeId!=null){predicate+=" AND r.id=?";args.add(recipeId);}
        if(foodId!=null){predicate+=" AND r.food_id=?";args.add(foodId);}
        List<Long> ids=jdbc.query("SELECT r.id FROM recipes r LEFT JOIN foods f ON f.id=r.food_id WHERE r.status='PUBLISHED' AND r.permission_verified=1"+
                " AND (r.food_id IS NULL OR f.catalog_status='PUBLISHED')"+predicate+" ORDER BY r.id LIMIT 1",(row,n)->row.getLong("id"),args.toArray());
        return ids.isEmpty()?new Catalog(List.of(),false):loadSelectedRecipes(region,now,ids);
    }
    private Catalog loadSelected(String region,PricingMode mode,Instant now,ChainPriceCatalog.Registry registry,String chainId,String selectedChannel,List<Long> recipeIds){
        final int[] chainColumns={0};
        final boolean[] adminMetadata={false};
        boolean metadata=Boolean.TRUE.equals(jdbc.execute((ConnectionCallback<Boolean>) connection -> {
            URI uri=URI.create(connection.getMetaData().getURL().substring(5));
            if (!"mysql".equals(uri.getScheme()) || !"127.0.0.1".equals(uri.getHost()) || uri.getPort()!=3306
                    || !"/foodai_staging".equals(uri.getPath())) throw new IllegalStateException("REC01 staging scope required");
            try(var statement=connection.createStatement();var row=statement.executeQuery("SELECT DATABASE()")) {
                if(!row.next() || !"foodai_staging".equals(row.getString(1))) throw new IllegalStateException("REC01 database scope required");
            }
            try(var statement=connection.createStatement();var rows=statement.executeQuery("SELECT COUNT(*) FROM information_schema.tables WHERE table_schema=DATABASE() AND table_name='admin_catalog_metadata'")){
                if(!rows.next())throw new IllegalStateException("Admin price admission metadata unavailable");
                adminMetadata[0]=rows.getInt(1)==1;
            }
            try(var statement=connection.createStatement();var columns=statement.executeQuery(
                    "SELECT COUNT(*) FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name='ingredient_reference_prices' AND column_name IN ('cost_basis','amount_upper','valid_until','price_conditions')")) {
                if(!columns.next())throw new IllegalStateException("Price schema metadata unavailable");
                int count=columns.getInt(1);
                if(count!=0&&count!=4)throw new IllegalStateException("Partial REC04 schema");
                try(var chain=statement.executeQuery("SELECT COUNT(*) FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name='ingredient_reference_prices' AND column_name IN ('chain_id','chain_registry_sha256','price_channel','price_scope','source_policy_sha256')")){
                    if(!chain.next())throw new IllegalStateException("FC01 schema unavailable");chainColumns[0]=chain.getInt(1);
                    if(chainColumns[0]!=0&&chainColumns[0]!=5)throw new IllegalStateException("Partial FC01 schema");
                }
                return count==4;
            }
        }));
        boolean aware=mode!=PricingMode.LEGACY_SCALAR;
        if(aware&&!metadata)throw new RecommendationController.Failure(503,"RECOMMENDATIONS_NOT_CONFIGURED");
        String extra=metadata?",p.cost_basis,p.amount_upper,p.valid_until,p.price_conditions":"";
        boolean scoped=mode==PricingMode.CHAIN_REFERENCE_V1;
        if(scoped){if(chainColumns[0]!=5||registry==null||chainId==null)throw new RecommendationController.Failure(503,"RECOMMENDATIONS_NOT_CONFIGURED");
            PriceBatchImporter.verifyChainSchema(jdbc);extra+=",p.chain_id,p.chain_registry_sha256,p.price_channel,p.price_scope,p.source_policy_sha256";}
        String eligible="";
        if(adminMetadata[0])eligible=" AND NOT EXISTS (SELECT 1 FROM admin_catalog_metadata am WHERE am.resource_type='prices' AND am.resource_id=px.id AND (COALESCE(JSON_UNQUOTE(JSON_EXTRACT(am.metadata_json,'$.approvalStatus')),'PENDING')<>'APPROVED' OR COALESCE(JSON_UNQUOTE(JSON_EXTRACT(am.metadata_json,'$.runtimePromoted')),'false')<>'true'))";
        if(metadata){
            eligible+=" AND px.observed_at<=? AND px.observed_at>=? AND (px.valid_until IS NULL OR px.valid_until>?)"+
                " AND px.amount>=0 AND px.basis_quantity>0 AND (px.amount_upper IS NULL OR px.amount_upper>=px.amount)"+
                " AND (px.price_conditions IS NULL OR px.price_conditions='REGULAR_RETAIL' OR (px.price_conditions='UNCONDITIONAL_PROMOTION' AND px.valid_until IS NOT NULL))"+
                " AND px.unit_code IN ('G','KG','ML','L') AND ((px.unit_code IN ('G','KG') AND ri.unit_code IN ('G','KG')) OR (px.unit_code IN ('ML','L') AND ri.unit_code IN ('ML','L')))"+
                " AND px.source_url LIKE 'https://%' AND px.license_code NOT IN ('UNKNOWN','UNVERIFIED')";
            if(!aware)eligible+=" AND (px.cost_basis IS NULL OR px.cost_basis IN ('LEGACY_UNSPECIFIED','EDIBLE_MASS_REFERENCE')) AND (px.amount_upper IS NULL OR px.amount_upper=px.amount)";
        }
        if(scoped)eligible+=" AND px.chain_id=? AND px.chain_registry_sha256=? AND px.price_channel=?"+
                " AND px.cost_basis IN ('PURCHASE_MASS_ESTIMATE','EDIBLE_MASS_REFERENCE') AND px.amount_upper IS NOT NULL AND px.price_conditions IS NOT NULL";
        else if(chainColumns[0]==5)eligible+=" AND px.chain_id IS NULL AND px.chain_registry_sha256 IS NULL AND px.price_channel IS NULL AND px.price_scope IS NULL AND px.source_policy_sha256 IS NULL";
        String restriction=recipeIds.isEmpty()?"":" AND r.id IN ("+String.join(",",Collections.nCopies(recipeIds.size(),"?"))+")";
        List<Header> headers=jdbc.query("SELECT r.id,r.recipe_key,r.food_id,r.title,r.yield_servings,f.image_url,"+projection("r")+
                " FROM recipes r LEFT JOIN foods f ON f.id=r.food_id WHERE r.status='PUBLISHED' AND r.permission_verified=1"+
                " AND (r.food_id IS NULL OR f.catalog_status='PUBLISHED')"+restriction+" ORDER BY r.id",(row,n)->
                new Header(row.getLong("id"),row.getString("recipe_key"),row.getObject("food_id",Long.class),row.getString("title"),row.getBigDecimal("yield_servings"),source(row,"r"),row.getString("image_url")),recipeIds.toArray());
        List<Candidate> result=new ArrayList<>();
        for (Header header:headers) {
            try {
                var parameters=new ArrayList<Object>();parameters.add(region);
                if(metadata){parameters.add(java.time.LocalDateTime.ofInstant(now,java.time.ZoneOffset.UTC));parameters.add(java.time.LocalDateTime.ofInstant(now.minus(java.time.Duration.ofDays(7)),java.time.ZoneOffset.UTC));parameters.add(java.time.LocalDateTime.ofInstant(now,java.time.ZoneOffset.UTC));}
                if(scoped){parameters.add(chainId);parameters.add(registry.hash());parameters.add(selectedChannel);}parameters.add(header.id());
                List<Line> lines=jdbc.query("SELECT ri.quantity,ri.unit_code,i.ingredient_key,i.name_vi,i.food_state,i.allergen_tags,i.allergen_status,"+projection("i")+
                        ",n.id AS nutrition_id,n.kcal,n.protein_g,n.fat_g,n.carbs_g,n.food_state AS nutrition_state,n.energy_method,"+projection("n")+
                        ",p.id AS price_id,p.amount,p.basis_quantity,p.unit_code AS price_unit,p.currency_code,p.region_code,p.observed_at,"+projection("p")+extra+
                        " FROM recipe_ingredients ri JOIN ingredients i ON i.id=ri.ingredient_id"+
                        " LEFT JOIN nutrition_references n ON n.id=(SELECT nx.id FROM nutrition_references nx WHERE nx.ingredient_id=i.id"+
                        " AND nx.permission_verified=1 AND nx.basis_grams=100 AND nx.food_state=i.food_state ORDER BY nx.retrieved_at DESC,nx.id DESC LIMIT 1)"+
                        " LEFT JOIN ingredient_reference_prices p ON p.id=(SELECT px.id FROM ingredient_reference_prices px WHERE px.ingredient_id=i.id"+
                        " AND px.permission_verified=1 AND px.reference_only=1 AND px.currency_code='VND' AND px.region_code=?"+
                        eligible+" ORDER BY px.observed_at DESC,px.id DESC LIMIT 1) WHERE ri.recipe_id=? ORDER BY ri.id LIMIT 101",
                        (row,n)-> {
                            var ingredient=new Ingredient(row.getString("ingredient_key"),row.getString("name_vi"),FoodState.valueOf(row.getString("food_state")),ingredientSource(row),allergenTags(row.getString("allergen_tags")),allergenStatus(row.getString("allergen_status")));
                            Nutrition nutrition=null; Price price=null;RecommendationPricing.Quote quote=null;
                            if (row.getObject("nutrition_id")!=null) {
                                var value=new Nutrition(row.getBigDecimal("kcal"),row.getBigDecimal("protein_g"),row.getBigDecimal("fat_g"),row.getBigDecimal("carbs_g"),
                                        FoodState.valueOf(row.getString("nutrition_state")),row.getString("energy_method"),nutritionSource(row));
                                try { value.validate(); nutrition=value; } catch(IllegalArgumentException ignored) { /* Missing/unreviewed reference stays unknown. */ }
                            }
                            if (row.getObject("price_id")!=null) {
                                var value=new Price(row.getBigDecimal("amount"),row.getBigDecimal("basis_quantity"),Unit.valueOf(row.getString("price_unit")),
                                        row.getString("currency_code"),row.getString("region_code"),instant(row,"observed_at"),source(row,"p"));
                                try {
                                    value.validate();
                                    if(metadata){
                                        String basis=row.getString("cost_basis"),conditions=row.getString("price_conditions");
                                        var upper=row.getBigDecimal("amount_upper");
                                        if(scoped)ChainPriceCatalog.require(basis!=null&&Set.of("PURCHASE_MASS_ESTIMATE","EDIBLE_MASS_REFERENCE").contains(basis)&&upper!=null&&conditions!=null);
                                        quote=new RecommendationPricing.Quote(value.amount(),upper==null?value.amount():upper,value.basisQuantity(),value.unit(),value.region(),value.observedAt(),instant(row,"valid_until"),
                                                basis==null?RecommendationPricing.Basis.LEGACY_UNSPECIFIED:RecommendationPricing.Basis.valueOf(basis),conditions==null?"REGULAR_RETAIL":conditions,value.provenance());
                                        if(scoped){
                                            var scope=ChainPriceCatalog.scope(new tools.jackson.databind.ObjectMapper().readTree(row.getString("price_scope")));
                                            ChainPriceCatalog.require(chainId.equals(row.getString("chain_id"))&&registry.hash().equals(row.getString("chain_registry_sha256"))&&selectedChannel.equals(scope.channel())&&scope.channel().equals(row.getString("price_channel")));
                                            var chain=new ChainPriceCatalog.Metadata(registry.required(chainId),registry.hash(),row.getString("source_policy_sha256"),scope);
                                            quote=new RecommendationPricing.Quote(quote.lower(),quote.upper(),quote.basisQuantity(),quote.unit(),quote.region(),quote.observedAt(),quote.validUntil(),quote.basis(),quote.conditions(),quote.source(),chain);
                                        }
                                        if(!aware&&quote.basis()!=RecommendationPricing.Basis.PURCHASE_MASS_ESTIMATE&&quote.lower().compareTo(quote.upper())==0)price=value;
                                    }else price=value;
                                } catch(IllegalArgumentException ignored) { quote=null;price=null; /* Invalid quote remains unavailable, never fabricated. */ }
                            }
                            return new Line(new RecipeLine(ingredient.key(),row.getBigDecimal("quantity"),Unit.valueOf(row.getString("unit_code"))),new IngredientData(ingredient,nutrition,price,quote));
                        },parameters.toArray());
                List<String> steps=jdbc.query("SELECT instruction FROM recipe_steps WHERE recipe_id=? ORDER BY step_number LIMIT 101",(row,n)->row.getString(1),header.id());
                if(lines.size()>100 || steps.size()>100) continue;
                Map<String,IngredientData> ingredients=new LinkedHashMap<>(); lines.forEach(line->ingredients.put(line.line().ingredientKey(),line.ingredient()));
                var recipe=new Recipe(header.key(),header.foodId(),header.title(),header.yield(),lines.stream().map(Line::line).toList(),steps,header.source());
                recipe.validate(); result.add(new Candidate(header.id(),true,recipe,ingredients,header.imageUrl()));
            } catch(IllegalArgumentException invalid) { /* Invalid catalog records never become mock recipes. */ }
        }
        return new Catalog(result,false);
    }
}
