package com.foodai.backend.recommendation;

import com.foodai.backend.datafoundation.DataModel.Provenance;
import com.foodai.backend.datafoundation.RecipeCalculator;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import static com.foodai.backend.recommendation.CookHomeCostCalculator.*;
import static com.foodai.backend.recommendation.DataAlgorithmAssessment.*;

/** Shared opt-in metadata; no fallback from purchase to consumption or missing data to zero. */
public final class DataAlgorithmMetadata {
    private DataAlgorithmMetadata() {}
    public static final String VERSION = "DATA_ALGORITHM_V1";
    public record Source(String sourceId, String recordId, String url, String title, String permissionStatus,
                         Instant retrievedAt, Instant updatedAt, String verificationStatus) {}
    public record Nutrients(BigDecimal caloriesKcal, BigDecimal proteinG, BigDecimal carbsG, BigDecimal fatG) {}
    public record NutritionData(String status, Nutrients total, Nutrients perServing, Nutrients knownSubtotal,
                                List<String> missingIngredientKeys, List<Source> sources, String method, String confidence) {}
    public record CostData(String currency, int people, String region, DataAlgorithmAssessment.Cost consumption,
                           DataAlgorithmAssessment.Cost purchase, String catalogVersion, Instant evaluatedAt, List<Source> sources) {}
    public record Eligibility(String classification, boolean nutritionQualified, boolean budgetQualified,
                              String allergyStatus, List<String> reasonCodes) {}

    public static Source source(Provenance source) {
        return new Source(source.source(),source.externalId(),source.sourceUrl().startsWith("https://")?source.sourceUrl():null,source.source(),
                source.permissionVerified()?"CLEARED":"PENDING",source.retrievedAt(),source.updatedAt(),"ESTIMATED");
    }
    public static NutritionData nutrition(RecommendationContract.Candidate candidate, RecipeCalculator.Result result, int people) {
        BigDecimal scale = BigDecimal.valueOf(people).divide(candidate.recipe().servings(),18,RoundingMode.HALF_UP);
        Nutrients total = nutrients(result,0,scale), perServing = nutrients(result,1,BigDecimal.ONE), subtotal = nutrients(result,2,scale);
        boolean complete = total.caloriesKcal()!=null && total.proteinG()!=null && total.carbsG()!=null && total.fatG()!=null;
        boolean any = subtotal.caloriesKcal()!=null || subtotal.proteinG()!=null || subtotal.carbsG()!=null || subtotal.fatG()!=null;
        List<String> missing = new ArrayList<>(); List<Source> sources = new ArrayList<>();
        for (var line : candidate.recipe().ingredients()) {
            var data = candidate.ingredients().get(line.ingredientKey());
            var n = data == null ? null : data.nutrition();
            if (n == null || n.kcal()==null || n.protein()==null || n.carbs()==null || n.fat()==null
                    || n.state()!=data.ingredient().state() || n.state()==com.foodai.backend.datafoundation.DataModel.FoodState.UNKNOWN
                    || (line.unit()!=com.foodai.backend.datafoundation.DataModel.Unit.G
                        && line.unit()!=com.foodai.backend.datafoundation.DataModel.Unit.KG
                        && DataAlgorithmConversions.forIngredient(line.ingredientKey(), line.unit()) == null))
                missing.add(line.ingredientKey());
            if(n!=null) sources.add(source(n.provenance()));
        }
        return new NutritionData(complete?"COMPLETE":any?"PARTIAL":"UNKNOWN",total,perServing,subtotal,
                List.copyOf(missing),sources.stream().distinct().toList(),"INGREDIENT_CALCULATION",complete?"LOW":"UNKNOWN");
    }
    private static Nutrients nutrients(RecipeCalculator.Result result,int kind,BigDecimal scale) {
        return new Nutrients(metric(result,"kcal",kind,scale),metric(result,"proteinG",kind,scale),
                metric(result,"carbsG",kind,scale),metric(result,"fatG",kind,scale));
    }
    private static BigDecimal metric(RecipeCalculator.Result result,String key,int kind,BigDecimal scale) {
        var m=result==null?null:result.metrics().get(key);
        BigDecimal value=m==null?null:kind==0?m.total():kind==1?m.perServing():m.knownSubtotal();
        return value==null?null:value.multiply(scale).setScale(2,RoundingMode.HALF_UP);
    }

    public static CostData costs(RecommendationContract.Candidate candidate, int people, String region, Instant now,
                                 Map<String,CookHomePriceCatalog.Quote> quotes, Map<String,BigDecimal> pantry, String catalogVersion) {
        List<Amount> consumption=new ArrayList<>(),purchase=new ArrayList<>();
        List<String> missingConsumption=new ArrayList<>(),missingPurchase=new ArrayList<>();
        List<Source> sources=new ArrayList<>();
        for(var input:candidate.recipe().ingredients()) {
            String key=input.ingredientKey(); var data=candidate.ingredients().get(key); var quote=quotes.get(key);
            Unit from=Unit.valueOf(input.unit().name()),unit=base(from);
            BigDecimal quantity=canonical(input.quantity(),from).multiply(BigDecimal.valueOf(people))
                    .divide(candidate.recipe().servings(),18,RoundingMode.CEILING);
            boolean stateMatches = quote != null && data != null && (quote.state().equals(data.ingredient().state().name())
                    || ("UNKNOWN".equals(quote.state()) && data.ingredient().state() == com.foodai.backend.datafoundation.DataModel.FoodState.RAW
                        && java.util.Set.of("data03-water", "data03b-cooking-oil", "data03b-rice-vinegar", "data03b-salt", "data03b-sugar", "data03b-tofu").contains(key)));
            boolean compatible=quote!=null && data!=null && quote.ingredientKey().equals(key)
                    && stateMatches && quote.eligible(region,now);
            if(compatible && quote.unit()!=unit) {
                if(quote.conversionFactors().containsKey(unit)) {
                    quantity=quantity.multiply(quote.conversionFactors().get(unit)); unit=quote.unit();
                } else {
                    BigDecimal perMl = DataAlgorithmConversions.gramsPerMl(key);
                    if (perMl != null && unit == Unit.G && quote.unit() == Unit.ML) {
                        quantity = quantity.divide(perMl, 12, RoundingMode.HALF_UP);
                        unit = Unit.ML;
                    } else if (perMl != null && unit == Unit.ML && quote.unit() == Unit.G) {
                        quantity = quantity.multiply(perMl);
                        unit = Unit.G;
                    } else {
                        compatible = false;
                    }
                }
            }
            Amount consumed=compatible?price(quantity,quote.basisQuantity(),quote.prices(),quote.verificationStatus()):unknown("MISSING_OR_INELIGIBLE_PRICE");
            consumption.add(consumed);
            if(consumed.missingCount()>0)missingConsumption.add(key);
            // Pantry is already normalized to this same canonical unit by the caller.
            var needed=purchase(quantity,pantry.getOrDefault(key,BigDecimal.ZERO),compatible?quote.packSize():null);
            Amount bought;
            if(needed.toBuyQuantity().signum()==0) {
                bought=new Amount(new Range(BigDecimal.ZERO,BigDecimal.ZERO,BigDecimal.ZERO),1,0,
                        CookHomeCostCalculator.Verification.VERIFIED,List.of("PANTRY_COVERS_REQUIRED_QUANTITY"));
            } else if(!compatible || needed.purchaseQuantity()==null) bought=unknown("PACK_METADATA_MISSING");
            else bought=price(needed.purchaseQuantity(),quote.basisQuantity(),quote.prices(),quote.verificationStatus());
            purchase.add(bought);
            if(bought.missingCount()>0)missingPurchase.add(key);
            if(compatible)for(var s:quote.sources())sources.add(new Source(s.sourceName(),s.externalId(),s.sourceUrl(),s.sourceName(),
                    s.permissionVerified()?"CLEARED":"PENDING",null,s.updatedAt(),quote.verificationStatus().name()));
        }
        return new CostData("VND",people,region,fromCookAmount(sum(consumption),missingConsumption),
                fromCookAmount(sum(purchase),missingPurchase),catalogVersion,now,sources.stream().distinct().toList());
    }
    public static void version(String version) {
        if(version!=null&&!VERSION.equals(version))throw new RecommendationController.Failure(400,"UNSUPPORTED_CONTRACT_VERSION");
    }
}
