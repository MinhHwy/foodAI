package com.foodai.backend.recommendation;

/** Read-only catalog boundary. No USDA calls, writes, automatic publication or cached mock recipes. */
public interface RecommendationCatalog {
    RecommendationContract.Catalog load(String region);
    default RecommendationContract.Catalog loadDish(String region,java.time.Instant now,Long foodId,Long recipeId) {
        var all=load(region,RecommendationContract.PricingMode.LEGACY_SCALAR,now);
        return new RecommendationContract.Catalog(all.candidates().stream().filter(c ->
                (recipeId==null || c.id()==recipeId) && (foodId==null || foodId.equals(c.recipe().foodId()))).toList(),false);
    }
    default RecommendationContract.Catalog load(String region,RecommendationContract.PricingMode mode,java.time.Instant now) { return load(region); }
    default RecommendationContract.Catalog loadSelectedRecipes(String region,java.time.Instant now,java.util.List<Long> recipeIds) {
        throw new RecommendationController.Failure(503,"RECOMMENDATIONS_NOT_CONFIGURED");
    }
    record ChainSnapshot(RecommendationContract.Catalog context,java.util.Map<String,RecommendationContract.Catalog> chains){
        public ChainSnapshot { chains=java.util.Map.copyOf(chains); }
    }
    default RecommendationContract.Catalog loadChain(String region,String channel,String chainId,com.foodai.backend.datafoundation.ChainPriceCatalog.Registry registry,java.time.Instant now,java.util.List<Long> recipeIds){throw new RecommendationController.Failure(503,"RECOMMENDATIONS_NOT_CONFIGURED");}
    default ChainSnapshot loadChains(String region,String channel,java.util.List<String> chainIds,com.foodai.backend.datafoundation.ChainPriceCatalog.Registry registry,java.time.Instant now,java.util.List<Long> recipeIds){throw new RecommendationController.Failure(503,"RECOMMENDATIONS_NOT_CONFIGURED");}
    default java.util.Map<String,Long> chainCounts(String region,String channel,com.foodai.backend.datafoundation.ChainPriceCatalog.Registry registry,java.time.Instant now){throw new RecommendationController.Failure(503,"RECOMMENDATIONS_NOT_CONFIGURED");}
}
