package com.foodai.backend.datafoundation;

import java.math.*;
import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.*;
import tools.jackson.databind.*;
import static com.foodai.backend.datafoundation.DataModel.*;

/** Pure, offline price preparation. A document cannot approve its own observations. */
public final class PriceCatalogPreparation {
    private PriceCatalogPreparation() {}
    public static final String REGION="DN_PILOT";
    public record Metadata(String basis,BigDecimal upper,Instant validUntil) {}
    public record Entry(String id,String ingredientKey,String ingredientRowHash,Price price,String conditions,Metadata metadata,ChainPriceCatalog.Metadata chain) {
        public Entry(String id,String key,String rowHash,Price price,String conditions){this(id,key,rowHash,price,conditions,null,null);}
        public Entry(String id,String key,String rowHash,Price price,String conditions,Metadata metadata){this(id,key,rowHash,price,conditions,metadata,null);}
    }
    public record Range(String ingredientKey,String basisUnit,String conditions,String status,int observations,
                        BigDecimal lower,BigDecimal upper,List<String> evidenceIds) {
        public Range { evidenceIds=List.copyOf(evidenceIds); }
    }
    /** Only the validating parser can construct a prepared value bound to document bytes. */
    public static final class Prepared {
        private final String documentHash,contextHash,ingredientsHash,nutritionHash;
        private final Map<String,String> targetHashes;
        private final List<Entry> points;
        private final List<Range> ranges;
        private final int unknown;
        private final int version;
        private final boolean recoveryOnly;
        private final String chainRegistryHash;
        private Prepared(String documentHash,String contextHash,String ingredientsHash,String nutritionHash,
                         Map<String,String> targetHashes,List<Entry> points,List<Range> ranges,int unknown,int version,boolean recoveryOnly,String chainRegistryHash){
            this.documentHash=documentHash;this.contextHash=contextHash;this.ingredientsHash=ingredientsHash;this.nutritionHash=nutritionHash;
            this.targetHashes=Map.copyOf(targetHashes);this.points=List.copyOf(points);this.ranges=List.copyOf(ranges);this.unknown=unknown;
            this.version=version;
            this.recoveryOnly=recoveryOnly;
            this.chainRegistryHash=chainRegistryHash;
        }
        public String documentHash(){return documentHash;}
        public String contextHash(){return contextHash;}
        public String ingredientsHash(){return ingredientsHash;}
        public String nutritionHash(){return nutritionHash;}
        public Map<String,String> targetHashes(){return targetHashes;}
        public List<Entry> points(){return points;}
        public List<Range> ranges(){return ranges;}
        public int unknown(){return unknown;}
        public int version(){return version;}
        public boolean recoveryOnly(){return recoveryOnly;}
        public String chainRegistryHash(){return chainRegistryHash;}
    }
    static void require(boolean ok){if(!ok)throw new IllegalArgumentException("DATA08 document/authority rejected");}
    static String text(JsonNode n,String k){return UsdaOfflineNutrition.text(n,k);}
    static String hash(byte[] bytes){return ReferenceRecipePreparation.bytesHash(bytes);}
    static boolean yes(JsonNode n,String k){return n.path(k).isBoolean()&&n.path(k).asBoolean();}
    static Instant instant(JsonNode n,String k){
        Instant i=Instant.parse(text(n,k));require(i.equals(i.truncatedTo(ChronoUnit.MILLIS)));return i;
    }
    static BigDecimal money(JsonNode n,String key){
        var v=UsdaOfflineNutrition.decimal(n.path(key));
        require(v!=null&&v.signum()>0&&v.scale()<=6&&v.compareTo(new BigDecimal("999999999999.999999"))<=0);return v;
    }
    static String checksum(JsonNode n,String key){String h=text(n,key);require(h.matches("[0-9a-f]{64}"));return h;}
    static String id(JsonNode n,String key){String s=text(n,key);require(s.matches("[a-zA-Z0-9_.:-]{1,200}"));return s;}
    static BigDecimal canonical(BigDecimal v,Unit u){return u==Unit.KG||u==Unit.L?v.multiply(new BigDecimal("1000")):v;}
    static String base(Unit u){return switch(u){case G,KG->"G";case ML,L->"ML";default->"PIECE";};}
    public static Prepared parse(byte[] document,byte[] contextBytes,Clock clock){
        return parse(document,contextBytes,clock,false);
    }
    /** Historical quote reconstruction only; never grants import/runtime eligibility. */
    public static Prepared parseForRecovery(byte[] document,byte[] contextBytes,Clock clock){
        return parse(document,contextBytes,clock,true);
    }
    private static Prepared parse(byte[] document,byte[] contextBytes,Clock clock,boolean recoveryOnly){
        return parse(document,contextBytes,null,clock,recoveryOnly);
    }
    public static Prepared parse(byte[] document,byte[] contextBytes,byte[] registryBytes,Clock clock){
        return parse(document,contextBytes,registryBytes,clock,false);
    }
    public static Prepared parseForRecovery(byte[] document,byte[] contextBytes,byte[] registryBytes,Clock clock){
        return parse(document,contextBytes,registryBytes,clock,true);
    }
    private static Prepared parse(byte[] document,byte[] contextBytes,byte[] registryBytes,Clock clock,boolean recoveryOnly){
        Objects.requireNonNull(clock);var mapper=new ObjectMapper();var d=mapper.readTree(document);var c=mapper.readTree(contextBytes);
        require(d.path("schemaVersion").isInt());
        int version=d.path("schemaVersion").asInt();require(version>=1&&version<=3);
        require((version==3?"FEATURE-COMPLETION-01":"DATA-08").equals(text(d,"task")));
        require(version==1?!d.has("pricingContract"):(version==3?ChainPriceCatalog.VERSION:"REC04_V1").equals(text(d,"pricingContract")));
        ChainPriceCatalog.Registry registry=null;
        if(version==3){
            require(registryBytes!=null);registry=ChainPriceCatalog.registry(registryBytes,clock);
            require(registry.hash().equals(checksum(d,"chainRegistrySha256"))&&d.path("chains").equals(mapper.readTree(registryBytes).path("chains")));
        }else require(!d.has("chains")&&!d.has("chainRegistrySha256")&&registryBytes==null);
        require(d.path("approved").isBoolean()&&!d.path("approved").asBoolean()&&"PENDING_OWNER_PRICE_APPROVAL".equals(text(d,"status")));
        require(REGION.equals(text(d,"region"))&&hash(contextBytes).equals(checksum(d,"catalogContextSha256")));
        require(!d.has("nutritionValues")&&!d.has("conversions")&&!d.has("recipes"));
        var ingredients=RecipeCatalogPreparation.rows(c.path("ingredients"));var nutrition=RecipeCatalogPreparation.rows(c.path("nutrition"));
        require(ingredients.size()==77&&nutrition.size()==69);
        var context=new HashMap<String,Map<String,Object>>();
        for(var row:ingredients)require(context.put(row.get("ingredient_key").toString(),row)==null);
        require(d.path("targets").isArray()&&d.path("targets").size()>=20&&d.path("targets").size()<=77);var targets=new LinkedHashMap<String,String>();
        for(var t:d.path("targets")){
            String key=text(t,"ingredientKey");var actual=context.get(key);require(actual!=null);
            String rowHash=NutritionBatchImporter.hash(List.of(actual));
            require(rowHash.equals(checksum(t,"ingredientRowSha256"))&&actual.get("food_state").equals(text(t,"state")));
            require(targets.put(key,rowHash)==null&&"UNKNOWN".equals(text(t,"priceStatus")));
        }
        require(d.path("sources").isArray()&&d.path("sources").size()<=10);var sources=new HashMap<String,JsonNode>();
        for(var source:d.path("sources"))require(sources.put(id(source,"id"),source)==null);
        require(d.path("observations").isArray()&&d.path("observations").size()<=231);
        var points=new ArrayList<Entry>();var ranges=new ArrayList<Range>();var ids=new HashSet<String>();var origins=new HashSet<String>();
        var counts=new HashMap<String,Integer>();int unknown=0;Instant now=clock.instant();
        for(var q:d.path("observations")){
            String observation=id(q,"id"),key=text(q,"ingredientKey"),kind=text(q,"kind");
            String bucket=version==3?key+"|"+q.path("chainId").asString()+"|"+q.path("priceScope").path("channel").asString():key;
            require(ids.add(observation)&&targets.containsKey(key)&&counts.merge(bucket,1,Integer::sum)<=3);
            if(version<3)require(!q.has("chainId")&&!q.has("priceScope"));
            if(version==1)require(!q.has("sourcePolicySha256")&&!q.has("priceConditions")&&!q.has("pricingContract")
                    &&(!q.has("costBasis")||Set.of("EDIBLE_VERIFIED","PURCHASE_MASS_ESTIMATE").contains(text(q,"costBasis"))));
            if("UNKNOWN".equals(kind)){text(q,"reason");require(q.path("amount").isMissingNode()||q.path("amount").isNull());unknown++;continue;}
            if(version>=2&&"CATALOG_ONLY".equals(q.path("runtimeEligibility").asString())){text(q,"reason");unknown++;continue;}
            require(Set.of("POINT","INTERVAL_SOURCE").contains(kind)&&REGION.equals(text(q,"region")));
            require(targets.get(key).equals(checksum(q,"ingredientRowSha256"))&&context.get(key).get("food_state").equals(text(q,"state")));
            if(version>=2){
                var source=sources.get(text(q,"sourceId"));
                var entry=typed(q,source,observation,key,targets.get(key),now,recoveryOnly);
                if(version==3){
                    var chain=registry.required(text(q,"chainId"));var scope=ChainPriceCatalog.scope(q.path("priceScope"));
                    entry=new Entry(entry.id(),entry.ingredientKey(),entry.ingredientRowHash(),entry.price(),entry.conditions(),entry.metadata(),
                            new ChainPriceCatalog.Metadata(chain,registry.hash(),checksum(q,"sourcePolicySha256"),scope));
                }
                require(origins.add(key+"|"+entry.price().provenance().source()+"|"+entry.price().provenance().externalId()));
                require(origins.add("evidence|"+key+"|"+entry.price().provenance().source()+"|"+entry.price().observedAt()+"|"+checksum(q,"observationEvidenceSha256")));
                points.add(entry);
                boolean interval=kind.equals("INTERVAL_SOURCE");
                ranges.add(new Range(key,base(entry.price().unit()),entry.conditions(),interval?"SOURCE_INTERVAL":"SINGLE_OBSERVATION",1,
                        interval?entry.price().amount().divide(canonical(entry.price().basisQuantity(),entry.price().unit()),MathContext.DECIMAL128):null,
                        interval?entry.metadata().upper().divide(canonical(entry.price().basisQuantity(),entry.price().unit()),MathContext.DECIMAL128):null,List.of(observation)));
                continue;
            }
            boolean purchase="PURCHASE_MASS_ESTIMATE".equals(q.path("costBasis").asString());
            if(purchase){
                // The shared runtime has no purchase/edible basis field. Never silently
                // turn a collected purchase quote into an edible-cost or licensed row.
                require("ESTIMATED".equals(text(q,"estimateStatus"))&&q.path("edibleBasisVerified").isBoolean()&&!yes(q,"edibleBasisVerified"));
                require("CATALOG_ONLY".equals(text(q,"runtimeEligibility"))&&"REVIEWED_PROPOSAL".equals(text(q,"reviewStatus")));
                require(kind.equals("POINT")&&"VND".equals(text(q,"currency")));
                money(q,"amount");money(q,"basisQuantity");
                require(Set.of("G","KG").contains(text(q,"unit")));
                Instant observed=instant(q,"observedAt"),retrieved=instant(q,"retrievedAt");
                require(!observed.isAfter(now)&&(recoveryOnly||!observed.isBefore(now.minus(Duration.ofDays(7))))&&!retrieved.isAfter(now)&&!retrieved.isBefore(observed));
                if(!q.path("validUntil").isMissingNode()&&!q.path("validUntil").isNull()){
                    Instant until=instant(q,"validUntil");require(until.isAfter(observed)&&(recoveryOnly||until.isAfter(now)));
                }
                var source=sources.get(text(q,"sourceId"));require(source!=null&&text(source,"url").startsWith("https://"));
                checksum(q,"observationEvidenceSha256");
                // Count as unavailable to runtime, not as a validated import point.
                unknown++;continue;
            }
            require(!q.has("costBasis")||"EDIBLE_VERIFIED".equals(text(q,"costBasis")));
            require(yes(q,"edibleBasisVerified")&&"REVIEWED_PROPOSAL".equals(text(q,"reviewStatus")));
            String condition=text(q,"conditions");require(Set.of("REGULAR_RETAIL","UNCONDITIONAL_PROMOTION").contains(condition));
            require("VND".equals(text(q,"currency"))&&"INCLUDED".equals(text(q,"taxStatus")));
            var unit=Unit.valueOf(text(q,"unit"));BigDecimal basis=money(q,"basisQuantity");
            if(unit==Unit.PIECE)require(yes(q,"pieceSpecificationVerified"));
            Instant observed=instant(q,"observedAt"),retrieved=instant(q,"retrievedAt");
            require(!observed.isAfter(now)&&(recoveryOnly||!observed.isBefore(now.minus(Duration.ofDays(7))))&&!retrieved.isAfter(now)&&!retrieved.isBefore(observed));
            Instant from=q.path("validFrom").isNull()||q.path("validFrom").isMissingNode()?null:instant(q,"validFrom");
            Instant until=q.path("validUntil").isNull()||q.path("validUntil").isMissingNode()?null:instant(q,"validUntil");
            require(from==null||!from.isAfter(observed));
            require(until==null||until.isAfter(observed));
            if(kind.equals("POINT")){
                require(until==null||until.isAfter(observed.plus(Duration.ofDays(7))));
                if(condition.equals("UNCONDITIONAL_PROMOTION"))require(until!=null);
            }
            var source=sources.get(text(q,"sourceId"));require(source!=null&&"EVIDENCE_REVIEWED".equals(text(source,"permissionStatus")));
            checksum(source,"permissionEvidenceSha256");String evidence=checksum(q,"observationEvidenceSha256");
            String sourceName=text(source,"name"),url=text(source,"url"),license=text(source,"license");
            String record=id(q,"sourceRecordId");Instant updated=q.path("sourceUpdatedAt").isNull()||q.path("sourceUpdatedAt").isMissingNode()?null:instant(q,"sourceUpdatedAt");
            require(updated==null||!updated.isAfter(retrieved));
            var provenance=new Provenance(sourceName,record,url,license,true,updated,retrieved);provenance.validate();
            // A private quote must not impersonate the special authored-recipe URN convention.
            require(url.startsWith("https://")&&origins.add(key+"|"+sourceName+"|"+record));
            require(origins.add("evidence|"+key+"|"+sourceName+"|"+observed+"|"+evidence));
            if(kind.equals("POINT")){
                var price=new Price(money(q,"amount"),basis,unit,"VND",REGION,observed,provenance);price.validate();
                points.add(new Entry(observation,key,targets.get(key),price,condition));
            }else{
                require(!q.has("amount"));var low=money(q,"lower");var high=money(q,"upper");require(low.compareTo(high)<=0);
                ranges.add(new Range(key,base(unit),condition,"SOURCE_INTERVAL",1,
                        low.divide(canonical(basis,unit),MathContext.DECIMAL128),high.divide(canonical(basis,unit),MathContext.DECIMAL128),List.of(observation)));
            }
        }
        var groups=new TreeMap<String,List<Entry>>();
        for(var p:points)if(p.metadata()==null)groups.computeIfAbsent(p.ingredientKey()+"|"+base(p.price().unit())+"|"+p.conditions(),k->new ArrayList<>()).add(p);
        for(var group:groups.values()){
            var first=group.getFirst();var rates=group.stream().map(e->e.price().amount().divide(canonical(e.price().basisQuantity(),e.price().unit()),MathContext.DECIMAL128)).toList();
            boolean multiple=group.size()>1;ranges.add(new Range(first.ingredientKey(),base(first.price().unit()),first.conditions(),multiple?"OBSERVED_MIN_MAX":"SINGLE_OBSERVATION",group.size(),
                    multiple?rates.stream().min(BigDecimal::compareTo).orElseThrow():null,multiple?rates.stream().max(BigDecimal::compareTo).orElseThrow():null,group.stream().map(Entry::id).toList()));
        }
        return new Prepared(hash(document),hash(contextBytes),NutritionBatchImporter.hash(ingredients),NutritionBatchImporter.hash(nutrition),targets,points,ranges,unknown,version,recoveryOnly,registry==null?null:registry.hash());
    }
    private static Entry typed(JsonNode q,JsonNode source,String observation,String key,String rowHash,Instant now,boolean recoveryOnly){
        require("ESTIMATED".equals(text(q,"estimateStatus"))&&"RUNTIME_ELIGIBLE_PROPOSAL".equals(text(q,"runtimeEligibility"))
                &&"REVIEWED_PROPOSAL".equals(text(q,"reviewStatus"))&&"VND".equals(text(q,"currency")));
        String basis=text(q,"costBasis");require(Set.of("PURCHASE_MASS_ESTIMATE","EDIBLE_MASS_REFERENCE").contains(basis));
        require(q.path("edibleBasisVerified").isBoolean()&&yes(q,"edibleBasisVerified")==basis.equals("EDIBLE_MASS_REFERENCE"));
        var unit=Unit.valueOf(text(q,"unit"));require(unit!=Unit.PIECE);
        if(basis.equals("PURCHASE_MASS_ESTIMATE"))require(unit==Unit.G||unit==Unit.KG);
        for(String evidence:List.of("regionEvidenceSha256","netMassEvidenceSha256","qualifierEvidenceSha256","observationEvidenceSha256"))checksum(q,evidence);
        require(source!=null&&"EVIDENCE_REVIEWED".equals(text(source,"permissionStatus")));
        checksum(source,"permissionEvidenceSha256");
        require(ReferenceRecipePreparation.contentHash(source).equals(checksum(q,"sourcePolicySha256")));
        var review=source.path("policyReview");checksum(review,"evidenceSha256");
        require("ALLOWED".equals(text(review,"accessDecision"))&&"FACTUAL_PRICE_STORAGE_DISPLAY".equals(text(review,"reuseScope"))
                &&!instant(review,"checkedAt").isAfter(now));
        Instant observed=instant(q,"observedAt"),retrieved=instant(q,"retrievedAt");
        require(!retrieved.isAfter(now)&&!retrieved.isBefore(observed));
        Instant updated=optionalInstant(q,"sourceUpdatedAt"),until=optionalInstant(q,"validUntil"),from=optionalInstant(q,"validFrom");
        require(updated==null||!updated.isAfter(retrieved));require(from==null||!from.isAfter(observed));
        if(q.has("sourceEffectiveThroughDate")){
            require(until!=null&&q.has("expiryEvidenceSha256"));
            var sourceZone=ZoneId.of(text(q,"sourceTimeZone"));
            require(LocalDate.parse(text(q,"sourceEffectiveThroughDate")).plusDays(1).atStartOfDay(sourceZone).toInstant().equals(until));
        }
        if(until!=null)checksum(q,"expiryEvidenceSha256");
        String condition=text(q,"conditions");require(Set.of("REGULAR_RETAIL","UNCONDITIONAL_PROMOTION").contains(condition));
        require(!condition.equals("UNCONDITIONAL_PROMOTION")||until!=null);
        require(Set.of("INCLUDED","UNKNOWN").contains(text(q,"taxStatus")));
        String kind=text(q,"kind");BigDecimal lower,upper;
        if(kind.equals("POINT")){require(!q.has("lower")&&!q.has("upper"));lower=money(q,"amount");upper=lower;}
        else{require(kind.equals("INTERVAL_SOURCE")&&!q.has("amount"));checksum(q,"intervalEvidenceSha256");lower=money(q,"lower");upper=money(q,"upper");require(lower.compareTo(upper)<=0);}
        String url=text(source,"url");require(url.startsWith("https://"));
        var provenance=new Provenance(text(source,"name"),id(q,"sourceRecordId"),url,text(source,"license"),true,updated,retrieved);provenance.validate();
        var price=new Price(lower,money(q,"basisQuantity"),unit,"VND",REGION,observed,provenance);price.validate();
        var entry=new Entry(observation,key,rowHash,price,condition,new Metadata(basis,upper,until));
        if(recoveryOnly){require(!observed.isAfter(now)&&(until==null||until.isAfter(observed)));}
        else fresh(entry,Clock.fixed(now,ZoneOffset.UTC));
        return entry;
    }
    static Instant optionalInstant(JsonNode q,String key){return q.path(key).isMissingNode()||q.path(key).isNull()?null:instant(q,key);}
    /** External trustedPin supplied by the Owner; never derive trust from the submitted receipt. */
    public static Set<String> authority(Prepared p,byte[] receipt,String trustedPin){
        require(trustedPin!=null&&trustedPin.matches("[0-9a-f]{64}")&&hash(receipt).equals(trustedPin)&&!p.points().isEmpty());
        var r=new ObjectMapper().readTree(receipt);
        require((p.version()==3?"FEATURE-COMPLETION-01":"DATA-08").equals(text(r,"task"))&&"FINAL_PRICE_APPROVAL".equals(text(r,"operation"))&&yes(r,"approved")&&r.path("schemaVersion").isInt()&&r.path("schemaVersion").asInt()==p.version());
        if(p.version()==2)require("REC04_V1".equals(text(r,"pricingContract")));
        if(p.version()==3)require(ChainPriceCatalog.VERSION.equals(text(r,"pricingContract"))&&p.chainRegistryHash().equals(checksum(r,"chainRegistrySha256")));
        require(p.documentHash().equals(checksum(r,"documentSha256"))&&p.contextHash().equals(checksum(r,"contextSha256"))&&REGION.equals(text(r,"region")));
        text(r,"reviewedBy");instant(r,"reviewedAt");require(r.path("approvedIds").isArray());var ids=new HashSet<String>();
        for(var id:r.path("approvedIds"))require(id.isString()&&ids.add(id.asString()));
        var eligible=new HashSet<>(p.points().stream().map(Entry::id).toList());
        require(!ids.isEmpty()&&(p.version()==1?ids.equals(eligible):eligible.containsAll(ids)));
        if(p.version()==3){
            require(r.path("selections").isArray()&&r.path("selections").size()==ids.size());var selected=new HashSet<String>();
            for(var selection:r.path("selections")){
                String observation=text(selection,"observationId");require(ids.contains(observation)&&selected.add(observation));
                var entry=p.points().stream().filter(e->e.id().equals(observation)).findFirst().orElseThrow();var chain=entry.chain();
                require(chain!=null&&chain.chain().id().equals(text(selection,"chainId"))&&chain.scope().channel().equals(text(selection,"channel"))
                    &&chain.sourcePolicyHash().equals(checksum(selection,"sourcePolicySha256"))
                    &&ReferenceRecipePreparation.contentHash(new ObjectMapper().valueToTree(chain.scope())).equals(checksum(selection,"priceScopeSha256")));
            }
        }
        return Set.copyOf(ids);
    }
    public static void fresh(Entry entry,Clock clock){
        Instant now=clock.instant();require(!entry.price().observedAt().isAfter(now)&&!entry.price().observedAt().isBefore(now.minus(Duration.ofDays(7))));
        if(entry.metadata()!=null&&entry.metadata().validUntil()!=null)require(entry.metadata().validUntil().isAfter(entry.price().observedAt())&&now.isBefore(entry.metadata().validUntil()));
    }
}
