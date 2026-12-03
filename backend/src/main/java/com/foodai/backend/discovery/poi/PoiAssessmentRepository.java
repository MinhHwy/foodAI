package com.foodai.backend.discovery.poi;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PoiAssessmentRepository extends JpaRepository<PoiAssessment, Long> {

    Optional<PoiAssessment> findByPoi(OverturePoi poi);

    Optional<PoiAssessment> findByPoiId(Long poiId);
}
