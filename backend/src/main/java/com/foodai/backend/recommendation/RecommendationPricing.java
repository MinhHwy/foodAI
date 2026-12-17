package com.foodai.backend.recommendation;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.foodai.backend.datafoundation.DataModel.*;
import java.math.*;
import java.time.*;
import java.util.*;
import static com.foodai.backend.recommendation.RecommendationContract.*;
import com.foodai.backend.datafoundation.ChainPriceCatalog;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonUnwrapped;

/** Pure REC04 price policy. No storage, provider calls, yield or package assumptions. */
public final class RecommendationPricing {
    private RecommendationPricing() {}
    public enum Basis { PURCHASE_MASS_ESTIMATE, EDIBLE_MASS_REFERENCE, LEGACY_UNSPECIFIED, MIXED, UNKNOWN }
    public record Quote(BigDecimal lower,BigDecimal upper,BigDecimal basisQuantity,Unit unit,String region,
                        Instant observedAt,Instant validUntil,Basis basis,String conditions,Provenance source,ChainPriceCatalog.Metadata chain) {
        public Quote(BigDecimal lower,BigDecimal upper,BigDecimal basisQuantity,Unit unit,String region,Instant observedAt,Instant validUntil,Basis basis,String conditions,Provenance source){this(lower,upper,basisQuantity,unit,region,observedAt,validUntil,basis,conditions,source,null);}
        public static Quote legacy(Price p) { return p==null?null:new Quote(p.amount(),p.amount(),p.basisQuantity(),p.unit(),p.region(),p.observedAt(),null,Basis.LEGACY_UNSPECIFIED,"REGULAR_RETAIL",p.provenance()); }
    }
    public record Raw(BigDecimal lower,BigDecimal upper,int known,int missing,Basis basis) {}
    public record CostRange(String status,Basis basis,BigDecimal lower,BigDecimal upper,BigDecimal knownLower,
                            BigDecimal knownUpper,BigDecimal perPersonLower,BigDecimal perPersonUpper,
                            int missingIngredientCount,@JsonIgnore Raw raw) {}
    public record UnitPrice(String kind,BigDecimal lower,BigDecimal upper,BigDecimal basisQuantity,Unit unit,
                            String currency,String region,Instant observedAt,Instant validUntil,
                            boolean referenceOnly,List<Provenance> sources,
                            @JsonInclude(JsonInclude.Include.NON_NULL) String chainId,
                            @JsonInclude(JsonInclude.Include.NON_NULL) ChainPriceCatalog.Scope priceScope) {
        public UnitPrice(String kind,BigDecimal lower,BigDecimal upper,BigDecimal basisQuantity,Unit unit,String currency,String region,Instant observedAt,Instant validUntil,boolean referenceOnly,List<Provenance> sources){this(kind,lower,upper,basisQuantity,unit,currency,region,observedAt,validUntil,referenceOnly,sources,null,null);}
    }
    public record LinePricing(Basis basis,String quality,String eligibility,List<String> reasonCodes,UnitPrice unitPrice,CostRange cost) {}
    public record BudgetAssessment(String status,BigDecimal budgetVnd,boolean guaranteed) {}
    public record LineRef(int mealNumber,String recipeKey,int lineIndex) {}
    public record ShoppingRow(String ingredientKey,FoodState state,BigDecimal quantity,Unit unit,Basis basis,
                              List<Provenance> sourceRefs,CostRange cost,List<LineRef> contributingLines) {}
    public record ShoppingScope(String scope,Integer mealNumber,CostRange cost,List<ShoppingRow> rows) {}
    public record ChainSummary(ChainPriceCatalog.Chain chain,String priceChannel,String priceScopeType,boolean referenceOnly,
                               @JsonInclude(JsonInclude.Include.ALWAYS) String menuContextHash,boolean comparisonSupported,String branchApplicability) {}
    public record Summary(String currency,String quality,Instant evaluatedAt,CostRange menuCost,
                          BudgetAssessment budgetAssessment,List<ShoppingScope> shoppingScopes,
                          @JsonUnwrapped @JsonInclude(JsonInclude.Include.NON_NULL) ChainSummary chainSummary) {
        public Summary(String currency,String quality,Instant evaluatedAt,CostRange menuCost,BudgetAssessment budgetAssessment,List<ShoppingScope> shoppingScopes){this(currency,quality,evaluatedAt,menuCost,budgetAssessment,shoppingScopes,null);}
    }
    public static BigDecimal canonical(BigDecimal q,Unit u) { return u==Unit.KG||u==Unit.L?q.multiply(BigDecimal.valueOf(1000)):q; }
    public static Unit base(Unit u) { return switch(u) { case G,KG->Unit.G; case ML,L->Unit.ML; default->Unit.PIECE; }; }
    private static Basis mixed(Basis a,Basis b) { return a==Basis.UNKNOWN?b:b==Basis.UNKNOWN?a:a==b?a:Basis.MIXED; }
    private static BigDecimal down(BigDecimal v) { return v==null?null:v.setScale(2,RoundingMode.FLOOR); }
    private static BigDecimal up(BigDecimal v) { return v==null?null:v.setScale(2,RoundingMode.CEILING); }
    public static CostRange range(Raw r,int people) {
        boolean complete=r.missing()==0, any=r.known()>0;
        BigDecimal low=any?r.lower():complete?BigDecimal.ZERO:null,high=any?r.upper():complete?BigDecimal.ZERO:null;
        String status=complete?(any?"COMPLETE":"EMPTY"):any?"PARTIAL":"UNKNOWN";
        return new CostRange(status,r.basis(),complete?down(low):null,complete?up(high):null,down(low),up(high),
                complete?low.divide(BigDecimal.valueOf(people),2,RoundingMode.FLOOR):null,
                complete?high.divide(BigDecimal.valueOf(people),2,RoundingMode.CEILING):null,r.missing(),r);
    }
    public static CostRange unknown(int missing,int people) { return new CostRange("UNKNOWN",Basis.UNKNOWN,null,null,null,null,null,null,missing,new Raw(BigDecimal.ZERO,BigDecimal.ZERO,0,missing,Basis.UNKNOWN)); }
    public static CostRange sum(Collection<CostRange> values,int people) {
        BigDecimal low=BigDecimal.ZERO,high=BigDecimal.ZERO;int known=0,missing=0;Basis basis=Basis.UNKNOWN;
        for(var v:values) { var r=Objects.requireNonNull(v.raw());low=low.add(r.lower());high=high.add(r.upper());known+=r.known();missing+=r.missing();basis=mixed(basis,r.basis()); }
        return range(new Raw(low,high,known,missing,basis),people);
    }
    public static String eligibility(Quote q,Unit quantityUnit,String region,Instant now) {
        if(q==null)return "MISSING";
        // Scoped quotes never inherit the unscoped legacy basis policy, including direct API callers.
        if(q.chain()!=null&&q.basis()!=Basis.PURCHASE_MASS_ESTIMATE&&q.basis()!=Basis.EDIBLE_MASS_REFERENCE)return "UNKNOWN_BASIS";
        if(q.lower()==null||q.upper()==null||q.basisQuantity()==null||q.lower().signum()<0||q.upper().compareTo(q.lower())<0||q.basisQuantity().signum()<=0||q.unit()==null)return "MISSING";
        if(q.source()==null)return "SOURCE_UNAPPROVED";
        try { q.source().validate(); } catch(IllegalArgumentException invalid) { return "SOURCE_UNAPPROVED"; }
        if(region==null||!region.equals(q.region()))return "REGION_MISMATCH";
        if(q.observedAt()==null)return "STALE";
        if(q.observedAt().isAfter(now))return "FUTURE";
        if(q.observedAt().isBefore(now.minus(Duration.ofDays(7))))return "STALE";
        if(q.validUntil()!=null&&(!q.validUntil().isAfter(q.observedAt())||!now.isBefore(q.validUntil())))return "EXPIRED";
        if(q.basis()==null||q.basis()==Basis.UNKNOWN||q.basis()==Basis.MIXED)return "UNKNOWN_BASIS";
        if(!Set.of("REGULAR_RETAIL","UNCONDITIONAL_PROMOTION").contains(q.conditions()==null?"":q.conditions()) || "UNCONDITIONAL_PROMOTION".equals(q.conditions())&&q.validUntil()==null)return "CONDITIONAL_PRICE";
        if(quantityUnit==null||base(quantityUnit)!=base(q.unit()))return "UNIT_MISMATCH";
        // PIECE equivalence cannot be established from the current stored quote.
        if(quantityUnit==Unit.PIECE)return "UNIT_MISMATCH";
        return "ELIGIBLE";
    }
    public static LinePricing line(Quote quote,BigDecimal quantity,Unit unit,String region,Instant now,int people) {
        String eligible=eligibility(quote,unit,region,now);Basis basis=quote==null||quote.basis()==null||quote.basis()==Basis.MIXED?Basis.UNKNOWN:quote.basis();
        if(!eligible.equals("ELIGIBLE"))return new LinePricing(basis,"ESTIMATED",eligible,List.of(eligible),null,range(new Raw(BigDecimal.ZERO,BigDecimal.ZERO,0,1,basis),people));
        if(quantity==null||quantity.signum()<=0)throw new IllegalArgumentException("Invalid price quantity");
        BigDecimal mass=canonical(quantity,unit),denominator=canonical(quote.basisQuantity(),quote.unit());
        BigDecimal low=mass.multiply(quote.lower()).divide(denominator,18,RoundingMode.FLOOR);
        BigDecimal high=mass.multiply(quote.upper()).divide(denominator,18,RoundingMode.CEILING);
        var price=new UnitPrice(quote.lower().compareTo(quote.upper())==0?"POINT":"RANGE",quote.lower(),quote.upper(),quote.basisQuantity(),quote.unit(),"VND",quote.region(),quote.observedAt(),quote.validUntil(),true,List.of(quote.source()),
                quote.chain()==null?null:quote.chain().chain().id(),quote.chain()==null?null:quote.chain().scope());
        return new LinePricing(basis,"ESTIMATED",eligible,List.of(),price,range(new Raw(low,high,1,0,basis),people));
    }
    public static BudgetAssessment assess(CostRange cost,BigDecimal budget) {
        String status=!cost.status().equals("COMPLETE")?"UNVERIFIED_COST":cost.upper().compareTo(budget)<=0?"WITHIN_REFERENCE_BUDGET":cost.lower().compareTo(budget)>0?"OVER_REFERENCE_BUDGET":"UNCERTAIN_RANGE";
        return new BudgetAssessment(status,budget,false);
    }
    private record Group(String key,String name,FoodState state,Unit unit,Basis basis,UnitPrice price,Provenance ingredientSource,Provenance nutritionSource) {}
    private static final class Acc {
        BigDecimal quantity=BigDecimal.ZERO;final List<CostRange> costs=new ArrayList<>();final List<LineRef> refs=new ArrayList<>();
    }
    private static ShoppingScope shopping(List<Meal> meals,Integer selected,int people) {
        var groups=new LinkedHashMap<Group,Acc>();
        for(var meal:meals) { if(selected!=null&&meal.mealNumber()!=selected)continue;
            for(var dish:meal.dishes())for(int n=0;n<dish.ingredients().size();n++){
                var i=dish.ingredients().get(n);var p=Objects.requireNonNull(i.pricing());
                var group=new Group(i.key(),i.name(),i.state(),base(i.unit()),p.basis(),p.unitPrice(),i.ingredientSource(),i.nutritionSource());
                var acc=groups.computeIfAbsent(group,k->new Acc());acc.quantity=acc.quantity.add(canonical(i.quantity(),i.unit()));acc.costs.add(p.cost());acc.refs.add(new LineRef(meal.mealNumber(),dish.recipeKey(),n));
            }
        }
        List<ShoppingRow> rows=new ArrayList<>();
        groups.forEach((g,a)->rows.add(new ShoppingRow(g.key(),g.state(),a.quantity,g.unit(),g.basis(),g.price()==null?List.of():g.price().sources(),sum(a.costs,people),List.copyOf(a.refs))));
        return new ShoppingScope(selected==null?"ALL_MENU":"MEAL",selected,sum(rows.stream().map(ShoppingRow::cost).toList(),people),List.copyOf(rows));
    }
    public static Summary summary(List<Meal> meals,int people,BigDecimal budget,Instant now) {
        if(meals.isEmpty())return new Summary("VND","ESTIMATED",now,unknown(0,people),new BudgetAssessment("NOT_ASSESSED",budget,false),List.of());
        List<ShoppingScope> scopes=new ArrayList<>();scopes.add(shopping(meals,null,people));for(var meal:meals)scopes.add(shopping(meals,meal.mealNumber(),people));
        CostRange menu=sum(meals.stream().map(Meal::pricing).toList(),people);
        return new Summary("VND","ESTIMATED",now,menu,assess(menu,budget),List.copyOf(scopes));
    }
    /** Date-only source campaigns end at local next-day midnight, never JVM default zone. */
    public static Instant throughDate(LocalDate through,ZoneId sourceZone) { return through.plusDays(1).atStartOfDay(sourceZone).toInstant(); }
}
