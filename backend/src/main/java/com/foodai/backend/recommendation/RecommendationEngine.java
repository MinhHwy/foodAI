package com.foodai.backend.recommendation;

import java.math.*;
import java.time.*;
import java.util.*;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import com.foodai.backend.datafoundation.*;
import static com.foodai.backend.recommendation.RecommendationContract.*;

/** Deterministic bounded beam search over combinations, not saved/precomputed menus. */
public final class RecommendationEngine {
    public static final int CANDIDATE_LIMIT=30, BEAM_WIDTH=128, EXPANSION_LIMIT=50000;
    private final RecipeCalculator calculator=new RecipeCalculator();
    private final Clock clock; private final Duration priceAge;
    private final Validator validator;
    public RecommendationEngine(Clock clock,Duration priceAge,Validator validator) {
        if (priceAge==null || priceAge.isZero() || priceAge.isNegative()) throw new IllegalArgumentException("Invalid price policy");
        this.clock=clock; this.priceAge=priceAge; this.validator=validator;
    }
    private record Evaluated(Dish dish, boolean completeCost, BigDecimal cost, int knownNutrition, String identity, RecommendationPricing.CostRange pricing, double nutritionQuality) {}
    private record State(List<Integer> indices, Set<String> identities, BigDecimal cost, boolean completeCost, int nutrition, RecommendationPricing.CostRange pricing, double nutritionQuality) {}

    public Instant evaluationTime() { return clock.instant(); }
    public Response recommend(Request request,Catalog catalog) { return recommend(request,catalog,evaluationTime()); }
    public Response recommend(Request request,Catalog catalog,Instant now) {
        if (request==null || !validator.validate(request).isEmpty()) throw new IllegalArgumentException("INVALID_RECOMMENDATION_REQUEST");
        boolean aware=request.pricingMode()!=PricingMode.LEGACY_SCALAR; List<Evaluated> recipes=new ArrayList<>();
        List<Candidate> ordered=catalog.candidates().stream().sorted(Comparator.comparingLong(Candidate::id)).toList();
        int considered=0; boolean truncated=catalog.truncated();
        for (Candidate candidate:ordered) {
            if (considered++>=CANDIDATE_LIMIT) { truncated=true; break; }
            try {
                if (!candidate.published()) continue;
                var recipe=candidate.recipe(); recipe.validate();
                if ((recipe.foodId()!=null && request.excludedFoodIds().contains(recipe.foodId())) || recipe.ingredients().stream()
                        .anyMatch(line -> request.excludedIngredientKeys().contains(line.ingredientKey()))) continue;
                List<RecipeCalculator.Input> inputs=new ArrayList<>(); List<IngredientAmount> ingredients=new ArrayList<>();
                BigDecimal knownCost=BigDecimal.ZERO; int missingCost=0;
                for (var line:recipe.ingredients()) {
                    var data=candidate.ingredients().get(line.ingredientKey());
                    if (data==null || !line.ingredientKey().equals(data.ingredient().key())) throw DataModel.invalid();
                    data.ingredient().validate();
                    // Round UP fractional demand so a truncated scale never understates required cost.
                    BigDecimal quantity=line.quantity().multiply(BigDecimal.valueOf(request.people()))
                            .divide(recipe.servings(),12,RoundingMode.CEILING);
                    var quote=data.quote()!=null?data.quote():RecommendationPricing.Quote.legacy(data.price());
                    if(request.pricingMode()==PricingMode.CHAIN_REFERENCE_V1 && (quote==null||quote.chain()==null||!request.chainId().equals(quote.chain().chain().id())||!request.priceChannel().equals(quote.chain().scope().channel()))) quote=null;
                    var pricing=aware?RecommendationPricing.line(quote,quantity,line.unit(),request.region(),now,request.people()):null;
                    var scalar=data.price();
                    if(aware) scalar=pricing.unitPrice()!=null && pricing.unitPrice().kind().equals("POINT")?new DataModel.Price(quote.lower(),quote.basisQuantity(),quote.unit(),"VND",quote.region(),quote.observedAt(),quote.source()):null;
                    var input=new RecipeCalculator.Input(quantity,line.unit(),data.ingredient().state(),null,data.nutrition(),scalar);
                    inputs.add(input);
                    BigDecimal cost=cost(input,request.region(),now);
                    if (cost==null) missingCost++; else knownCost=knownCost.add(cost);
                    ingredients.add(new IngredientAmount(line.ingredientKey(),data.ingredient().name(),data.ingredient().state(),quantity,line.unit(),
                            data.ingredient().provenance(),data.nutrition()==null?null:data.nutrition().provenance(),aware?(pricing.unitPrice()==null?null:quote.source()):(cost==null?null:data.price().provenance()),pricing));
                }
                var calculated=calculator.calculate(inputs,BigDecimal.valueOf(request.people()),request.region()==null ? "NO_REGION" : request.region(),now,priceAge);
                var metrics=new LinkedHashMap<>(calculated.metrics());
                BigDecimal subtotal=missingCost==inputs.size()?null:knownCost.setScale(2,RoundingMode.CEILING);
                boolean complete=missingCost==0;
                var coverage=complete?RecipeCalculator.Coverage.COMPLETE:subtotal==null?RecipeCalculator.Coverage.UNKNOWN:RecipeCalculator.Coverage.PARTIAL;
                metrics.put("costVnd",new RecipeCalculator.Metric(coverage,complete?subtotal:null,subtotal,
                        complete?subtotal.divide(BigDecimal.valueOf(request.people()),2,RoundingMode.HALF_UP):null,
                        subtotal==null?null:subtotal.divide(BigDecimal.valueOf(request.people()),2,RoundingMode.HALF_UP),missingCost));
                var dishPrice=aware?RecommendationPricing.sum(ingredients.stream().map(i->i.pricing().cost()).toList(),request.people()):null;
                int known=(int)metrics.entrySet().stream().filter(e->!e.getKey().equals("costVnd") && e.getValue().status()==RecipeCalculator.Coverage.COMPLETE).count();
                String identity=recipe.foodId()!=null ? "food:"+recipe.foodId() : "recipe:"+recipe.key();
                double nutritionQuality = computeNutritionQuality(metrics);
                var dish=new Dish(candidate.id(),recipe.key(),recipe.foodId(),recipe.title(),BigDecimal.valueOf(request.people()),
                        List.copyOf(ingredients),recipe.steps(),recipe.provenance(),new RecipeCalculator.Result(Collections.unmodifiableMap(metrics),calculated.basis(),true),dishPrice,
                        generateDishMatchReasons(metrics,aware?dishPrice:null,request.budgetVnd()));
                recipes.add(new Evaluated(dish,aware?dishPrice.status().equals("COMPLETE"):complete,subtotal==null?BigDecimal.ZERO:subtotal,known,identity,dishPrice,nutritionQuality));
            } catch (IllegalArgumentException | NullPointerException invalid) {
                // Invalid/unlicensed recipe is excluded; never manufacture missing data.
            }
        }
        if (recipes.isEmpty()) return empty("NO_ELIGIBLE_RECIPES",request,0,0,truncated,now);
        int slots=request.mealCount()*request.dishesPerMeal();
        if (recipes.stream().map(Evaluated::identity).distinct().count()<slots)
            return empty("INSUFFICIENT_DISTINCT_RECIPES",request,recipes.size(),0,truncated,now);
        Comparator<State> ranking=Comparator.<State,Integer>comparing(s->aware?(RecommendationPricing.assess(s.pricing(),request.budgetVnd()).status().equals("WITHIN_REFERENCE_BUDGET")?0:s.completeCost()?1:2):(s.completeCost()?0:1))
                .thenComparing(Comparator.comparingDouble(State::nutritionQuality).reversed())
                .thenComparing(Comparator.comparingInt(State::nutrition).reversed())
                .thenComparing(Comparator.comparing(State::cost).reversed())
                .thenComparing(state->state.indices().toString());
        List<State> beam=List.of(new State(List.of(),Set.of(),BigDecimal.ZERO,true,0,aware?RecommendationPricing.sum(List.of(),request.people()):null,0.0)); int expansions=0;
        boolean missingPrices=recipes.stream().anyMatch(r->!r.completeCost());
        for (int depth=0;depth<slots;depth++) {
            var expanded=BoundedMenuSearch.expand(beam,recipes.size(),EXPANSION_LIMIT-expansions,
                state->state.indices().isEmpty()?0:state.indices().getLast()+1,(state,i)->{
                    var recipe=recipes.get(i);
                    if (state.identities().contains(recipe.identity())) return null;
                    if (!request.allowUnverifiedCost() && !recipe.completeCost()) return null;
                    var priceSum=aware?RecommendationPricing.sum(List.of(state.pricing(),recipe.pricing()),request.people()):null;
                    BigDecimal sum=aware?(priceSum.knownUpper()==null?BigDecimal.ZERO:priceSum.knownUpper()):state.cost().add(recipe.cost());
                    if(aware && !request.allowUnverifiedCost() && !RecommendationPricing.assess(priceSum,request.budgetVnd()).status().equals("WITHIN_REFERENCE_BUDGET"))return null;
                    // A known subtotal over budget cannot qualify even as unverified reference.
                    if ((aware?(priceSum.knownLower()==null?BigDecimal.ZERO:priceSum.knownLower()):sum).compareTo(request.budgetVnd())>0) return null;
                    List<Integer> indices=new ArrayList<>(state.indices());indices.add(i);
                    Set<String> identities=new HashSet<>(state.identities());identities.add(recipe.identity());
                    return new State(List.copyOf(indices),Set.copyOf(identities),sum,state.completeCost()&&recipe.completeCost(),state.nutrition()+recipe.knownNutrition(),priceSum,state.nutritionQuality()+recipe.nutritionQuality());
                });
            expansions+=expanded.attempts();truncated|=expanded.exhausted();
            List<State> next=new ArrayList<>(expanded.states());
            next.sort(ranking);
            if (next.size()>BEAM_WIDTH) truncated=true;
            beam=next.stream().limit(BEAM_WIDTH).toList();
            if (beam.isEmpty()) break;
        }
        Optional<State> found=beam.stream().filter(s->s.indices().size()==slots).min(ranking);
        if (found.isEmpty()) return empty(truncated?"SEARCH_LIMIT_REACHED":missingPrices&&!request.allowUnverifiedCost()?"INSUFFICIENT_COST_DATA":"NO_FEASIBLE_MENU",request,recipes.size(),expansions,truncated,now);
        State choice=found.get(); List<Dish> dishes=choice.indices().stream().map(i->recipes.get(i).dish()).toList();
        List<Meal> meals=new ArrayList<>();
        for (int i=0;i<request.mealCount();i++) { var selected=List.copyOf(dishes.subList(i*request.dishesPerMeal(),(i+1)*request.dishesPerMeal())); meals.add(new Meal(i+1,selected,aware?RecommendationPricing.sum(selected.stream().map(Dish::pricing).toList(),request.people()):null)); }
        Map<String,Total> totals=new LinkedHashMap<>(totals(dishes,request.people()));
        if(aware){
            var lines=dishes.stream().flatMap(d->d.ingredients().stream()).map(IngredientAmount::pricing).toList();
            var points=lines.stream().filter(p->p.unitPrice()!=null&&p.unitPrice().kind().equals("POINT")).toList();
            BigDecimal subtotal=points.isEmpty()?null:points.stream().map(p->p.cost().raw().upper()).reduce(BigDecimal.ZERO,BigDecimal::add).setScale(2,RoundingMode.CEILING);
            int missing=lines.size()-points.size();String status=missing==0?"COMPLETE":points.isEmpty()?"UNKNOWN":"PARTIAL";
            totals.put("costVnd",new Total(status,missing==0?subtotal:null,subtotal,missing==0?subtotal.divide(BigDecimal.valueOf(request.people()),2,RoundingMode.HALF_UP):null,missing));
        }
        String dataStatus=totals.values().stream().allMatch(t->t.status().equals("COMPLETE"))?"COMPLETE":totals.values().stream().anyMatch(t->t.knownSubtotal()!=null)?"PARTIAL":"UNKNOWN";
        var summary=aware?RecommendationPricing.summary(meals,request.people(),request.budgetVnd(),now):null;
        boolean within=aware?summary.budgetAssessment().status().equals("WITHIN_REFERENCE_BUDGET"):choice.completeCost();
        List<String> menuReasons = generateMenuMatchReasons(dishes, totals, within, request.budgetVnd());
        return new Response(within?"RECOMMENDED":"UNVERIFIED_COST",within?"WITHIN_ESTIMATED_BUDGET":"UNVERIFIED_COST",dataStatus,
                request.budgetVnd(),request.people(),request.mealCount(),request.region(),List.copyOf(meals),totals,true,
                aware?summary.menuCost().basis().name():"INGREDIENT_USE_ESTIMATE_NOT_STORE_CHECKOUT",aware?"REC04_BEAM_V1":"REC01_BEAM_V1",recipes.size(),expansions,truncated,
                notices(request,truncated),aware?"REC04_V1":null,summary,menuReasons);
    }
    private static Map<String,Total> totals(List<Dish> dishes,int people) {
        Map<String,Total> result=new LinkedHashMap<>();
        for (String key:List.of("kcal","proteinG","fatG","carbsG","costVnd")) {
            var values=dishes.stream().map(d->d.estimates().metrics().get(key)).toList();
            int missing=values.stream().mapToInt(RecipeCalculator.Metric::missingCount).sum();
            boolean any=values.stream().anyMatch(v->v.knownSubtotal()!=null);
            BigDecimal subtotal=any?values.stream().map(RecipeCalculator.Metric::knownSubtotal).filter(Objects::nonNull).reduce(BigDecimal.ZERO,BigDecimal::add):null;
            String status=missing==0?"COMPLETE":any?"PARTIAL":"UNKNOWN";
            result.put(key,new Total(status,missing==0?subtotal:null,subtotal,missing==0?subtotal.divide(BigDecimal.valueOf(people),2,RoundingMode.HALF_UP):null,missing));
        }
        return Collections.unmodifiableMap(result);
    }
    private static BigDecimal canonical(BigDecimal q,DataModel.Unit unit) { return unit==DataModel.Unit.KG||unit==DataModel.Unit.L?q.multiply(new BigDecimal("1000")):q; }
    private static int dimension(DataModel.Unit unit) { return switch(unit) {case G,KG->0;case ML,L->1;case PIECE->2;}; }
    private BigDecimal cost(RecipeCalculator.Input input,String region,Instant now) {
        var price=input.price(); if (price==null || region==null) return null; price.validate();
        if (!region.equals(price.region()) || price.observedAt().isAfter(now) || price.observedAt().isBefore(now.minus(priceAge)) || dimension(input.unit())!=dimension(price.unit())) return null;
        return canonical(input.quantity(),input.unit()).multiply(price.amount()).divide(canonical(price.basisQuantity(),price.unit()),18,RoundingMode.CEILING);
    }
    private static List<String> notices(Request request,boolean truncated) {
        List<String> notes=new ArrayList<>(List.of("REFERENCE_PRICES_NOT_STORE_QUOTES","INGREDIENT_NUTRITION_ESTIMATE_NO_COOKING_RETENTION","NO_ALLERGEN_SAFETY_GUARANTEE"));
        if(request.pricingMode()!=PricingMode.LEGACY_SCALAR)notes.add("PURCHASE_MASS_NO_YIELD_OR_PACKAGE_GUARANTEE");
        if (request.region()==null) notes.add("REGION_REQUIRED_FOR_PRICE");
        if (truncated) notes.add("BOUNDED_SEARCH_NOT_GLOBAL_OPTIMUM");
        return List.copyOf(notes);
    }
    private Response empty(String status,Request request,int count,int expanded,boolean truncated,Instant now) {
        return new Response(status,"NOT_ASSESSED","UNKNOWN",request.budgetVnd(),request.people(),request.mealCount(),request.region(),List.of(),Map.of(),true,
                request.pricingMode()!=PricingMode.LEGACY_SCALAR?"UNKNOWN":"INGREDIENT_USE_ESTIMATE_NOT_STORE_CHECKOUT","REC01_BEAM_V1",count,expanded,truncated,notices(request,truncated),
                request.pricingMode()!=PricingMode.LEGACY_SCALAR?"REC04_V1":null,request.pricingMode()!=PricingMode.LEGACY_SCALAR?RecommendationPricing.summary(List.of(),request.people(),request.budgetVnd(),now):null);
    }
    private static double computeNutritionQuality(Map<String,RecipeCalculator.Metric> metrics) {
        double quality = 0;
        for (String key : List.of("kcal","proteinG","carbsG","fatG")) {
            var metric = metrics.get(key);
            if (metric != null && metric.status() == RecipeCalculator.Coverage.COMPLETE && metric.perServing() != null) {
                quality += 1.0;
                if ("proteinG".equals(key) && metric.perServing().doubleValue() >= 15) quality += 0.5;
            }
        }
        return quality;
    }
    private static List<String> generateDishMatchReasons(Map<String,RecipeCalculator.Metric> metrics,
            RecommendationPricing.CostRange pricing, BigDecimal budgetVnd) {
        List<String> reasons = new ArrayList<>();
        var kcalMetric = metrics.get("kcal");
        if (kcalMetric != null && kcalMetric.status() == RecipeCalculator.Coverage.COMPLETE && kcalMetric.perServing() != null) {
            reasons.add(String.format("~%s kcal/phần", kcalMetric.perServing().setScale(0,RoundingMode.HALF_UP)));
        }
        var protMetric = metrics.get("proteinG");
        if (protMetric != null && protMetric.status() == RecipeCalculator.Coverage.COMPLETE && protMetric.perServing() != null
                && protMetric.perServing().doubleValue() >= 15) {
            reasons.add("Giàu đạm");
        }
        int completeNutrition = 0;
        for (String key : List.of("kcal","proteinG","carbsG","fatG")) {
            var m = metrics.get(key);
            if (m != null && m.status() == RecipeCalculator.Coverage.COMPLETE) completeNutrition++;
        }
        if (completeNutrition == 4) reasons.add("Đầy đủ dữ liệu dinh dưỡng");
        if (pricing != null && budgetVnd != null && pricing.status().equals("COMPLETE")
                && pricing.knownUpper() != null && pricing.knownUpper().compareTo(budgetVnd) <= 0) {
            reasons.add("Trong ngân sách");
        }
        return reasons.isEmpty() ? null : List.copyOf(reasons);
    }
    private static List<String> generateMenuMatchReasons(List<Dish> dishes, Map<String,Total> totals,
            boolean withinBudget, BigDecimal budgetVnd) {
        List<String> reasons = new ArrayList<>();
        if (withinBudget) reasons.add("Thực đơn trong ngân sách " + budgetVnd.setScale(0,RoundingMode.HALF_UP) + " VND");
        var kcalTotal = totals.get("kcal");
        if (kcalTotal != null && "COMPLETE".equals(kcalTotal.status()) && kcalTotal.total() != null) {
            reasons.add("Tổng ~" + kcalTotal.total().setScale(0,RoundingMode.HALF_UP) + " kcal");
        }
        long nutritionComplete = dishes.stream().filter(d -> {
            var m = d.estimates().metrics();
            return m.containsKey("proteinG") && m.get("proteinG").status() == RecipeCalculator.Coverage.COMPLETE;
        }).count();
        if (nutritionComplete == dishes.size() && !dishes.isEmpty()) {
            reasons.add("Tất cả " + dishes.size() + " món đủ dữ liệu dinh dưỡng");
        } else if (nutritionComplete > 0) {
            reasons.add(nutritionComplete + "/" + dishes.size() + " món đủ dữ liệu dinh dưỡng");
        }
        return reasons.isEmpty() ? null : List.copyOf(reasons);
    }
}
