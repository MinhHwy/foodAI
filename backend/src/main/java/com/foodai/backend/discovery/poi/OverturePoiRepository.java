package com.foodai.backend.discovery.poi;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface OverturePoiRepository extends JpaRepository<OverturePoi, Long> {

    Optional<OverturePoi> findByOvertureId(String overtureId);

    @Query("SELECT p FROM OverturePoi p JOIN PoiAssessment a ON a.poi = p "
            + "WHERE p.providerId = 'overture-dn' AND a.tier = 'SOURCE_BACKED' AND a.assessmentState = 'ASSESSED' "
            + "AND (:category IS NULL OR p.canonicalCategory = :category) "
            + "AND p.latitude BETWEEN :latMin AND :latMax "
            + "AND p.longitude BETWEEN :lonMin AND :lonMax")
    List<OverturePoi> findAssessedInBoundingBox(
            @Param("category") OverturePoi.CanonicalCategory category,
            @Param("latMin") BigDecimal latMin, @Param("latMax") BigDecimal latMax,
            @Param("lonMin") BigDecimal lonMin, @Param("lonMax") BigDecimal lonMax);

    @Query("SELECT p FROM OverturePoi p JOIN PoiAssessment a ON a.poi = p "
            + "WHERE p.providerId = 'overture-dn' AND a.tier = 'SOURCE_BACKED' AND a.assessmentState = 'ASSESSED' "
            + "AND (:category IS NULL OR p.canonicalCategory = :category)")
    List<OverturePoi> findAssessedByCategory(
            @Param("category") OverturePoi.CanonicalCategory category);

    @Query("SELECT p FROM OverturePoi p JOIN PoiAssessment a ON a.poi = p "
            + "WHERE p.providerId = 'overture-dn' AND a.tier = 'SOURCE_BACKED' AND a.assessmentState = 'ASSESSED' "
            + "AND p.canonicalCategory IN (:categories) "
            + "AND p.latitude BETWEEN :latMin AND :latMax "
            + "AND p.longitude BETWEEN :lonMin AND :lonMax")
    List<OverturePoi> findAssessedByCategoriesInBoundingBox(
            @Param("categories") Set<OverturePoi.CanonicalCategory> categories,
            @Param("latMin") BigDecimal latMin, @Param("latMax") BigDecimal latMax,
            @Param("lonMin") BigDecimal lonMin, @Param("lonMax") BigDecimal lonMax);

    @Query("SELECT p FROM OverturePoi p JOIN PoiAssessment a ON a.poi = p "
            + "WHERE p.providerId = 'overture-dn' AND a.tier = 'SOURCE_BACKED' AND a.assessmentState = 'ASSESSED' "
            + "AND p.canonicalCategory IN (:categories)")
    List<OverturePoi> findAssessedByCategories(
            @Param("categories") Set<OverturePoi.CanonicalCategory> categories);

    @Query("SELECT p FROM OverturePoi p JOIN PoiAssessment a ON a.poi = p "
            + "WHERE p.providerId = 'overture-dn' AND a.tier = 'SOURCE_BACKED' AND a.assessmentState = 'ASSESSED' "
            + "AND (:category IS NULL OR p.canonicalCategory = :category) "
            + "AND p.nameFolded LIKE CONCAT('%', :foldedQuery, '%')")
    List<OverturePoi> findAssessedByNameFolded(
            @Param("category") OverturePoi.CanonicalCategory category,
            @Param("foldedQuery") String foldedQuery);

    @Query("SELECT p FROM OverturePoi p JOIN PoiAssessment a ON a.poi = p "
            + "WHERE p.providerId = 'overture-dn' AND a.tier = 'SOURCE_BACKED' AND a.assessmentState = 'ASSESSED' "
            + "AND (:category IS NULL OR p.canonicalCategory = :category) "
            + "AND p.nameFolded LIKE CONCAT('%', :foldedQuery, '%') "
            + "AND p.latitude BETWEEN :latMin AND :latMax "
            + "AND p.longitude BETWEEN :lonMin AND :lonMax")
    List<OverturePoi> findAssessedByNameFoldedInBoundingBox(
            @Param("category") OverturePoi.CanonicalCategory category,
            @Param("foldedQuery") String foldedQuery,
            @Param("latMin") BigDecimal latMin, @Param("latMax") BigDecimal latMax,
            @Param("lonMin") BigDecimal lonMin, @Param("lonMax") BigDecimal lonMax);

    @Query("SELECT COUNT(p) FROM OverturePoi p JOIN PoiAssessment a ON a.poi = p "
            + "WHERE p.providerId = 'overture-dn' AND a.tier = 'SOURCE_BACKED' AND a.assessmentState = 'ASSESSED' "
            + "AND (:category IS NULL OR p.canonicalCategory = :category)")
    long countAssessed(@Param("category") OverturePoi.CanonicalCategory category);

    long count();

    long countByProviderId(String providerId);
}
