package com.foodai.backend.recommendation;

import java.time.*;
import jakarta.validation.Validator;
import org.springframework.context.annotation.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;

@Configuration
@ConditionalOnProperty(name="foodai.data02.enabled",havingValue="true")
public class RecommendationConfiguration {
    @Bean RecommendationCatalog recommendationCatalog(JdbcTemplate jdbc) { return new JdbcRecommendationCatalog(jdbc); }
    @Bean RecommendationEngine recommendationEngine(Validator validator) { return new RecommendationEngine(Clock.systemUTC(),Duration.ofDays(7),validator); }
    @Bean RecommendationService recommendationService(RecommendationCatalog catalog,RecommendationEngine engine,Validator validator,
            @org.springframework.beans.factory.annotation.Value("${foodai.rec04.enabled:false}") boolean enabled,
            @org.springframework.beans.factory.annotation.Value("${foodai.fc01.enabled:false}") boolean chainEnabled,
            com.foodai.backend.repository.UserAllergyRepository allergies,
            com.foodai.backend.repository.UserDietaryPreferenceRepository preferences,
            com.foodai.backend.repository.UserProfileRepository profiles) throws java.io.IOException {
        if(!chainEnabled)return new RecommendationService(catalog,engine,validator,enabled,null,allergies,preferences,profiles);
        com.foodai.backend.datafoundation.ChainPriceCatalog.Registry registry;
        try(var input=getClass().getResourceAsStream("/data/chain-registry.v1.json")){
            if(input==null)throw new IllegalStateException("Chain registry missing");
            registry=com.foodai.backend.datafoundation.ChainPriceCatalog.registry(input.readAllBytes(),Clock.systemUTC());
        }
        return new RecommendationService(catalog,engine,validator,enabled,new ChainPricingService(catalog,registry,Clock.systemUTC(),chainEnabled),allergies,preferences,profiles);
    }

    @Bean NextMealRecommendationService nextMealRecommendationService(
            RecommendationCatalog catalog,
            com.foodai.backend.repository.UserProfileRepository profiles,
            com.foodai.backend.repository.UserGoalRepository goals,
            com.foodai.backend.repository.DiaryMealRepository diaryMeals,
            com.foodai.backend.repository.DiaryItemRepository diaryItems,
            com.foodai.backend.repository.UserAllergyRepository allergies,
            com.foodai.backend.repository.UserDietaryPreferenceRepository preferences,
            com.foodai.backend.repository.UserSettingsRepository settingsRepo,
            com.foodai.backend.repository.FoodRepository foodRepo,
            DataAlgorithmPriceSource priceSource) {
        return new NextMealRecommendationService(catalog, profiles, goals, diaryMeals, diaryItems, allergies, preferences, settingsRepo, foodRepo, Clock.systemUTC(), priceSource);
    }
}
