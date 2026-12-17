package com.foodai.backend.recommendation;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.*;
import java.util.*;
import tools.jackson.databind.*;
import static com.foodai.backend.recommendation.CookHomeCostCalculator.*;

/** A pinned local catalog, not a retailer API or a substitute for DATA08 approval. */
public final class CookHomePriceCatalog {
    public record Source(String kind,String sourceName,String sourceUrl,String externalId,String estimationBasis,
                         boolean permissionVerified,Instant observedAt,Instant updatedAt) {}
    public record Quote(long ingredientId,String ingredientKey,String state,Unit unit,BigDecimal basisQuantity,
                        Range prices,String region,String basis,String method,Verification verificationStatus,
                        String confidence,Instant updatedAt,Instant validUntil,List<Source> sources,
                        BigDecimal packSize,String shoppingGroup,Map<Unit,BigDecimal> conversionFactors) {
        public Quote { sources=List.copyOf(sources);conversionFactors=Map.copyOf(conversionFactors); }
        public Quote(long id,String key,String state,Unit unit,BigDecimal basis,Range prices,String region,String priceBasis,String method,
                     Verification status,String confidence,Instant updated,Instant until,List<Source> sources,BigDecimal pack,String group){
            this(id,key,state,unit,basis,prices,region,priceBasis,method,status,confidence,updated,until,sources,pack,group,Map.of());
        }
        public BigDecimal quantity(BigDecimal value,Unit from){
            BigDecimal normalized=canonical(value,from);Unit sourceUnit=base(from);
            if(sourceUnit==unit)return normalized;
            BigDecimal factor=conversionFactors.get(sourceUnit);if(factor==null)throw new IllegalArgumentException("UNIT_MISMATCH");
            return normalized.multiply(factor);
        }
        public boolean eligible(String requested,Instant now) {
            return region.equals(requested) && !updatedAt.isAfter(now) && now.isBefore(validUntil)
                    && (verificationStatus!=Verification.VERIFIED || !updatedAt.isBefore(now.minus(Duration.ofDays(7)))
                    && sources.stream().allMatch(s->s.observedAt()!=null && !s.observedAt().isAfter(now)
                        && !s.observedAt().isBefore(now.minus(Duration.ofDays(7)))));
        }
        public Map<String,Object> present() {
            var result=new LinkedHashMap<String,Object>();
            result.put("verificationStatus",verificationStatus);result.put("confidence",confidence);result.put("unit",unit);
            result.put("basisQuantity",basisQuantity);result.put("minimum",prices.lower());result.put("reference",prices.reference());
            result.put("maximum",prices.upper());result.put("currency","VND");result.put("region",region);result.put("basis",basis);
            result.put("method",method);result.put("updatedAt",updatedAt);result.put("validUntil",validUntil);
            result.put("sources",sources);result.put("reasonCodes",List.of());return Collections.unmodifiableMap(result);
        }
    }
    private final String version;
    private final List<Quote> quotes;
    private final boolean available;
    CookHomePriceCatalog(String version,List<Quote> quotes) { this(version,quotes,true); }
    private CookHomePriceCatalog(String version,List<Quote> quotes,boolean available) { this.version=version;this.quotes=List.copyOf(quotes);this.available=available; }
    static CookHomePriceCatalog unavailable(){return new CookHomePriceCatalog("UNAVAILABLE",List.of(),false);}
    public boolean available(){return available;}
    public String version(){return version;}
    public Set<String> eligibleReferenceRegions(Instant now) {
        return quotes.stream().filter(q->q.eligible(q.region(),now)).map(Quote::region)
                .collect(java.util.stream.Collectors.toUnmodifiableSet());
    }
    public Optional<Quote> find(long id,String key,String state,String region,Instant now) {
        return quotes.stream().filter(q->q.ingredientId==id && q.ingredientKey.equals(key) && q.state.equals(state) && q.eligible(region,now)).findFirst();
    }
    static String string(JsonNode n,String field) {return CookHomeContract.text(n.get(field),2048);}
    static BigDecimal positive(JsonNode n,String field) {return CookHomeContract.decimal(n.get(field),new BigDecimal(".000001"),new BigDecimal("1000000000000"),6);}
    static Instant instant(JsonNode n,String field) {return Instant.parse(string(n,field));}
    public static CookHomePriceCatalog read(byte[] bytes,String expectedHash) {
        try {
            if(bytes.length>1024*1024 || expectedHash==null || !expectedHash.matches("[a-f0-9]{64}"))throw new IllegalArgumentException("Unapproved catalog pin");
            byte[] normalized=new String(bytes,StandardCharsets.UTF_8).replace("\r\n","\n").getBytes(StandardCharsets.UTF_8);
            if(!HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(normalized)).equals(expectedHash))throw new IllegalArgumentException("Unapproved catalog pin");
            JsonNode root=new ObjectMapper().readTree(normalized);
            if(!root.path("approved").isBoolean() || !root.path("approved").asBoolean() || !root.path("entries").isArray())throw new IllegalArgumentException("Unapproved catalog");
            String version=string(root,"catalogVersion");var entries=new ArrayList<Quote>();Set<String> seen=new HashSet<>();
            for(JsonNode item:root.get("entries")) {
                long id=CookHomeContract.id(item.get("ingredientId"));String key=string(item,"ingredientKey"),state=string(item,"state"),region=string(item,"region");
                if(!seen.add(id+"|"+state+"|"+region) || !Set.of("RAW","COOKED","UNKNOWN").contains(state))throw new IllegalArgumentException("Duplicate identity");
                if("UNKNOWN".equals(string(item,"verificationStatus")))continue;
                Verification quality=Verification.valueOf(string(item,"verificationStatus"));Unit unit=Unit.valueOf(string(item,"unit"));
                if(base(unit)!=unit)throw new IllegalArgumentException("Noncanonical quote unit");
                Range prices=new Range(CookHomeContract.decimal(item.get("minimum"),BigDecimal.ZERO,new BigDecimal("1000000000000"),6),
                        CookHomeContract.decimal(item.get("reference"),BigDecimal.ZERO,new BigDecimal("1000000000000"),6),
                        CookHomeContract.decimal(item.get("maximum"),BigDecimal.ZERO,new BigDecimal("1000000000000"),6));
                String basis=string(item,"basis"),method=string(item,"method"),confidence=string(item,"confidence"),group=string(item,"shoppingGroup");
                if(!Set.of("PURCHASE_MASS_ESTIMATE","EDIBLE_MASS_REFERENCE","COUNT_ESTIMATE").contains(basis) ||
                        !Set.of("DIRECT","MEDIAN","WEIGHTED_MEDIAN","AI_ASSISTED_ESTIMATE","DOCUMENTED_ESTIMATE").contains(method) ||
                        !Set.of("HIGH","MEDIUM","LOW","UNKNOWN").contains(confidence) ||
                        !Set.of("MEAT","VEGETABLES","SEAFOOD","STAPLES","GENERAL").contains(group) || !"VND".equals(string(item,"currency")))throw new IllegalArgumentException("Invalid price metadata");
                Instant updated=instant(item,"updatedAt"),until=instant(item,"validUntil");if(!until.isAfter(updated))throw new IllegalArgumentException("Invalid expiry");
                var sources=new ArrayList<Source>();
                if(!item.path("sources").isArray() || item.path("sources").isEmpty())throw new IllegalArgumentException("Missing price basis");
                for(JsonNode s:item.get("sources")) {
                    String kind=string(s,"kind"),name=string(s,"sourceName"),url=s.path("sourceUrl").isNull()?null:string(s,"sourceUrl");
                    if(url!=null){var uri=java.net.URI.create(url);if(!"https".equals(uri.getScheme())||uri.getHost()==null||uri.getUserInfo()!=null)throw new IllegalArgumentException("Invalid source URL");}
                    String estimation=s.path("estimationBasis").isNull()?null:string(s,"estimationBasis");
                    Instant observed=s.path("observedAt").isNull()?null:instant(s,"observedAt");
                    boolean permission=s.path("permissionVerified").isBoolean()&&s.path("permissionVerified").asBoolean();
                    if(!Set.of("OBSERVATION","ESTIMATION").contains(kind) || "ESTIMATION".equals(kind)&&estimation==null ||
                            quality==Verification.VERIFIED&&(!"OBSERVATION".equals(kind)||!permission||observed==null||url==null))throw new IllegalArgumentException("Invalid verification basis");
                    Instant sourceUpdated=instant(s,"updatedAt");
                    if(sourceUpdated.isAfter(updated)||observed!=null&&observed.isAfter(updated))throw new IllegalArgumentException("Future source evidence");
                    sources.add(new Source(kind,name,url,s.path("externalId").isNull()?null:string(s,"externalId"),estimation,permission,observed,sourceUpdated));
                }
                if(quality==Verification.VERIFIED&&!Set.of("DIRECT","MEDIAN","WEIGHTED_MEDIAN").contains(method))throw new IllegalArgumentException("Estimate method cannot verify market price");
                if(Set.of("MEDIAN","WEIGHTED_MEDIAN").contains(method)){
                    JsonNode observations=item.path("observations");
                    if(!observations.isArray()||observations.size()<2||observations.size()>100)throw new IllegalArgumentException("Observation aggregation evidence required");
                    var values=new ArrayList<BigDecimal>();var weights=new HashMap<BigDecimal,BigDecimal>();
                    Set<Integer> usedSources=new HashSet<>();
                    for(JsonNode observation:observations){
                        CookHomeContract.fields(observation,Set.of("amount","sourceIndex","weight","weightEvidence"));
                        int source=CookHomeContract.integer(observation.get("sourceIndex"),0,sources.size()-1);
                        if(!usedSources.add(source))throw new IllegalArgumentException("Duplicate observation evidence");
                        if(!sources.get(source).kind().equals("OBSERVATION")||!sources.get(source).permissionVerified())throw new IllegalArgumentException("Unapproved observation");
                        BigDecimal amount=CookHomeContract.decimal(observation.get("amount"),BigDecimal.ZERO,new BigDecimal("1000000000000"),6);
                        values.add(amount);
                        BigDecimal weight=BigDecimal.ONE;
                        if(method.equals("WEIGHTED_MEDIAN")){weight=positive(observation,"weight");string(observation,"weightEvidence");}
                        weights.merge(amount,weight,BigDecimal::add);
                    }
                    values.sort(Comparator.naturalOrder());BigDecimal reference;
                    if(method.equals("MEDIAN"))reference=values.size()%2==1?values.get(values.size()/2):values.get(values.size()/2-1).add(values.get(values.size()/2)).divide(new BigDecimal("2"));
                    else{
                        BigDecimal half=weights.values().stream().reduce(BigDecimal.ZERO,BigDecimal::add).divide(new BigDecimal("2"));
                        BigDecimal cumulative=BigDecimal.ZERO;reference=values.getLast();
                        for(BigDecimal value:values.stream().distinct().toList()){cumulative=cumulative.add(weights.get(value));if(cumulative.compareTo(half)>=0){reference=value;break;}}
                    }
                    Range computed=new Range(values.getFirst(),reference,values.getLast());
                    if(prices.lower().compareTo(computed.lower())!=0||prices.reference().compareTo(computed.reference())!=0||prices.upper().compareTo(computed.upper())!=0)throw new IllegalArgumentException("Observation statistic mismatch");
                }
                var conversions=new EnumMap<Unit,BigDecimal>(Unit.class);
                if(item.has("conversionFactors")){
                    JsonNode factors=item.get("conversionFactors");CookHomeContract.fields(factors,Set.of("G","ML","PIECE"));
                    for(String from:factors.propertyNames())conversions.put(Unit.valueOf(from),positive(factors,from));
                    if(!conversions.isEmpty()){
                        String conversionBasis=string(item,"conversionBasis");
                        if(quality!=Verification.ESTIMATED||sources.stream().noneMatch(s->s.kind().equals("ESTIMATION")&&s.estimationBasis().contains(conversionBasis)))throw new IllegalArgumentException("Conversion estimation evidence required");
                    }
                }
                BigDecimal pack=item.path("packSize").isNull()?null:positive(item,"packSize");
                if(pack!=null){
                    String packBasis=string(item,"packBasis");
                    // Do not infer a verified package size merely from a verified unit price.
                    if(!string(item,"packVerificationStatus").equals(quality.name()) || CookHomeContract.integer(item.get("packSourceIndex"),0,sources.size()-1)!=0)
                        throw new IllegalArgumentException("Package evidence must be explicit");
                    if(quality==Verification.ESTIMATED && (sources.getFirst().estimationBasis()==null||!sources.getFirst().estimationBasis().contains(packBasis)))
                        throw new IllegalArgumentException("Missing package estimation basis");
                }
                entries.add(new Quote(id,key,state,unit,positive(item,"basisQuantity"),prices,region,basis,method,quality,confidence,updated,until,sources,
                        pack,group,conversions));
            }
            return new CookHomePriceCatalog(version,entries);
        } catch(Exception invalid) {throw new IllegalArgumentException("Invalid or unapproved Cook catalog");}
    }
    public static Map<String,Object> unknownPrice(Unit unit,String reason) {
        var result=new LinkedHashMap<String,Object>();
        result.put("verificationStatus","UNKNOWN");result.put("confidence","UNKNOWN");result.put("unit",unit);result.put("basisQuantity",BigDecimal.ONE);
        for(String key:List.of("minimum","reference","maximum","region","updatedAt","validUntil"))result.put(key,null);
        result.put("currency","VND");result.put("basis","UNKNOWN");result.put("method","UNKNOWN");result.put("sources",List.of());result.put("reasonCodes",List.of(reason));return result;
    }
}
