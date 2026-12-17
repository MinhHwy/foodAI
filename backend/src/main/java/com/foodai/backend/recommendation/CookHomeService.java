package com.foodai.backend.recommendation;

import com.foodai.backend.entity.UserAllergy;
import com.foodai.backend.entity.UserProfile;
import com.foodai.backend.repository.UserAllergyRepository;
import com.foodai.backend.repository.UserProfileRepository;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;
import org.springframework.transaction.annotation.Transactional;
import static com.foodai.backend.recommendation.CookHomeCostCalculator.*;
import static com.foodai.backend.recommendation.RecommendationContract.Candidate;

/** Read-only Cook orchestration; all cost values come from the decimal calculator. */
public class CookHomeService {
    private final CookHomeCatalogAdapter catalog;
    private final CookHomePriceCatalog prices;
    private final UserAllergyRepository allergies;
    private final UserProfileRepository profiles;
    private final Clock clock;
    private final String defaultPriceRegion;

    public CookHomeService(CookHomeCatalogAdapter catalog, CookHomePriceCatalog prices, Clock clock) {
        this(catalog, prices, null, null, clock, "");
    }

    public CookHomeService(CookHomeCatalogAdapter catalog, CookHomePriceCatalog prices,
            UserAllergyRepository allergies, UserProfileRepository profiles, Clock clock) {
        this(catalog, prices, allergies, profiles, clock, "");
    }

    public CookHomeService(CookHomeCatalogAdapter catalog, CookHomePriceCatalog prices,
            UserAllergyRepository allergies, UserProfileRepository profiles, Clock clock, String defaultPriceRegion) {
        this.catalog = catalog;
        this.prices = prices;
        this.allergies = allergies;
        this.profiles = profiles;
        this.clock = clock;
        this.defaultPriceRegion = defaultPriceRegion == null || defaultPriceRegion.isBlank() ? null : defaultPriceRegion.strip();
    }
    static Map<String,Object> object(Object... pairs){var m=new LinkedHashMap<String,Object>();for(int i=0;i<pairs.length;i+=2)m.put((String)pairs[i],pairs[i+1]);return m;}
    private record Line(String id,long ingredientId,String key,String name,String state,Unit unit,BigDecimal quantity,CookHomePriceCatalog.Quote quote,Amount cost) {}
    private record Evaluated(Candidate candidate,List<Line> lines,Amount consumption) {}
    private record Group(long ingredientId,String key,String name,String state,Unit unit,CookHomePriceCatalog.Quote quote) {}
    private record Calculation(List<Map<String,Object>> shopping,Amount consumption,Amount purchase,BigDecimal waste) {}
    private record SearchState(List<Integer> indices,Calculation calculation,int preferences) {}

    @Transactional(readOnly=true,isolation=org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
    public Map<String,Object> recommend(CookHomeContract.Request request){
        return recommend(null, request);
    }

    @Transactional(readOnly=true,isolation=org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
    public Map<String,Object> recommend(Long userId, CookHomeContract.Request request){
        List<UserAllergy> userAllergies = (allergies != null && userId != null)
                ? allergies.findByUserIdOrderByIdAsc(userId) : List.of();
        Instant now=clock.instant();var snapshot=catalog.load(request,now);
        var pantry=new HashMap<Long,BigDecimal>();
        for(var p:request.pantry()){
            var identity=snapshot.byId().get(p.ingredientId());CookHomeContract.require(identity!=null);
            // PACK/count cross-dimensional conversions require reviewed quote metadata.
            var q=DataAlgorithmPriceSource.findQuote(prices,identity.id(),identity.key(),identity.state(),request.region(),now).orElse(null);
            BigDecimal quantity;
            if(p.unit()==Unit.PACK){CookHomeContract.require(q!=null&&q.packSize()!=null);quantity=p.quantity().multiply(q.packSize());}
            else {
                Unit unit=base(p.unit());
                var units=snapshot.recipes().candidates().stream().flatMap(c->c.recipe().ingredients().stream())
                        .filter(l->l.ingredientKey().equals(identity.key())).map(l->base(Unit.valueOf(l.unit().name()))).collect(java.util.stream.Collectors.toSet());
                CookHomeContract.require(units.isEmpty() || units.size()==1);
                if(q!=null)quantity=q.quantity(p.quantity(),p.unit());
                else {CookHomeContract.require(units.isEmpty()||units.contains(unit));quantity=canonical(p.quantity(),p.unit());}
            }
            pantry.put(p.ingredientId(),quantity);
        }
        List<Evaluated> recipes=new ArrayList<>();
        var allCandidates=snapshot.recipes().candidates().stream().sorted(Comparator.comparingLong(Candidate::id)).toList();
        var candidates=allCandidates.stream().limit(request.recalculation()?21:30).toList();
        for(var candidate:candidates){
            if(!candidate.published())continue;var recipe=candidate.recipe();
            try{
                recipe.validate();
                for(var line:recipe.ingredients()){
                    var definition=candidate.ingredients().get(line.ingredientKey());
                    if(definition==null)throw new IllegalArgumentException("Missing ingredient definition");
                    definition.ingredient().validate();
                }
            }catch(IllegalArgumentException unreviewed){continue; /* Exclude unlicensed or invalid recipes, as in the existing engine. */}
            if(recipe.foodId()!=null&&request.excludedFoodIds().contains(recipe.foodId()) || recipe.ingredients().stream().anyMatch(l->request.excludedIngredientKeys().contains(l.ingredientKey())))continue;
            if(!userAllergies.isEmpty() && RecommendationSafety.matchesAllergy(recipe, userAllergies))continue;
            var lines=new ArrayList<Line>();int lineIndex=0;
            for(var input:recipe.ingredients()){
                var ingredient=candidate.ingredients().get(input.ingredientKey());if(ingredient==null)throw new IllegalStateException("Missing ingredient definition");
                var identity=snapshot.byKey().get(input.ingredientKey());if(identity==null||!identity.state().equals(ingredient.ingredient().state().name()))throw new IllegalStateException("Identity state mismatch");
                Unit inputUnit=Unit.valueOf(input.unit().name()),unit=base(inputUnit);
                var quote=DataAlgorithmPriceSource.findQuote(prices,identity.id(),identity.key(),identity.state(),request.region(),now).orElse(null);
                if(quote!=null&&quote.unit()!=unit&&!quote.conversionFactors().containsKey(unit))quote=null;
                BigDecimal canonical=quote==null?canonical(input.quantity(),inputUnit):quote.quantity(input.quantity(),inputUnit);
                BigDecimal quantity=scaled(canonical,recipe.servings(),request.people());
                if(quote!=null)unit=quote.unit();
                lines.add(new Line(candidate.id()+":"+lineIndex++,identity.id(),identity.key(),ingredient.ingredient().name(),identity.state(),unit,quantity,quote,
                        price(quantity,quote==null?BigDecimal.ONE:quote.basisQuantity(),quote==null?null:quote.prices(),quote==null?Verification.UNKNOWN:quote.verificationStatus())));
            }
            recipes.add(new Evaluated(candidate,List.copyOf(lines),sum(lines.stream().map(Line::cost).toList())));
        }
        int expansions=0;boolean truncated=snapshot.recipes().truncated()||allCandidates.size()>candidates.size();List<Evaluated> chosen=List.of();
        if(request.recalculation()){
            Map<Long,Evaluated> index=new HashMap<>();recipes.forEach(r->index.put(r.candidate.id(),r));
            var selected=new ArrayList<Evaluated>();for(var meal:request.selection())for(long id:meal.recipeIds().stream().sorted().toList()){CookHomeContract.require(index.containsKey(id));selected.add(index.get(id));}chosen=List.copyOf(selected);
        }else if(recipes.size()>=request.slots()){
            var ranking=Comparator.<SearchState>comparingInt(s->qualityRank(s.calculation,request))
                    .thenComparing(Comparator.comparingInt(SearchState::preferences).reversed())
                    .thenComparing(s->s.calculation.waste).thenComparingInt(s->s.calculation.shopping.size()).thenComparing(s->s.indices.toString());
            List<SearchState> beam=List.of(new SearchState(List.of(),calculate(List.of(),pantry),0));
            for(int depth=0;depth<request.slots();depth++){
                var expanded=BoundedMenuSearch.expand(beam,Math.min(30,recipes.size()),50000-expansions,
                        s->s.indices.isEmpty()?0:s.indices.getLast()+1,(s,i)->{
                            var indices=new ArrayList<>(s.indices);indices.add(i);var selected=indices.stream().map(recipes::get).toList();
                            var calculation=calculate(selected,pantry);
                            // Nonlinear pantry/package demand is evaluated for the whole combination.
                            if(!admissible(calculation,request))return null;
                            int preferences=(int)selected.stream().flatMap(r->r.lines.stream()).map(Line::key).distinct().filter(request.preferredIngredientKeys()::contains).count();
                            return new SearchState(List.copyOf(indices),calculation,preferences);
                        });
                expansions+=expanded.attempts();truncated|=expanded.exhausted();var next=new ArrayList<>(expanded.states());next.sort(ranking);
                if(next.size()>128)truncated=true;beam=next.stream().limit(128).toList();if(beam.isEmpty())break;
            }
            var found=beam.stream().filter(s->s.indices.size()==request.slots()).min(ranking);if(found.isPresent())chosen=found.get().indices.stream().map(recipes::get).toList();
        }
        Calculation totals=calculate(chosen,pantry);Amount assessed=request.budgetBasis().equals("PURCHASE")?totals.purchase:totals.consumption;
        Budget budget=budget(assessed,request.reserveRate(),request.budgetVnd(),request.budgetBasis(),!chosen.isEmpty());
        String status;
        if(chosen.isEmpty())status=recipes.isEmpty()?"NO_ELIGIBLE_RECIPES":recipes.size()<request.slots()?"INSUFFICIENT_DISTINCT_RECIPES":truncated?"SEARCH_LIMIT_REACHED":!request.allowUnverifiedCost()?"INSUFFICIENT_COST_DATA":"NO_FEASIBLE_MENU";
        else status=budget.status().equals("OVER_ESTIMATE")?"SELECTED_MENU_OVER_BUDGET":budget.status().equals("WITHIN_ESTIMATE")&&assessed.verification()==Verification.VERIFIED?"RECOMMENDED":"UNVERIFIED_COST";
        List<Map<String,Object>> meals=new ArrayList<>();
        for(int m=0;m<request.mealCount()&&!chosen.isEmpty();m++){
            var selected=chosen.subList(m*request.dishesPerMeal(),(m+1)*request.dishesPerMeal());var dishes=new ArrayList<Map<String,Object>>();
            for(var evaluated:selected){var r=evaluated.candidate.recipe();var ingredientLines=evaluated.lines.stream().map(l->object("lineId",l.id,"ingredientId",l.ingredientId,"ingredientKey",l.key,"name",l.name,"state",l.state,"requiredQuantity",l.quantity,"unit",l.unit,"price",l.quote==null?CookHomePriceCatalog.unknownPrice(l.unit,"MISSING_PRICE"):l.quote.present(),"consumptionCost",l.cost.present())).toList();
                var dish=object("recipeId",evaluated.candidate.id(),"recipeKey",r.key(),"title",r.title(),"servings",request.people(),"ingredients",ingredientLines,"steps",r.steps(),"consumptionCost",evaluated.consumption.present(),"source",r.provenance());
                if(request.optIn()){
                    var inputs=r.ingredients().stream().map(l->{var d=evaluated.candidate.ingredients().get(l.ingredientKey());
                        return new com.foodai.backend.datafoundation.RecipeCalculator.Input(l.quantity(),l.unit(),d.ingredient().state(),DataAlgorithmConversions.forIngredient(l.ingredientKey(),l.unit()),d.nutrition(),d.price());}).toList();
                    var calculation=new com.foodai.backend.datafoundation.RecipeCalculator().calculate(inputs,r.servings(),request.region(),now,Duration.ofDays(7));
                    var nutrition=DataAlgorithmMetadata.nutrition(evaluated.candidate,calculation,request.people());
                    dish.put("nameVi",r.title());dish.put("preparationMinutes",null);dish.put("nutritionData",nutrition);
                    dish.put("nutritionStatus",nutrition.status().equals("COMPLETE")?"AVAILABLE":"PENDING");dish.put("sourceMetadata",List.of(DataAlgorithmMetadata.source(r.provenance())));
                    dish.put("allergyCheckStatus","UNVERIFIED");
                    var quoteMap=new HashMap<String,CookHomePriceCatalog.Quote>();for(var line:evaluated.lines)if(line.quote!=null)quoteMap.put(line.key,line.quote);
                    var cost=DataAlgorithmMetadata.costs(evaluated.candidate,request.people(),request.region(),now,quoteMap,Map.of(),prices.version());
                    // Package rounding and pantry allocation are assessed once for the entire menu.
                    var allocationUnknown=new DataAlgorithmAssessment.Cost(DataAlgorithmAssessment.Coverage.UNKNOWN,DataAlgorithmAssessment.Verification.UNKNOWN,
                            null,null,null,r.ingredients().stream().map(l->l.ingredientKey()).toList(),List.of("PURCHASE_ALLOCATION_MENU_ONLY"));
                    dish.put("costData",new DataAlgorithmMetadata.CostData("VND",request.people(),request.region(),cost.consumption(),allocationUnknown,prices.version(),now,cost.sources()));
                    dish.put("budgetAssessment",DataAlgorithmAssessment.assess(cost.consumption(),allocationUnknown,DataAlgorithmAssessment.Basis.valueOf(request.budgetBasis()),null,request.people(),BigDecimal.ZERO));
                    dish.put("eligibility",new DataAlgorithmMetadata.Eligibility("DISCOVERY",false,false,"UNVERIFIED",List.of("MENU_BUDGET_ASSESSED_AT_TOTALS")));
                }
                dishes.add(dish);}
            meals.add(object("mealNumber",m+1,"dishes",dishes,"consumptionCost",sum(selected.stream().map(Evaluated::consumption).toList()).present()));
        }
        var notices=new ArrayList<Map<String,Object>>();notices.add(notice("REFERENCE_NOT_STORE_QUOTE","Ingredient costs are reference estimates, not store quotes."));
        notices.add(notice("ALLERGY_INFORMATION_NOT_VERIFIED","Ingredient exclusions do not guarantee allergen safety."));
        if(chosen.stream().flatMap(r->r.lines.stream()).anyMatch(l->l.quote!=null&&l.quote.verificationStatus()==Verification.ESTIMATED))notices.add(notice("ESTIMATED_PRICES_USED","Some prices use documented estimates."));
        if(!chosen.isEmpty()&&status.equals("UNVERIFIED_COST"))notices.add(notice("UNVERIFIED_COST","Budget feasibility is not verified."));
        var usedIds=chosen.stream().flatMap(r->r.lines.stream()).map(Line::ingredientId).collect(java.util.stream.Collectors.toSet());if(pantry.keySet().stream().anyMatch(id->!usedIds.contains(id)))notices.add(notice("UNUSED_PANTRY_ENTRY","Some pantry entries do not contribute to this menu."));
        if(!Collections.disjoint(request.preferredIngredientKeys(),request.excludedIngredientKeys()))notices.add(notice("PREFERENCE_EXCLUDED","Exclusions take precedence over preferences."));
        if(truncated)notices.add(notice("SEARCH_TRUNCATED","Search is bounded and is not a global optimum."));
        var result=object("contractVersion","COOK_HOME_V1","operation",request.recalculation()?"RECALCULATE":"SEARCH","status",status,"evaluatedAt",now,"catalogVersion",prices.version(),"request",request.echo(),"meals",meals,"shopping",totals.shopping,
                "totals",object("consumption",summary(chosen.isEmpty()?unknown("MISSING_PRICE"):totals.consumption,request.reserveRate()),"purchase",summary(chosen.isEmpty()?unknown("MISSING_PRICE"):totals.purchase,request.reserveRate()),"budget",budget),
                "search",object("evaluatedRecipes",recipes.size(),"expansions",expansions,"truncated",truncated,"algorithmVersion","COOK_HOME_BEAM_V1"),"notices",notices);
        if(request.optIn()){
            result.put("dataContractVersion",DataAlgorithmMetadata.VERSION);
            var missingConsumption=chosen.stream().flatMap(r->r.lines.stream()).filter(l->l.cost.missingCount()>0).map(Line::key).distinct().toList();
            var missingPurchase=totals.shopping.stream().filter(row->!((Estimate)row.get("purchaseCost")).status().equals("COMPLETE"))
                    .map(row->(String)row.get("ingredientKey")).distinct().toList();
            var consumption=DataAlgorithmAssessment.fromCookAmount(chosen.isEmpty()?unknown("NO_MENU"):totals.consumption,missingConsumption);
            var purchase=DataAlgorithmAssessment.fromCookAmount(chosen.isEmpty()?unknown("NO_MENU"):totals.purchase,missingPurchase);
            @SuppressWarnings("unchecked") var outputTotals=(Map<String,Object>)result.get("totals");
            outputTotals.put("budgetAssessment",DataAlgorithmAssessment.assess(consumption,purchase,DataAlgorithmAssessment.Basis.valueOf(request.budgetBasis()),request.budgetVnd(),request.people(),request.reserveRate()));
        }
        return result;
    }
    private static Map<String,Object> notice(String code,String message){return object("code",code,"message",message);}
    private static Amount assessment(Calculation c,CookHomeContract.Request r){return r.budgetBasis().equals("PURCHASE")?c.purchase:c.consumption;}
    private static int qualityRank(Calculation c,CookHomeContract.Request r){Amount a=assessment(c,r);return a.missingCount()>0?2:a.verification()==Verification.VERIFIED?0:1;}
    private static boolean admissible(Calculation c,CookHomeContract.Request r){
        Amount a=assessment(c,r);var total=a.known().multiply(BigDecimal.ONE.add(r.reserveRate()));
        if(total.lower().compareTo(r.budgetVnd())>0)return false;
        return r.allowUnverifiedCost() || a.missingCount()==0&&a.verification()==Verification.VERIFIED&&total.upper().compareTo(r.budgetVnd())<=0;
    }
    private static Calculation calculate(List<Evaluated> recipes,Map<Long,BigDecimal> pantry){
        var groups=new LinkedHashMap<Group,List<Line>>();for(var recipe:recipes)for(var l:recipe.lines)groups.computeIfAbsent(new Group(l.ingredientId,l.key,l.name,l.state,l.unit,l.quote),ignored->new ArrayList<>()).add(l);
        var available=new HashMap<>(pantry);var rows=new ArrayList<Map<String,Object>>();var purchases=new ArrayList<Amount>();BigDecimal waste=BigDecimal.ZERO;int index=0;
        for(var entry:groups.entrySet()){
            var g=entry.getKey();var lines=entry.getValue();var required=lines.stream().map(Line::quantity).reduce(BigDecimal.ZERO,BigDecimal::add);
            var bought=purchase(required,available.getOrDefault(g.ingredientId,BigDecimal.ZERO),g.quote==null?null:g.quote.packSize());available.merge(g.ingredientId,bought.pantryUsedQuantity().negate(),BigDecimal::add);
            Amount cost=bought.toBuyQuantity().signum()==0?new Amount(new Range(BigDecimal.ZERO,BigDecimal.ZERO,BigDecimal.ZERO),1,0,Verification.VERIFIED,List.of("PANTRY_COVERS_REQUIRED_QUANTITY")):bought.purchaseQuantity()==null?unknown("PACK_METADATA_MISSING"):price(bought.purchaseQuantity(),g.quote.basisQuantity(),g.quote.prices(),g.quote.verificationStatus());purchases.add(cost);
            if(bought.leftoverQuantity()!=null&&required.signum()>0)waste=waste.add(bought.leftoverQuantity().divide(required,18,java.math.RoundingMode.HALF_UP));
            Object pack=g.quote!=null&&g.quote.packSize()!=null?object("size",g.quote.packSize(),"unit",g.unit,"count",bought.packCount(),"verificationStatus",g.quote.verificationStatus(),"source",g.quote.sources().getFirst()):null;
            rows.add(object("rowId","row-"+index++,"ingredientId",g.ingredientId,"ingredientKey",g.key,"name",g.name,"state",g.state,"unit",g.unit,"requiredQuantity",required,
                    "pantryUsedQuantity",bought.pantryUsedQuantity(),"toBuyQuantity",bought.toBuyQuantity(),"pack",pack,"purchaseQuantity",bought.purchaseQuantity(),"leftoverQuantity",bought.leftoverQuantity(),
                    "consumptionCost",sum(lines.stream().map(Line::cost).toList()).present(),"purchaseCost",cost.present(),"contributingLineIds",lines.stream().map(Line::id).toList(),"shoppingGroup",g.quote==null?"GENERAL":g.quote.shoppingGroup(),"reasonCodes",cost.reasons()));
        }
        return new Calculation(List.copyOf(rows),sum(recipes.stream().map(Evaluated::consumption).toList()),sum(purchases),waste);
    }

    @Transactional(readOnly=true,isolation=org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
    public CookHomeDishContract.Response dish(CookHomeDishContract.Request request) {
        return dish(null, request);
    }

    @Transactional(readOnly=true,isolation=org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
    public CookHomeDishContract.Response dish(Long userId, CookHomeDishContract.Request request) {
        if (request == null || (request.foodId() == null && request.recipeId() == null)) {
            throw new IllegalArgumentException("INVALID_RECOMMENDATION_REQUEST");
        }
        Instant now = clock.instant();
        String region = DataAlgorithmPriceSource.resolveRegion(request.region(), defaultPriceRegion);
        String catalogRegion = region == null ? "VN" : region;
        var dummyReq = new CookHomeContract.Request(
                new BigDecimal("1000000"), request.effectivePeople(), 1, 1, catalogRegion,
                BigDecimal.ZERO, "CONSUMPTION", request.effectiveAllowUnverifiedCost(),
                Set.of(), Set.of(), Set.of(), List.of(), null);
        var snapshot = catalog.loadDish(dummyReq, now, request.foodId(), request.recipeId());

        Candidate match = snapshot.recipes().candidates().stream()
                .filter(Candidate::published)
                .filter(c -> {
                    if (request.recipeId() != null && request.foodId() != null) {
                        return c.id() == request.recipeId() && Objects.equals(c.recipe().foodId(), request.foodId());
                    }
                    if (request.recipeId() != null) return c.id() == request.recipeId();
                    return Objects.equals(c.recipe().foodId(), request.foodId());
                })
                .findFirst()
                .orElseThrow(() -> new RecommendationController.Failure(404, "DISH_RECIPE_NOT_FOUND"));

        var pantryInputs = new HashMap<String,CookHomeDishContract.PantryItem>();
        for (var p : request.pantry()) {
            try {
                Unit.valueOf(p.unit().trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException badUnit) {
                throw new IllegalArgumentException("INVALID_RECOMMENDATION_REQUEST");
            }
            CookHomeContract.require(p.quantity()!=null&&p.quantity().signum()>0);
            CookHomeContract.require(pantryInputs.put(p.ingredientKey().trim(),p)==null);
        }

        var recipe = match.recipe();
        var pantryByKey=new HashMap<String,BigDecimal>();
        var quoteByKey=new HashMap<String,CookHomePriceCatalog.Quote>();
        var lines = new ArrayList<CookHomeDishContract.IngredientLine>();
        var costList = new ArrayList<Amount>();
        int toBuyCount = 0;
        int missingPriceCount = 0;

        for (var input : recipe.ingredients()) {
            var ingredientDef = match.ingredients().get(input.ingredientKey());
            var identity = snapshot.byKey().get(input.ingredientKey());
            String nameVi = ingredientDef != null ? ingredientDef.ingredient().name() : input.ingredientKey();
            Unit inputUnit = Unit.valueOf(input.unit().name());
            Unit baseUnit = base(inputUnit);

            var quote = identity == null ? null
                    : DataAlgorithmPriceSource.findQuote(prices, identity.id(), identity.key(), identity.state(), region, now).orElse(null);
            if (quote != null && quote.unit() != baseUnit && !quote.conversionFactors().containsKey(baseUnit)) {
                quote = null;
            }
            BigDecimal canonicalQty = quote == null ? canonical(input.quantity(), inputUnit) : quote.quantity(input.quantity(), inputUnit);
            BigDecimal requiredQty = scaled(canonicalQty, recipe.servings(), request.effectivePeople());
            Unit displayUnit = quote != null ? quote.unit() : baseUnit;

            if(quote!=null)quoteByKey.put(input.ingredientKey(),quote);
            var pantryInput=pantryInputs.get(input.ingredientKey());
            if(pantryInput!=null){
                Unit pantryUnit=Unit.valueOf(pantryInput.unit().trim().toUpperCase(Locale.ROOT));
                BigDecimal pantryQuantity;
                if(pantryUnit==Unit.PACK){CookHomeContract.require(quote!=null&&quote.packSize()!=null);pantryQuantity=pantryInput.quantity().multiply(quote.packSize());}
                else {
                    pantryQuantity=canonical(pantryInput.quantity(),pantryUnit);
                    if(base(pantryUnit)!=displayUnit){
                        CookHomeContract.require(quote!=null&&quote.conversionFactors().containsKey(base(pantryUnit)));
                        pantryQuantity=pantryQuantity.multiply(quote.conversionFactors().get(base(pantryUnit)));
                    }
                }
                pantryByKey.put(input.ingredientKey(),pantryQuantity);
            }

            BigDecimal inPantry = pantryByKey.getOrDefault(input.ingredientKey(), BigDecimal.ZERO).min(requiredQty);
            BigDecimal toBuy = requiredQty.subtract(inPantry).max(BigDecimal.ZERO);
            if (toBuy.signum() > 0) toBuyCount++;

            Amount lineCost = toBuy.signum() == 0
                    ? empty()
                    : price(toBuy, quote == null ? BigDecimal.ONE : quote.basisQuantity(),
                            quote == null ? null : quote.prices(),
                            quote == null ? Verification.UNKNOWN : quote.verificationStatus());
            costList.add(lineCost);
            if (toBuy.signum() > 0 && lineCost.missingCount() > 0) missingPriceCount++;

            CookHomeDishContract.CostRange range = lineCost.missingCount() > 0 && lineCost.known().lower().signum() == 0
                    ? new CookHomeDishContract.CostRange(null, null, "UNKNOWN")
                    : new CookHomeDishContract.CostRange(
                            lineCost.known().lower().setScale(0, java.math.RoundingMode.HALF_UP),
                            lineCost.known().upper().setScale(0, java.math.RoundingMode.HALF_UP),
                            lineCost.missingCount() > 0 ? "PARTIAL" : "COMPLETE");

            lines.add(new CookHomeDishContract.IngredientLine(
                    input.ingredientKey(),
                    nameVi,
                    cleanQty(requiredQty),
                    displayUnit.name().toLowerCase(Locale.ROOT),
                    cleanQty(inPantry),
                    cleanQty(toBuy),
                    range));
        }

        Amount totalCost = sum(costList);
        String totalStatus = missingPriceCount == lines.size() && toBuyCount > 0 ? "UNKNOWN"
                : missingPriceCount > 0 ? "PARTIAL" : "COMPLETE";
        var summary = new CookHomeDishContract.ShoppingSummary(
                toBuyCount,
                new CookHomeDishContract.CostRange(
                        !totalStatus.equals("COMPLETE") ? null : totalCost.known().lower().setScale(0, java.math.RoundingMode.FLOOR),
                        !totalStatus.equals("COMPLETE") ? null : totalCost.known().upper().setScale(0, java.math.RoundingMode.CEILING),
                        totalStatus),
                missingPriceCount);

        NextMealContract.NutritionPerServing nutritionPerServing;
        com.foodai.backend.datafoundation.RecipeCalculator.Result nutritionCalculation;
        try {
            var calcInputs = new ArrayList<com.foodai.backend.datafoundation.RecipeCalculator.Input>();
            for (var input : recipe.ingredients()) {
                var data = match.ingredients().get(input.ingredientKey());
                if (data != null) {
                    calcInputs.add(new com.foodai.backend.datafoundation.RecipeCalculator.Input(
                            input.quantity(), input.unit(), data.ingredient().state(),
                            DataAlgorithmConversions.forIngredient(input.ingredientKey(), input.unit()),
                            data.nutrition(), data.price()));
                }
            }
            var calc = calcInputs.size() == recipe.ingredients().size()
                    ? new com.foodai.backend.datafoundation.RecipeCalculator().calculate(
                            calcInputs, recipe.servings(), region, now, Duration.ofDays(30))
                    : null;
            nutritionCalculation=calc;
            BigDecimal kcal = metricIfComplete(calc, "kcal");
            BigDecimal prot = metricIfComplete(calc, "proteinG");
            BigDecimal carb = metricIfComplete(calc, "carbsG");
            BigDecimal fat = metricIfComplete(calc, "fatG");
            nutritionPerServing = new NextMealContract.NutritionPerServing(kcal, prot, carb, fat);
        } catch (IllegalArgumentException invalidCandidate) {
            nutritionCalculation=null;
            nutritionPerServing = new NextMealContract.NutritionPerServing(null, null, null, null);
        }

        var steps = new ArrayList<CookHomeDishContract.Step>();
        int stepNo = 1;
        for (var s : recipe.steps()) {
            steps.add(new CookHomeDishContract.Step(stepNo++, s));
        }

        List<String> notices = new ArrayList<>();
        if (region != null && defaultPriceRegion != null && region.equals(defaultPriceRegion)
                && (request.region() == null || request.region().isBlank())) {
            notices.add("Giá tham khảo dựa trên khu vực " + region + ". Giá tại địa phương có thể khác.");
        }
        if (region == null) {
            notices.add("Chưa có dữ liệu giá tham khảo cho khu vực này. Công thức và dinh dưỡng vẫn hiển thị.");
        } else {
            notices.add("Giá nguyên liệu là ước tính tham khảo, không phải báo giá cửa hàng.");
        }
        String allergyCheckStatus="NOT_DECLARED";
        if (userId != null) {
            List<UserAllergy> userAllergies = allergies != null ? allergies.findByUserIdOrderByIdAsc(userId) : List.of();
            UserProfile.AllergyDeclarationStatus allergyStatus = profiles != null
                    ? profiles.findById(userId).map(UserProfile::getAllergyDeclarationStatus)
                            .orElse(UserProfile.AllergyDeclarationStatus.UNDECLARED)
                    : UserProfile.AllergyDeclarationStatus.UNDECLARED;
            if (RecommendationSafety.matchesAllergy(recipe, userAllergies)) {
                throw new RecommendationController.Failure(403,"ALLERGY_EXCLUDED");
            }
            allergyCheckStatus=allergyStatus==UserProfile.AllergyDeclarationStatus.UNDECLARED?"NOT_DECLARED":"UNVERIFIED";
            String safetyNotice = RecommendationSafety.allergySafetyNotice(allergyStatus, userAllergies);
            if (safetyNotice != null) {
                notices.add(safetyNotice);
            }
        }

        return new CookHomeDishContract.Response(
                "COOK_HOME_DISH_V1",
                recipe.foodId(),
                match.id(),
                recipe.title(),
                request.effectivePeople(),
                nutritionPerServing,
                List.copyOf(lines),
                summary,
                List.copyOf(steps),
                List.copyOf(notices),request.optIn()?new DataAlgorithmCookHomeMetadata(
                        DataAlgorithmMetadata.nutrition(match,nutritionCalculation,request.effectivePeople()),
                        DataAlgorithmMetadata.costs(match,request.effectivePeople(),region,now,quoteByKey,pantryByKey,prices.version()),
                        allergyCheckStatus,List.of(DataAlgorithmMetadata.source(recipe.provenance())),
                        match.ingredients().entrySet().stream().collect(java.util.stream.Collectors.toMap(Map.Entry::getKey,e->e.getValue().ingredient().state().name())),
                        match.ingredients().entrySet().stream().collect(java.util.stream.Collectors.toMap(Map.Entry::getKey,e->{
                            var sources=new ArrayList<DataAlgorithmMetadata.Source>();sources.add(DataAlgorithmMetadata.source(e.getValue().ingredient().provenance()));
                            if(e.getValue().nutrition()!=null)sources.add(DataAlgorithmMetadata.source(e.getValue().nutrition().provenance()));return List.copyOf(sources);
                        }))):null);
    }

    private static BigDecimal cleanQty(BigDecimal v) {
        BigDecimal rounded = v.setScale(2, java.math.RoundingMode.HALF_UP);
        return rounded.remainder(BigDecimal.ONE).signum() == 0
                ? rounded.setScale(0, java.math.RoundingMode.UNNECESSARY)
                : rounded.stripTrailingZeros();
    }

    private static BigDecimal metricIfComplete(com.foodai.backend.datafoundation.RecipeCalculator.Result result, String key) {
        if (result == null) return null;
        var m = result.metrics().get(key);
        return m != null && m.status() == com.foodai.backend.datafoundation.RecipeCalculator.Coverage.COMPLETE
                ? m.perServing().setScale(1, java.math.RoundingMode.HALF_UP)
                : null;
    }
}
