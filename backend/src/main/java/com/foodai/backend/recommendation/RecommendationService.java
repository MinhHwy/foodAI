package com.foodai.backend.recommendation;

import com.foodai.backend.entity.UserAllergy;
import com.foodai.backend.entity.UserDietaryPreference;
import com.foodai.backend.entity.UserProfile;
import com.foodai.backend.repository.UserAllergyRepository;
import com.foodai.backend.repository.UserDietaryPreferenceRepository;
import com.foodai.backend.repository.UserProfileRepository;
import jakarta.validation.Validator;
import java.util.List;
import static com.foodai.backend.recommendation.RecommendationContract.*;

public class RecommendationService {
    private final RecommendationCatalog catalog; private final RecommendationEngine engine; private final Validator validator;
    private final boolean priceAwareEnabled;
    private final ChainPricingService chains;
    private final UserAllergyRepository allergyRepo;
    private final UserDietaryPreferenceRepository prefRepo;
    private final UserProfileRepository profileRepo;

    public RecommendationService(RecommendationCatalog catalog, RecommendationEngine engine, Validator validator) {
        this(catalog, engine, validator, false);
    }
    public RecommendationService(RecommendationCatalog catalog, RecommendationEngine engine, Validator validator, boolean enabled) {
        this(catalog, engine, validator, enabled, null);
    }
    public RecommendationService(RecommendationCatalog catalog, RecommendationEngine engine, Validator validator, boolean enabled, ChainPricingService chains) {
        this(catalog, engine, validator, enabled, chains, null, null, null);
    }
    public RecommendationService(RecommendationCatalog catalog, RecommendationEngine engine, Validator validator,
            boolean enabled, ChainPricingService chains,
            UserAllergyRepository allergyRepo, UserDietaryPreferenceRepository prefRepo, UserProfileRepository profileRepo) {
        this.catalog = catalog; this.engine = engine; this.validator = validator;
        this.priceAwareEnabled = enabled; this.chains = chains;
        this.allergyRepo = allergyRepo; this.prefRepo = prefRepo; this.profileRepo = profileRepo;
    }

    public Response recommend(Request request) {
        return recommend(request, null);
    }

    public Response recommend(Request request, Long userId) {
        if (request == null || !validator.validate(request).isEmpty()) throw new IllegalArgumentException("INVALID_RECOMMENDATION_REQUEST");
        if (request.pricingMode() == PricingMode.CHAIN_REFERENCE_V1) {
            if (chains == null) throw new RecommendationController.Failure(503, "RECOMMENDATIONS_NOT_CONFIGURED");
            return chains.recommend(request, engine);
        }
        if (request.pricingMode() == PricingMode.PRICE_AWARE_V1 && !priceAwareEnabled)
            throw new RecommendationController.Failure(503, "RECOMMENDATIONS_NOT_CONFIGURED");
        var now = engine.evaluationTime();
        Catalog rawCatalog = catalog.load(request.region(), request.pricingMode(), now);

        // Filter catalog by allergy and vegetarian constraints for consistency
        Catalog filteredCatalog = filterCatalogForUser(rawCatalog, userId);

        return engine.recommend(request, filteredCatalog, now);
    }

    private Catalog filterCatalogForUser(Catalog rawCatalog, Long userId) {
        if (userId == null || (allergyRepo == null && prefRepo == null)) return rawCatalog;

        List<UserAllergy> allergies = allergyRepo != null ? allergyRepo.findByUserIdOrderByIdAsc(userId) : List.of();
        List<UserDietaryPreference> prefs = prefRepo != null ? prefRepo.findByUserIdOrderByIdAsc(userId) : List.of();
        UserProfile.AllergyDeclarationStatus allergyStatus = UserProfile.AllergyDeclarationStatus.UNDECLARED;
        if (profileRepo != null) {
            allergyStatus = profileRepo.findById(userId)
                    .map(UserProfile::getAllergyDeclarationStatus)
                    .orElse(UserProfile.AllergyDeclarationStatus.UNDECLARED);
        }
        boolean userHasAllergies = allergyStatus == UserProfile.AllergyDeclarationStatus.HAS_ALLERGIES
                || !allergies.isEmpty();
        boolean isVegetarian = prefs.stream().anyMatch(p -> "vegetarian".equals(p.getPreferenceKey()));

        if (!userHasAllergies && !isVegetarian) return rawCatalog;

        List<Candidate> filtered = rawCatalog.candidates().stream().filter(candidate -> {
            var recipe = candidate.recipe();
            if (userHasAllergies && RecommendationSafety.shouldExcludeForAllergy(
                    recipe, candidate.ingredients(), allergies, true)) return false;
            if (isVegetarian && RecommendationSafety.isVegetarianUnsafe(recipe, candidate.ingredients())) return false;
            return true;
        }).toList();

        return new Catalog(filtered, rawCatalog.truncated());
    }

    public ChainPricingContract.ChainsResponse chains(String region, String channel) {
        if (chains == null) throw new RecommendationController.Failure(503, "RECOMMENDATIONS_NOT_CONFIGURED");
        return chains.chains(region, channel);
    }
    public ChainPricingContract.CompareResponse compare(ChainPricingContract.CompareRequest request) {
        if (chains == null) throw new RecommendationController.Failure(503, "RECOMMENDATIONS_NOT_CONFIGURED");
        return chains.compare(request);
    }
}
