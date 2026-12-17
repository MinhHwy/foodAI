-- DISCOVERY-POI-INTEGRATION-01 · Rollback Migration
-- Drop order: assessments first (FK dependency), then pois

DROP TABLE IF EXISTS discovery_poi_assessments;
DROP TABLE IF EXISTS discovery_pois;
