package com.foodai.backend.service;

import com.foodai.backend.dto.request.*;
import com.foodai.backend.dto.response.DiaryResponse;
import com.foodai.backend.entity.*;
import com.foodai.backend.repository.*;
import com.foodai.backend.exception.FoodApiException;
import com.foodai.backend.food.controller.FoodController;
import com.foodai.backend.nutrition.service.NutritionService;
import com.foodai.backend.nutrition.dto.NutritionCalculationItem;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.test.util.ReflectionTestUtils;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** No Spring context, JDBC, HTTP calls or real database. All numeric values are test fixtures only. */
class CatalogNutritionDecouplingTest {
    private final NutritionCalculator calculator = new NutritionCalculator();
    private static BigDecimal d(String value) { return new BigDecimal(value); }
    private static Food pending(long id) {
        Food f = new Food(); ReflectionTestUtils.setField(f, "id", id);
        f.setNameVi("Test food " + id); f.setCatalogStatus(Food.CatalogStatus.PUBLISHED);
        f.setStandardServingLabel("Weigh in grams"); return f;
    }
    private static Food available(long id) {
        Food f = pending(id); f.setNutritionStatus(Food.NutritionStatus.AVAILABLE);
        f.setCaloriesPer100gKcal(d("100")); f.setProteinPer100gG(d("10"));
        f.setCarbsPer100gG(d("20")); f.setFatPer100gG(d("3"));
        f.setDataQuality(Food.DataQuality.VERIFIED); f.setNutritionSource("Unit test fixture"); return f;
    }
    @Test void pendingOrUnknownQuantityNeverBecomesZero() {
        assertNull(calculator.forGrams(pending(1), d("150")));
        assertNull(calculator.forGrams(available(1), null));
        assertNull(calculator.grams(pending(1), null, null));
        assertNull(calculator.multiplier(null, pending(1), null));
        assertThrows(FoodApiException.class, () -> calculator.grams(pending(1), null, BigDecimal.ONE));
        assertThrows(FoodApiException.class, () -> calculator.forGrams(pending(1), BigDecimal.ZERO));
    }
    @Test void incompleteAvailableProfileIsUnavailable() {
        Food f = available(1); f.setProteinPer100gG(null);
        assertNull(calculator.forGrams(f, d("100")));
    }
    @Test void summaryDistinguishesEmptyUnknownPartialAndComplete() {
        var known = calculator.forGrams(available(1), d("150"));
        assertEquals(DiaryResponse.Completeness.EMPTY, NutritionSummary.of(List.of(), false).status());
        var unknown = NutritionSummary.of(Arrays.asList(null, null), false);
        assertEquals(DiaryResponse.Completeness.UNKNOWN, unknown.status());
        assertNull(unknown.total()); assertNull(unknown.knownSubtotal());
        var partial = NutritionSummary.of(Arrays.asList(known, null), true);
        assertEquals(DiaryResponse.Completeness.PARTIAL, partial.status());
        assertNull(partial.total()); assertEquals(d("150.00"), partial.knownSubtotal().caloriesKcal());
        assertEquals(1, partial.missingItemCount()); assertTrue(partial.containsUnverifiedData());
        assertEquals(DiaryResponse.Completeness.COMPLETE, NutritionSummary.of(List.of(known), false).status());
    }
    @Test void frozenProfileDoesNotChangeWhenCatalogIsEnriched() {
        Food f = pending(1); var frozen = DiaryNutritionSnapshot.capture(f);
        f.setNutritionStatus(Food.NutritionStatus.AVAILABLE); f.setCaloriesPer100gKcal(d("999"));
        assertNull(DiaryNutritionSnapshot.calculate(frozen, d("100")));
    }
    @Test void legacyAnchorDoesNotAccumulateRoundingDrift() {
        DiaryItem i = new DiaryItem(); i.setConsumedGrams(d("300")); i.setPortionMultiplier(BigDecimal.ONE);
        i.setCaloriesKcal(d("100.00")); i.setProteinG(d("10.00")); i.setCarbsG(d("20.00")); i.setFatG(d("3.00"));
        var basis = DiaryNutritionSnapshot.basis(i);
        assertEquals(d("33.33"), DiaryNutritionSnapshot.calculate(basis, d("100")).caloriesKcal());
        i.setNutritionSnapshot(basis); i.setConsumedGrams(d("100")); i.setCaloriesKcal(d("33.33"));
        assertEquals(d("100.00"), DiaryNutritionSnapshot.calculate(DiaryNutritionSnapshot.basis(i), d("300")).caloriesKcal());
        assertTrue(DiaryNutritionSnapshot.unverified(i));
    }
    @Test void legacyWithoutWeightDoesNotInventNutritionBasis() {
        assertThrows(FoodApiException.class, () -> DiaryNutritionSnapshot.calculate(
                DiaryNutritionSnapshot.basis(new DiaryItem()), d("100")));
    }
    @Test void mealWithMultiplePendingFoodsAndNoQuantityCanBeSaved() {
        var meals = mock(DiaryMealRepository.class); var items = mock(DiaryItemRepository.class);
        var foods = mock(FoodRepository.class); List<DiaryItem> saved = new ArrayList<>();
        when(foods.findById(1L)).thenReturn(Optional.of(pending(1)));
        when(foods.findById(2L)).thenReturn(Optional.of(pending(2)));
        when(meals.save(any())).thenAnswer(inv -> { DiaryMeal m = inv.getArgument(0); ReflectionTestUtils.setField(m,"id",9L); return m; });
        when(items.save(any())).thenAnswer(inv -> { DiaryItem i = inv.getArgument(0); saved.add(i); return i; });
        when(items.findByMealIdOrderByIdAsc(9L)).thenAnswer(inv -> saved);
        var service = new FoodDiaryService(meals, items, foods, mock(RecognitionItemRepository.class),
                mock(UserSettingsRepository.class), calculator);
        var request = new CreateDiaryMealRequest(MealType.LUNCH, OffsetDateTime.parse("2026-11-08T12:00:00+07:00"), null,
                List.of(new CreateDiaryMealRequest.Item(1L,null,null,null), new CreateDiaryMealRequest.Item(2L,null,null,null)));
        var response = service.create(new User(7L),request);
        assertEquals(2,response.items().size()); assertNull(response.total());
        assertEquals(DiaryResponse.Completeness.UNKNOWN,response.nutritionSummary().status());
        for (var i : saved) { assertNull(i.getCaloriesKcal()); assertNull(i.getConsumedGrams()); assertNull(i.getPortionMultiplier()); }
    }
    @Test void archivedHistoryQuantityEditDoesNotReadNewCatalog() {
        var meals=mock(DiaryMealRepository.class); var items=mock(DiaryItemRepository.class); var foods=mock(FoodRepository.class);
        DiaryMeal meal=new DiaryMeal(); ReflectionTestUtils.setField(meal,"id",9L); meal.setUser(new User(7L));
        DiaryItem item=new DiaryItem(); item.setFood(available(1)); item.getFood().setCatalogStatus(Food.CatalogStatus.ARCHIVED);
        item.setConsumedGrams(d("200")); item.setPortionMultiplier(BigDecimal.ONE);
        item.setCaloriesKcal(d("200"));item.setProteinG(d("20"));item.setCarbsG(d("40"));item.setFatG(d("6"));
        when(meals.findOwnedForUpdate(9L,7L)).thenReturn(Optional.of(meal));
        when(items.findByIdAndMealId(3L,9L)).thenReturn(Optional.of(item));
        when(items.findByMealIdOrderByIdAsc(9L)).thenReturn(List.of(item));
        var service=new FoodDiaryService(meals,items,foods,mock(RecognitionItemRepository.class),mock(UserSettingsRepository.class),calculator);
        service.updateItem(new User(7L),9L,3L,new UpdateDiaryItemRequest(null,null,d("100")));
        assertEquals(d("100.00"),item.getCaloriesKcal()); verifyNoInteractions(foods);
        assertEquals("LEGACY_RECORDED_AMOUNT",item.getNutritionSnapshot().get("basis"));
    }
    @Test void pendingPublishedRecognitionCanBeConfirmedWithoutWeight() {
        var sessions=mock(RecognitionSessionRepository.class);var items=mock(RecognitionItemRepository.class);
        var foods=mock(FoodRepository.class); RecognitionSession session=new RecognitionSession();
        session.setStatus(RecognitionSession.Status.COMPLETED);
        RecognitionItem item=new RecognitionItem();item.setSession(session);item.setItemStatus(RecognitionItem.ItemStatus.PREDICTED);
        ReflectionTestUtils.setField(session,"id",9L);
        when(sessions.findByIdAndUserId(9L,7L)).thenReturn(Optional.of(session));
        when(items.findLockedById(3L)).thenReturn(Optional.of(item)); when(foods.findById(1L)).thenReturn(Optional.of(pending(1)));
        when(items.findBySessionIdOrderByIdAsc(9L)).thenReturn(List.of(item));
        var service=new RecognitionService(sessions,items,mock(RecognitionFeedbackRepository.class),foods,calculator);
        service.confirm(9L,3L,new ConfirmRecognitionItemRequest(RecognitionItem.ItemStatus.CONFIRMED,1L,null,null,null),new User(7L));
        assertEquals(RecognitionItem.ItemStatus.CONFIRMED,item.getItemStatus());
        assertNull(item.getEstimatedGrams()); assertNull(item.getPortionMultiplier());
    }
    @Test void repeatedLabelsProduceDistinctItemsInOneSession() {
        var sessions=mock(RecognitionSessionRepository.class);var items=mock(RecognitionItemRepository.class);
        var mappings=mock(ModelFoodClassRepository.class);var session=new RecognitionSession();session.setStatus(RecognitionSession.Status.UPLOADED);
        when(sessions.findLockedById(9L)).thenReturn(Optional.of(session));
        var mapping=mock(ModelFoodClass.class);when(mapping.getFood()).thenReturn(pending(1));
        when(mappings.findByModelVersionAndClassLabel("v1","pho_bo")).thenReturn(Optional.of(mapping));
        var prediction=new RecognitionResultIngestionService.Prediction("pho_bo",d("0.9"),null,null,null,null,null,
                null, null, null, null, null, null, null, null);
        new RecognitionResultIngestionService(sessions,items,mappings).saveAiResults(9L,"v1",List.of(prediction,prediction));
        var capture=org.mockito.ArgumentCaptor.forClass(RecognitionItem.class); verify(items,times(2)).save(capture.capture());
        assertNotSame(capture.getAllValues().get(0),capture.getAllValues().get(1));
    }
    @Test void catalogRequestsPublishedFoodsWithBoundedPagination() {
        var foods=mock(FoodRepository.class);
        when(foods.searchCatalog(eq(Food.CatalogStatus.PUBLISHED),eq("pho"),isNull(),any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(pending(1))));
        var result=new FoodController(foods).catalog(" pho ",null,-2,1000).getData();
        assertEquals(Food.NutritionStatus.PENDING,result.items().get(0).nutritionStatus());
        var page=org.mockito.ArgumentCaptor.forClass(Pageable.class);
        verify(foods).searchCatalog(eq(Food.CatalogStatus.PUBLISHED),eq("pho"),isNull(),page.capture());
        assertEquals(100,page.getValue().getPageSize()); assertEquals(0,page.getValue().getPageNumber());
    }
    @Test void mixedNutritionBatchKeepsFlatApiFieldsAndPartialSubtotal() {
        var foods=mock(FoodRepository.class);when(foods.findAllById(anyList())).thenReturn(List.of(available(1),pending(2)));
        var result=new NutritionService(foods,calculator).calculateMultiple(List.of(
                new NutritionCalculationItem(1L,d("100")),new NutritionCalculationItem(2L,d("200"))));
        assertNull(result.items().get(1).caloriesKcal()); assertNull(result.totals().caloriesKcal());
        assertEquals(d("100.00"),result.nutritionSummary().knownSubtotal().caloriesKcal());
        assertEquals(DiaryResponse.Completeness.PARTIAL,result.nutritionSummary().status());
    }
    @Test void apiJsonPreservesExplicitNullAndExistingFlatFieldNames() {
        var foods=mock(FoodRepository.class);when(foods.findById(1L)).thenReturn(Optional.of(pending(1)));
        var value=new NutritionService(foods,calculator).calculate(1L,d("100"));
        var tree=new tools.jackson.databind.ObjectMapper().valueToTree(value);
        assertTrue(tree.get("caloriesKcal").isNull());
        assertEquals("PENDING",tree.get("nutritionStatus").asString());
        assertEquals("UNAVAILABLE",tree.get("calculationStatus").asString());
        assertEquals(1L,tree.get("foodId").asLong());
    }
    @Test void confirmedMultiFoodSessionCanBeLoggedWithUnknownAmounts() {
        var meals=mock(DiaryMealRepository.class); var diary=mock(DiaryItemRepository.class);
        var recognized=mock(RecognitionItemRepository.class); var session=new RecognitionSession();
        session.setUser(new User(7L));session.setStatus(RecognitionSession.Status.COMPLETED);
        List<DiaryItem> saved=new ArrayList<>();
        for (long id : List.of(1L,2L)) {
            var item=new RecognitionItem();item.setSession(session);item.setSelectedFood(pending(id));
            item.setItemStatus(RecognitionItem.ItemStatus.CONFIRMED);
            when(recognized.findLockedById(id)).thenReturn(Optional.of(item));
        }
        when(meals.save(any())).thenAnswer(inv -> { DiaryMeal m=inv.getArgument(0);ReflectionTestUtils.setField(m,"id",9L);return m; });
        when(diary.save(any())).thenAnswer(inv -> {DiaryItem i=inv.getArgument(0);saved.add(i);return i;});
        when(diary.findByMealIdOrderByIdAsc(9L)).thenAnswer(inv -> saved);
        var service=new FoodDiaryService(meals,diary,mock(FoodRepository.class),recognized,mock(UserSettingsRepository.class),calculator);
        var request=new CreateDiaryMealRequest(MealType.LUNCH,OffsetDateTime.parse("2026-11-08T12:00:00+07:00"),null,List.of(
                new CreateDiaryMealRequest.Item(null,1L,null,null),new CreateDiaryMealRequest.Item(null,2L,null,null)));
        var result=service.create(new User(7L),request);
        assertEquals(DiaryMeal.SourceType.RECOGNITION,result.sourceType());assertEquals(2,result.items().size());
        assertTrue(saved.stream().allMatch(i -> i.getRecognitionItem()!=null && i.getCaloriesKcal()==null));
    }
    @Test void dailySummaryCountsUnknownItemsInsidePartialMeals() {
        var meals=mock(DiaryMealRepository.class);var items=mock(DiaryItemRepository.class);
        DiaryMeal meal=new DiaryMeal();ReflectionTestUtils.setField(meal,"id",9L);
        var known=new DiaryItem();known.setCaloriesKcal(d("100"));known.setProteinG(d("10"));known.setCarbsG(d("20"));known.setFatG(d("3"));
        when(meals.findByUserIdAndLocalMealDateBetweenOrderByEatenAtUtcDesc(eq(7L),any(),any())).thenReturn(List.of(meal));
        when(items.findByMealIdInOrderByIdAsc(List.of(9L))).thenReturn(List.of(withMeal(known,meal),withMeal(new DiaryItem(),meal)));
        var service=new FoodDiaryService(meals,items,mock(FoodRepository.class),mock(RecognitionItemRepository.class),mock(UserSettingsRepository.class),calculator);
        var day=service.history(new User(7L),java.time.LocalDate.of(2026,11,8),java.time.LocalDate.of(2026,11,8));
        assertNull(day.total());assertEquals(1,day.nutritionSummary().missingItemCount());
        assertEquals(d("100.00"),day.nutritionSummary().knownSubtotal().caloriesKcal());
    }
    private static DiaryItem withMeal(DiaryItem i,DiaryMeal meal) { i.setMeal(meal);return i; }
    @Test void archivedFoodsCannotBeUsedForANewMeal() {
        var foods=mock(FoodRepository.class);Food f=pending(1);f.setCatalogStatus(Food.CatalogStatus.ARCHIVED);
        when(foods.findById(1L)).thenReturn(Optional.of(f));var diary=mock(DiaryItemRepository.class);
        var meals=mock(DiaryMealRepository.class);when(meals.save(any())).thenAnswer(inv -> inv.getArgument(0));
        var service=new FoodDiaryService(meals,diary,foods,mock(RecognitionItemRepository.class),mock(UserSettingsRepository.class),calculator);
        assertThrows(FoodApiException.class,() -> service.create(new User(7L),new CreateDiaryMealRequest(MealType.LUNCH,
                OffsetDateTime.parse("2026-11-08T12:00:00+07:00"),null,List.of(new CreateDiaryMealRequest.Item(1L,null,null,null)))));
        verify(diary,never()).save(any());
    }
}
