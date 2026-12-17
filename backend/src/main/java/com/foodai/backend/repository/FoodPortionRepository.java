package com.foodai.backend.repository;

import com.foodai.backend.entity.FoodPortion;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface FoodPortionRepository extends JpaRepository<FoodPortion, Long> {
    /** Food-level portions (variant IS NULL). */
    List<FoodPortion> findByFoodIdAndVariantIsNullAndActiveTrueOrderByDisplayOrderAsc(Long foodId);

    /** Variant-specific portions. */
    List<FoodPortion> findByVariantIdAndActiveTrueOrderByDisplayOrderAsc(Long variantId);
}
