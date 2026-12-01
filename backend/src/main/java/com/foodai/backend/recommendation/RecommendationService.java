package com.foodai.backend.recommendation;

import jakarta.validation.Validator;
import static com.foodai.backend.recommendation.RecommendationContract.*;

public class RecommendationService {
    private final RecommendationCatalog catalog; private final RecommendationEngine engine; private final Validator validator;
    private final boolean priceAwareEnabled;
    private final ChainPricingService chains;
    public RecommendationService(RecommendationCatalog catalog,RecommendationEngine engine,Validator validator) {
        this(catalog,engine,validator,false);
    }
    public RecommendationService(RecommendationCatalog catalog,RecommendationEngine engine,Validator validator,boolean enabled) {
        this(catalog,engine,validator,enabled,null);
    }
    public RecommendationService(RecommendationCatalog catalog,RecommendationEngine engine,Validator validator,boolean enabled,ChainPricingService chains) {
        this.catalog=catalog;this.engine=engine;this.validator=validator;this.priceAwareEnabled=enabled;this.chains=chains;
    }
    public Response recommend(Request request) {
        if(request==null || !validator.validate(request).isEmpty()) throw new IllegalArgumentException("INVALID_RECOMMENDATION_REQUEST");
        if(request.pricingMode()==PricingMode.CHAIN_REFERENCE_V1){if(chains==null)throw new RecommendationController.Failure(503,"RECOMMENDATIONS_NOT_CONFIGURED");return chains.recommend(request,engine);}
        if(request.pricingMode()==PricingMode.PRICE_AWARE_V1&&!priceAwareEnabled)throw new RecommendationController.Failure(503,"RECOMMENDATIONS_NOT_CONFIGURED");
        var now=engine.evaluationTime();
        return engine.recommend(request,catalog.load(request.region(),request.pricingMode(),now),now);
    }
    public ChainPricingContract.ChainsResponse chains(String region,String channel){if(chains==null)throw new RecommendationController.Failure(503,"RECOMMENDATIONS_NOT_CONFIGURED");return chains.chains(region,channel);}
    public ChainPricingContract.CompareResponse compare(ChainPricingContract.CompareRequest request){if(chains==null)throw new RecommendationController.Failure(503,"RECOMMENDATIONS_NOT_CONFIGURED");return chains.compare(request);}
}
