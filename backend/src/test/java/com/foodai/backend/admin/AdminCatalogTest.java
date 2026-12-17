package com.foodai.backend.admin;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import com.foodai.backend.admin.AdminResourcePolicy.Resource;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.ObjectMapper;

class AdminCatalogTest {
    final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    final ObjectMapper mapper = new ObjectMapper();
    final AdminCatalogService catalog = new AdminCatalogService(jdbc, new AdminReadService(jdbc, mapper, "+00:00"));

    @Test void renameLegacyFoodWithoutTouchingVerifiedNutritionOrMetadata() {
        var before = Map.<String,Object>of("nameVi", "Old", "nutritionStatus", "AVAILABLE",
                "caloriesKcal", 155, "sourceMetadata", List.of());
        catalog.patch(Resource.foods, 1, mapper.readTree("{\"nameVi\":\"  New  \"}"), before, 7L, Instant.EPOCH);
        verify(jdbc).update("UPDATE foods SET name_vi=?,updated_by=? WHERE id=?", "New", 7L, 1L);
        verifyNoMoreInteractions(jdbc);
    }

    @Test void editRegionAndClearOptionalNameOnly() {
        catalog.patch(Resource.foods, 1, mapper.readTree("{\"nameEn\":null,\"regionVi\":\"Hue\"}"),
                Map.of(), 7L, Instant.EPOCH);
        verify(jdbc).update("UPDATE foods SET name_en=?,region_vi=?,updated_by=? WHERE id=?", null, "Hue", 7L, 1L);
        verifyNoMoreInteractions(jdbc);
    }

    @Test void descriptivePatchCannotBypassNutritionChecksOrAllowBlankNames() {
        for (String json : List.of("{\"nameVi\":\" \"}", "{\"nameVi\":null}", "{\"nameVi\":\"New\",\"caloriesKcal\":111}",
                "{\"nameVi\":\"New\",\"sourceMetadata\":[]}", "{\"nameVi\":\"New\",\"updated_by\":99}",
                "{\"regionVi\":\"" + "a".repeat(121) + "\"}")) {
            assertEquals(400, assertThrows(AdminFailure.class, () ->
                    catalog.patch(Resource.foods, 1, mapper.readTree(json), Map.of(), 7L, Instant.EPOCH)).status());
        }
        verifyNoInteractions(jdbc);
    }

    @Test void agreedAdminAuditProjectionNeverReturnsLegacyPayloadOrUnvalidatedRequestId() {
        var raw=new java.util.LinkedHashMap<String,Object>();
        raw.put("id",12L);raw.put("actorId",7L);raw.put("action","free text TEST_HEALTH");
        raw.put("resourceType","free text TEST_SECRET");raw.put("resourceId",7L);
        raw.put("outcome","FAILED");raw.put("createdAt","2026-12-02 00:00:00");raw.put("internalClockBasis","UTC");
        raw.put("requestId","TEST_TOKEN");raw.put("details",Map.of("notes","TEST_HEALTH"));raw.put("actorEmail","private@example.invalid");
        when(jdbc.queryForList(anyString(),eq(12L))).thenReturn(List.of(raw));
        var response=new AdminReadService(jdbc,mapper,"").detail(Resource.audit_logs,12L);
        assertEquals("LEGACY_EVENT",response.get("action"));assertNull(response.get("resourceType"));assertNull(response.get("requestId"));
        assertFalse(response.containsKey("details"));assertFalse(response.containsKey("actorEmail"));
        assertEquals("2026-12-02T00:00:00Z",response.get("createdAt"));
        assertTrue(raw.containsKey("details"));
    }

    @Test void sensitiveResourcesRejectCatalogCreationBeforePersistence() {
        for (var resource : List.of(Resource.users, Resource.audit_logs)) {
            var error = assertThrows(AdminFailure.class, () -> catalog.create(resource,
                    mapper.readTree("{\"role\":\"ADMIN\"}"), 7L, Instant.now()));
            assertEquals(405, error.status());
        }
        verifyNoInteractions(jdbc);
    }

    @Test void ingredientCreationRejectsClientPrivilegeFieldsBeforePersistence() {
        assertEquals(400, assertThrows(AdminFailure.class, () -> catalog.create(Resource.ingredients,
                mapper.readTree("{\"key\":\"rice\",\"name\":\"Rice\",\"role\":\"ADMIN\"}"),
                7L, Instant.now())).status());
        verifyNoInteractions(jdbc);
    }

    @Test void referencedIngredientCannotBeDeleted() {
        when(jdbc.queryForList(anyString(), eq("ingredients"))).thenReturn(List.of(
                Map.of("table_name", "recipe_ingredients", "column_name", "ingredient_id")));
        when(jdbc.queryForList(contains("SELECT 1 FROM"), eq(12L))).thenReturn(List.of(Map.of("1", 1)));
        assertEquals("RESOURCE_IN_USE", assertThrows(AdminFailure.class,
                () -> catalog.delete(Resource.ingredients, 12L)).code());
        verify(jdbc, never()).update(anyString(), any(Object[].class));
    }

    @Test void recipeDeletionRemovesOwnedChildrenAndCurrentMetadataButKeepsHistory() {
        when(jdbc.queryForList(anyString(), eq("recipes"))).thenReturn(List.of(
                Map.of("table_name", "recipe_steps", "column_name", "recipe_id")));
        catalog.delete(Resource.recipes, 12L);
        verify(jdbc).update("DELETE FROM recipe_ingredients WHERE recipe_id=?", 12L);
        verify(jdbc).update("DELETE FROM recipe_steps WHERE recipe_id=?", 12L);
        verify(jdbc).update("DELETE FROM recipes WHERE id=?", 12L);
        verify(jdbc).update("DELETE FROM admin_catalog_metadata WHERE resource_type=? AND resource_id=?", "recipes", 12L);
        verify(jdbc, never()).update(contains("metadata_history"), any(Object[].class));
    }

    @Test void auditAndPriceDeletionAreReadOnlyOrUnsupported() {
        for (var resource : List.of(Resource.audit_logs, Resource.prices))
            assertEquals(405, assertThrows(AdminFailure.class, () -> catalog.delete(resource, 12L)).status());
        verifyNoInteractions(jdbc);
    }
}
