package com.foodai.backend.repository;

import com.foodai.backend.entity.Food;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface FoodRepository extends JpaRepository<Food, Long> {
    @Query("""
        select f from Food f where f.catalogStatus = :status
        and (:categoryId is null or f.category.id = :categoryId)
        and (lower(f.nameVi) like lower(concat('%', :q, '%'))
          or lower(f.nameEn) like lower(concat('%', :q, '%'))
          or exists (select a.id from FoodAlias a where a.food = f
            and lower(a.aliasName) like lower(concat('%', :q, '%'))))
        """)
    Page<Food> searchCatalog(@Param("status") Food.CatalogStatus status, @Param("q") String q,
                             @Param("categoryId") Long categoryId, Pageable pageable);
}
