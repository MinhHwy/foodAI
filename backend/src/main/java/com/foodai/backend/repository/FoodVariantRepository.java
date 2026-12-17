package com.foodai.backend.repository;

import com.foodai.backend.entity.Food;
import com.foodai.backend.entity.FoodVariant;
import java.util.List;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface FoodVariantRepository extends JpaRepository<FoodVariant, Long> {
    List<FoodVariant> findByFoodIdAndActiveTrueOrderByDisplayOrderAscIdAsc(Long foodId);

    List<FoodVariant> findByFoodIdOrderByDisplayOrderAscIdAsc(Long foodId);

    @Query("""
        select v from FoodVariant v join fetch v.food f
        where v.active = true and v.other = false
          and v.nutritionStatus = com.foodai.backend.entity.Food$NutritionStatus.AVAILABLE
          and f.catalogStatus = com.foodai.backend.entity.Food$CatalogStatus.PUBLISHED
        order by f.id, v.displayOrder, v.id
        """)
    List<FoodVariant> findAllAvailablePublished();

    /** Accent-insensitive search relies on the utf8mb4_0900_ai_ci collation of name_vi. */
    @Query("""
        select v from FoodVariant v join fetch v.food f
        where v.active = true and f.catalogStatus = :status
          and (:foodId is null or f.id = :foodId)
          and (lower(v.nameVi) like lower(concat('%', :q, '%'))
            or lower(v.variantKey) like lower(concat('%', :q, '%'))
            or lower(f.nameVi) like lower(concat('%', :q, '%')))
        order by f.nameVi, v.displayOrder, v.id
        """)
    List<FoodVariant> search(@Param("q") String q, @Param("foodId") Long foodId,
                             @Param("status") Food.CatalogStatus status, Pageable pageable);
}
