package com.foodai.backend.datafoundation;

import java.math.BigDecimal;
import java.time.*;
import java.util.*;
import java.sql.*;
import javax.sql.DataSource;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Explicit internal price-only operations, sharing the existing writer and staging guards. */
public final class PriceBatchImporter {
    private final JdbcTemplate jdbc;
    private final TransactionTemplate tx;
    private final RecipeBatchImporter catalog;
    private final Clock clock;
    public record Permit(boolean approved,String operation,Instant expiresAt,NutritionBatchImporter.Identity identity,
                         String documentHash,String contextHash,String approvalPin,String backupHash,String beforeHash,
                         List<String> ids,int maxNewRows,String receiptHash) {
        public Permit { ids=List.copyOf(ids); }
        void validate(Clock clock,String mode){
            require(approved&&mode.equals(operation)&&identity!=null&&expiresAt!=null&&clock.instant().isBefore(expiresAt)&&expiresAt.isBefore(clock.instant().plus(Duration.ofDays(1))));
            for(var h:List.of(documentHash,contextHash,approvalPin,backupHash,beforeHash))require(h.matches("[0-9a-f]{64}"));
            require(!ids.isEmpty()&&ids.size()<=20&&new HashSet<>(ids).size()==ids.size()&&maxNewRows>=0&&maxNewRows<=ids.size());
            if(mode.equals("ROLLBACK"))require(receiptHash!=null&&receiptHash.matches("[0-9a-f]{64}"));
        }
    }
    public record Owned(long id,String observationId,String rowHash) {}
    public record Receipt(String documentHash,List<String> ids,List<Owned> owned,int unchanged,String beforeHash,String afterHash,Integer schemaVersion,
                          @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL) String chainRegistrySha256,
                          @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL) Map<String,String> scopeHashes) {
        public Receipt {
            ids=List.copyOf(ids);owned=List.copyOf(owned);if(schemaVersion==null)schemaVersion=1;
            if(schemaVersion==3){ChainPriceCatalog.hash(chainRegistrySha256);require(scopeHashes!=null&&scopeHashes.keySet().equals(new HashSet<>(ids)));scopeHashes=Map.copyOf(scopeHashes);scopeHashes.values().forEach(ChainPriceCatalog::hash);}
            else require(chainRegistrySha256==null&&scopeHashes==null);
        }
        public Receipt(String documentHash,List<String> ids,List<Owned> owned,int unchanged,String beforeHash,String afterHash,Integer schemaVersion){this(documentHash,ids,owned,unchanged,beforeHash,afterHash,schemaVersion,null,null);}
        public String digest(){
            tools.jackson.databind.node.ObjectNode value=new tools.jackson.databind.ObjectMapper().valueToTree(this);
            if(schemaVersion<=1)value.remove("schemaVersion"); // Preserve historical v1 ownership receipt digests.
            return ReferenceRecipePreparation.contentHash(value);
        }
    }
    static void require(boolean ok){if(!ok)throw new IllegalStateException("DATA08 guard/conflict rejected");}
    public PriceBatchImporter(DataSource ds,Clock clock){this(new JdbcTemplate(ds),new TransactionTemplate(new DataSourceTransactionManager(ds)),clock);}
    PriceBatchImporter(JdbcTemplate jdbc,TransactionTemplate tx,Clock clock){
        this.jdbc=jdbc;this.tx=tx;this.clock=clock;tx.setTimeout(30);catalog=new RecipeBatchImporter(jdbc,tx,clock);
    }
    void guard(NutritionBatchImporter.Identity identity){
        // Existing guard checks endpoint/SELECT DATABASE, UTC connection, owner, roles,
        // InnoDB tables, triggers and unexpected recipe dependencies.
        catalog.guard(identity);
        require(jdbc.queryForObject("SELECT COUNT(*) FROM INFORMATION_SCHEMA.KEY_COLUMN_USAGE WHERE REFERENCED_TABLE_SCHEMA='foodai_staging' AND REFERENCED_TABLE_NAME='ingredient_reference_prices'",Integer.class)==0);
    }
    public RecipeBatchImporter.Snapshot inspect(NutritionBatchImporter.Identity identity){return tx.execute(s->{guard(identity);return catalog.snapshot();});}
    private static final List<String> CHAIN_COLUMNS=List.of("chain_id","chain_registry_sha256","price_channel","price_scope","source_policy_sha256");
    private static Map<String,Object> versionedRow(Map<String,Object> input,int version){
        var row=new TreeMap<String,Object>(input);
        if(version<3)for(String key:CHAIN_COLUMNS){require(row.get(key)==null);row.remove(key);}
        return row;
    }
    private RecipeBatchImporter.Snapshot snapshot(int version){
        var data=new LinkedHashMap<>(catalog.snapshot().tables());
        data.put("ingredient_reference_prices",data.get("ingredient_reference_prices").stream().map(r->versionedRow(r,version)).toList());
        return new RecipeBatchImporter.Snapshot(data);
    }
    private List<Map<String,Object>> priceRows(int version){return catalog.rows("ingredient_reference_prices").stream().map(r->versionedRow(r,version)).toList();}
    public RecipeBatchImporter.Snapshot inspect(NutritionBatchImporter.Identity identity,int version){return tx.execute(s->{guard(identity);if(version==3){typedSchema();chainSchema();}return snapshot(version);});}
    private static Map<String,String> scopeHashes(PriceCatalogPreparation.Prepared prepared,List<String> ids){
        var result=new TreeMap<String,String>();
        for(var e:prepared.points())if(ids.contains(e.id()))result.put(e.id(),ReferenceRecipePreparation.contentHash(new tools.jackson.databind.ObjectMapper().valueToTree(e.chain())));
        return result;
    }
    void chainSchema(){
        verifyChainSchema(jdbc);
    }
    public static void verifyChainSchema(JdbcTemplate jdbc){
        var columns=jdbc.queryForList("SELECT column_name,data_type,character_maximum_length,is_nullable,collation_name FROM information_schema.columns WHERE table_schema='foodai_staging' AND table_name='ingredient_reference_prices' AND column_name IN ('chain_id','chain_registry_sha256','price_channel','price_scope','source_policy_sha256')");
        require(columns.size()==5);var seen=new HashSet<String>();
        for(var r:columns){String name=Objects.toString(r.get("column_name"));require(CHAIN_COLUMNS.contains(name)&&seen.add(name)&&"YES".equals(r.get("is_nullable")));
            if(name.equals("price_scope"))require("json".equals(r.get("data_type")));
            else{require("ascii_bin".equals(r.get("collation_name")));String type=name.equals("chain_id")||name.equals("price_channel")?"varchar":"char";
                int size=name.equals("chain_id")?80:name.equals("price_channel")?16:64;
                require(type.equals(r.get("data_type"))&&Integer.toString(size).equals(Objects.toString(r.get("character_maximum_length"))));}
        }
        var checks=jdbc.queryForList("SELECT cc.check_clause,tc.enforced FROM information_schema.table_constraints tc JOIN information_schema.check_constraints cc ON cc.constraint_schema=tc.constraint_schema AND cc.constraint_name=tc.constraint_name WHERE tc.constraint_schema='foodai_staging' AND tc.table_name='ingredient_reference_prices' AND tc.constraint_name='chk_fc01_chain_scope'");
        require(checks.size()==1&&"YES".equals(checks.getFirst().get("enforced"))&&sqlShape(ChainPriceCatalog.CHECK).equals(sqlShape(Objects.toString(checks.getFirst().get("check_clause")))));
        var indexes=jdbc.queryForList("SELECT index_name,GROUP_CONCAT(column_name ORDER BY seq_in_index SEPARATOR ',') AS cols,SUM(sub_part IS NOT NULL) AS prefixes,MIN(non_unique) AS non_unique FROM information_schema.statistics WHERE table_schema='foodai_staging' AND table_name='ingredient_reference_prices' AND index_name IN ('idx_fc01_chain_price_lookup','idx_fc01_chain_coverage') GROUP BY index_name");
        require(indexes.size()==2);var names=new HashSet<String>();
        for(var r:indexes){String name=Objects.toString(r.get("index_name"));require(names.add(name)&&"0".equals(Objects.toString(r.get("prefixes")))&&"1".equals(Objects.toString(r.get("non_unique"))));
            require((name.equals("idx_fc01_chain_price_lookup")?"ingredient_id,chain_id,region_code,price_channel,observed_at,id":name.equals("idx_fc01_chain_coverage")?"chain_id,region_code,price_channel,observed_at,id":"INVALID").equals(r.get("cols")));}
    }
    private void before(PriceCatalogPreparation.Prepared prepared,Permit p,RecipeBatchImporter.Snapshot snapshot){
        require(p.documentHash().equals(prepared.documentHash())&&p.contextHash().equals(prepared.contextHash())&&p.beforeHash().equals(snapshot.digest()));
        require(snapshot.tables().get("ingredients").size()==77&&snapshot.tables().get("nutrition_references").size()==69);
        require(snapshot.tables().get("recipes").size()==30&&snapshot.tables().get("recipes").stream().allMatch(r->"PUBLISHED".equals(r.get("status"))));
        require(NutritionBatchImporter.hash(snapshot.tables().get("ingredients")).equals(prepared.ingredientsHash())&&NutritionBatchImporter.hash(snapshot.tables().get("nutrition_references")).equals(prepared.nutritionHash()));
        require(prepared.points().stream().map(PriceCatalogPreparation.Entry::id).toList().containsAll(p.ids()));
    }
    private void lock(){
        jdbc.queryForList("SELECT id FROM ingredients ORDER BY id FOR UPDATE");
        jdbc.queryForList("SELECT id FROM ingredient_reference_prices ORDER BY id FOR UPDATE");
    }
    void typedSchema(){
        var columns=jdbc.queryForList("SELECT column_name,data_type,numeric_precision,numeric_scale,datetime_precision,character_maximum_length,is_nullable FROM information_schema.columns WHERE table_schema='foodai_staging' AND table_name='ingredient_reference_prices' AND column_name IN ('cost_basis','amount_upper','valid_until','price_conditions')");
        require(columns.size()==4);var seen=new HashSet<String>();
        for(var r:columns){
            String name=Objects.toString(r.get("column_name"),"");require(seen.add(name)&&"YES".equals(r.get("is_nullable")));
            switch(name){
                case "cost_basis","price_conditions"->require("varchar".equals(r.get("data_type"))&&"32".equals(Objects.toString(r.get("character_maximum_length"))));
                case "amount_upper"->require("decimal".equals(r.get("data_type"))&&"18".equals(Objects.toString(r.get("numeric_precision")))&&"6".equals(Objects.toString(r.get("numeric_scale"))));
                case "valid_until"->require("datetime".equals(r.get("data_type"))&&"3".equals(Objects.toString(r.get("datetime_precision"))));
                default->require(false);
            }
        }
        var expected=Map.of("chk_rec04_basis","cost_basis IS NULL OR cost_basis IN ('PURCHASE_MASS_ESTIMATE','EDIBLE_MASS_REFERENCE','LEGACY_UNSPECIFIED')",
                "chk_rec04_upper","amount_upper IS NULL OR amount_upper>=amount",
                "chk_rec04_expiry","valid_until IS NULL OR valid_until>observed_at",
                "chk_rec04_conditions","(cost_basis IS NULL OR price_conditions IS NOT NULL) AND (price_conditions IS NULL OR price_conditions IN ('REGULAR_RETAIL','UNCONDITIONAL_PROMOTION','CONDITIONAL_PRICE'))");
        var checks=jdbc.queryForList("SELECT tc.constraint_name,cc.check_clause,tc.enforced FROM information_schema.table_constraints tc JOIN information_schema.check_constraints cc ON cc.constraint_schema=tc.constraint_schema AND cc.constraint_name=tc.constraint_name WHERE tc.table_schema='foodai_staging' AND tc.table_name='ingredient_reference_prices' AND tc.constraint_type='CHECK' AND tc.constraint_name IN ('chk_rec04_basis','chk_rec04_upper','chk_rec04_expiry','chk_rec04_conditions')");
        require(checks.size()==4);seen.clear();
        for(var r:checks){String name=Objects.toString(r.get("constraint_name"),"");require(seen.add(name)&&expected.containsKey(name)&&"YES".equals(r.get("enforced"))&&sqlShape(expected.get(name)).equals(sqlShape(Objects.toString(r.get("check_clause"),""))));}
    }
    // MySQL adds redundant parentheses/charset introducers. Compare boolean structure,
    // never erase parentheses and accidentally accept a weaker AND/OR constraint.
    static String sqlShape(String expression){
        require(!expression.matches("(?s)^[\\s(]*[0-9].*")); // No standalone constant/tautology predicate.
        var pattern=java.util.regex.Pattern.compile("\\s+|_utf8mb4(?=')|`([a-zA-Z_]+)`|'[^']*'|[a-zA-Z_]+|[0-9]+|>=|<=|<>|[=><(),]");
        var matcher=pattern.matcher(expression);var tokens=new ArrayList<String>();int end=0;
        while(matcher.find()){
            require(matcher.start()==end);end=matcher.end();String token=matcher.group();
            if(token.isBlank()||token.equals("_utf8mb4"))continue;
            tokens.add(token.startsWith("'")?token:token.replace("`","").toLowerCase(Locale.ROOT));
        }
        require(end==expression.length());
        class Parser {
            int position;
            boolean take(String token){if(position<tokens.size()&&tokens.get(position).equals(token)){position++;return true;}return false;}
            String or(){var values=new ArrayList<String>();values.add(and());while(take("or"))values.add(and());return values.size()==1?values.getFirst():"OR"+values;}
            String and(){var values=new ArrayList<String>();values.add(term());while(take("and"))values.add(term());return values.size()==1?values.getFirst():"AND"+values;}
            String term(){
                if(take("(")){String value=or();require(take(")"));return value;}
                var atom=new ArrayList<String>();int depth=0;
                while(position<tokens.size()){
                    String token=tokens.get(position);
                    if(depth==0&&Set.of("and","or",")").contains(token))break;
                    if(token.equals("("))depth++;else if(token.equals(")"))depth--;
                    require(depth>=0);atom.add(token);position++;
                }
                require(depth==0&&!atom.isEmpty());return atom.toString();
            }
        }
        var parser=new Parser();String value=parser.or();require(parser.position==tokens.size());return value;
    }
    private long insertTyped(long ingredient,PriceCatalogPreparation.Entry e){
        var p=e.price();var s=p.provenance();var m=e.metadata();
        var args=new ArrayList<Object>(Arrays.<Object>asList(ingredient,p.amount(),p.basisQuantity(),p.unit().name(),p.currency(),p.region(),Timestamp.from(p.observedAt()),true,
                s.source(),s.externalId(),s.sourceUrl(),s.license(),true,s.updatedAt()==null?null:Timestamp.from(s.updatedAt()),Timestamp.from(s.retrievedAt()),
                m.basis(),m.upper(),m.validUntil()==null?null:Timestamp.from(m.validUntil()),e.conditions()));
        String extra=e.chain()==null?"":",chain_id,chain_registry_sha256,price_channel,price_scope,source_policy_sha256";
        if(e.chain()!=null){var chain=e.chain();args.addAll(List.of(chain.chain().id(),chain.registryHash(),chain.scope().channel(),ChainPriceCatalog.json(chain.scope()),chain.sourcePolicyHash()));}
        return jdbc.execute((ConnectionCallback<Long>)connection->{
            DataRepository.guard(connection);
            try(var statement=connection.prepareStatement("INSERT INTO ingredient_reference_prices (ingredient_id,amount,basis_quantity,unit_code,currency_code,region_code,observed_at,reference_only,source_name,source_record_id,source_url,license_code,permission_verified,source_updated_at,retrieved_at,cost_basis,amount_upper,valid_until,price_conditions"+extra+") VALUES ("+String.join(",",Collections.nCopies(args.size(),"?"))+")",Statement.RETURN_GENERATED_KEYS)){
                for(int i=0;i<args.size();i++){Object value=args.get(i);if(value instanceof Timestamp time)statement.setTimestamp(i+1,time,Calendar.getInstance(TimeZone.getTimeZone("UTC")));else statement.setObject(i+1,value);}
                require(statement.executeUpdate()==1);
                try(var keys=statement.getGeneratedKeys()){require(keys.next());long id=keys.getLong(1);require(id>0&&!keys.next());return id;}
            }
        });
    }
    static boolean same(PriceCatalogPreparation.Entry e,long ingredient,Map<String,Object> r){
        var p=e.price();var s=p.provenance();
        boolean metadata=e.metadata()==null?List.of("cost_basis","amount_upper","valid_until","price_conditions").stream().allMatch(k->r.get(k)==null):
                e.metadata().basis().equals(r.get("cost_basis"))&&r.get("amount_upper")!=null&&new BigDecimal(r.get("amount_upper").toString()).compareTo(e.metadata().upper())==0
                &&Objects.equals(e.metadata().validUntil()==null?null:e.metadata().validUntil().toString(),r.get("valid_until"))&&e.conditions().equals(r.get("price_conditions"));
        boolean chain=e.chain()==null?CHAIN_COLUMNS.stream().allMatch(k->r.get(k)==null):
            e.chain().chain().id().equals(r.get("chain_id"))&&e.chain().registryHash().equals(r.get("chain_registry_sha256"))&&e.chain().sourcePolicyHash().equals(r.get("source_policy_sha256"))
            &&e.chain().scope().channel().equals(r.get("price_channel"))&&r.get("price_scope")!=null
            &&e.chain().scope().equals(ChainPriceCatalog.scope(new tools.jackson.databind.ObjectMapper().readTree(r.get("price_scope").toString())));
        return metadata&&chain&&Long.parseLong(r.get("ingredient_id").toString())==ingredient
                &&new BigDecimal(r.get("amount").toString()).compareTo(p.amount())==0
                &&new BigDecimal(r.get("basis_quantity").toString()).compareTo(p.basisQuantity())==0
                &&p.unit().name().equals(r.get("unit_code"))&&p.currency().equals(r.get("currency_code"))&&p.region().equals(r.get("region_code"))
                &&p.observedAt().toString().equals(r.get("observed_at"))&&"true".equals(r.get("reference_only"))
                &&s.source().equals(r.get("source_name"))&&s.externalId().equals(r.get("source_record_id"))&&s.sourceUrl().equals(r.get("source_url"))
                &&s.license().equals(r.get("license_code"))&&"true".equals(r.get("permission_verified"))
                &&Objects.equals(s.updatedAt()==null?null:s.updatedAt().toString(),r.get("source_updated_at"))&&s.retrievedAt().toString().equals(r.get("retrieved_at"));
    }
    static void preserve(RecipeBatchImporter.Snapshot before,RecipeBatchImporter.Snapshot after,Set<Long> added){
        for(var table:RecipeBatchImporter.TABLES){
            var kept=after.tables().get(table).stream().filter(r->!table.equals("ingredient_reference_prices")||!added.contains(RecipeBatchImporter.id(r))).toList();
            require(NutritionBatchImporter.hash(kept).equals(NutritionBatchImporter.hash(before.tables().get(table))));
        }
    }
    public Receipt apply(PriceCatalogPreparation.Prepared prepared,byte[] approval,String pin,Permit permit){
        require(!prepared.recoveryOnly()); // Recovery reconstruction cannot be repurposed as an import.
        var approved=PriceCatalogPreparation.authority(prepared,approval,pin);permit.validate(clock,"APPLY");require(pin.equals(permit.approvalPin())&&approved.containsAll(permit.ids()));
        for(var e:prepared.points())if(permit.ids().contains(e.id()))PriceCatalogPreparation.fresh(e,clock);
        return tx.execute(status->{
            guard(permit.identity());if(prepared.version()>=2)typedSchema();if(prepared.version()==3)chainSchema();lock();var initial=snapshot(prepared.version());before(prepared,permit,initial);
            var owned=new ArrayList<Owned>();var added=new HashSet<Long>();int unchanged=0;
            for(var e:prepared.points().stream().filter(e->permit.ids().contains(e.id())).sorted(Comparator.comparing(PriceCatalogPreparation.Entry::id)).toList()){
                permit.validate(clock,"APPLY");PriceCatalogPreparation.fresh(e,clock);
                var ingredient=initial.tables().get("ingredients").stream().filter(r->e.ingredientKey().equals(r.get("ingredient_key"))).findFirst().orElseThrow();
                require(NutritionBatchImporter.hash(List.of(ingredient)).equals(e.ingredientRowHash()));long ingredientId=RecipeBatchImporter.id(ingredient);
                var found=priceRows(prepared.version()).stream().filter(r->Long.parseLong(r.get("ingredient_id").toString())==ingredientId&&e.price().provenance().source().equals(r.get("source_name"))&&e.price().provenance().externalId().equals(r.get("source_record_id"))).toList();
                require(found.size()<=1);
                if(!found.isEmpty()){require(same(e,ingredientId,found.getFirst()));unchanged++;continue;}
                require(owned.size()<permit.maxNewRows());long id=e.metadata()==null?new DataRepository(jdbc).importPrice(ingredientId,e.price()):insertTyped(ingredientId,e);require(added.add(id));
                var actual=priceRows(prepared.version()).stream().filter(r->RecipeBatchImporter.id(r)==id).findFirst().orElseThrow();require(same(e,ingredientId,actual));
                owned.add(new Owned(id,e.id(),NutritionBatchImporter.hash(List.of(actual))));
            }
            var after=snapshot(prepared.version());preserve(initial,after,added);guard(permit.identity());permit.validate(clock,"APPLY");
            for(var e:prepared.points())if(permit.ids().contains(e.id()))PriceCatalogPreparation.fresh(e,clock);
            return new Receipt(prepared.documentHash(),permit.ids(),owned,unchanged,initial.digest(),after.digest(),prepared.version(),
                    prepared.version()==3?prepared.chainRegistryHash():null,prepared.version()==3?scopeHashes(prepared,permit.ids()):null);
        });
    }
    public void rollback(PriceCatalogPreparation.Prepared prepared,byte[] approval,String pin,Permit permit,Receipt receipt){
        var approved=PriceCatalogPreparation.authority(prepared,approval,pin);permit.validate(clock,"ROLLBACK");
        require(approved.containsAll(permit.ids())&&(receipt.schemaVersion()==prepared.version()||prepared.version()==1&&receipt.schemaVersion()==0)&&pin.equals(permit.approvalPin())&&receipt.digest().equals(permit.receiptHash())&&receipt.documentHash().equals(prepared.documentHash())&&receipt.ids().equals(permit.ids())&&!receipt.owned().isEmpty()&&receipt.owned().size()<=20);
        if(prepared.version()==3)require(prepared.chainRegistryHash().equals(receipt.chainRegistrySha256())&&scopeHashes(prepared,permit.ids()).equals(receipt.scopeHashes()));
        tx.execute(status->{
            guard(permit.identity());if(prepared.version()>=2)typedSchema();if(prepared.version()==3)chainSchema();lock();var initial=snapshot(prepared.version());before(prepared,permit,initial);var seen=new HashSet<Long>();
            for(var o:receipt.owned()){
                require(seen.add(o.id())&&permit.ids().contains(o.observationId()));
                var entry=prepared.points().stream().filter(e->e.id().equals(o.observationId())).findFirst().orElseThrow();
                var row=priceRows(prepared.version()).stream().filter(r->RecipeBatchImporter.id(r)==o.id()).findFirst().orElseThrow();
                var ingredient=initial.tables().get("ingredients").stream().filter(r->entry.ingredientKey().equals(r.get("ingredient_key"))).findFirst().orElseThrow();
                require(same(entry,RecipeBatchImporter.id(ingredient),row)&&NutritionBatchImporter.hash(List.of(row)).equals(o.rowHash()));
                require(jdbc.update("DELETE FROM ingredient_reference_prices WHERE id=? AND ingredient_id=? AND source_name=? AND source_record_id=?",o.id(),RecipeBatchImporter.id(ingredient),entry.price().provenance().source(),entry.price().provenance().externalId())==1);
                permit.validate(clock,"ROLLBACK");
            }
            require(snapshot(prepared.version()).digest().equals(receipt.beforeHash()));guard(permit.identity());return null;
        });
    }
}
