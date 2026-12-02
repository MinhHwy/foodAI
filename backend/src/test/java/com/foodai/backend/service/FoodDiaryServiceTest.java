package com.foodai.backend.service;

import com.foodai.backend.dto.request.CreateDiaryMealRequest;
import com.foodai.backend.dto.response.DiaryResponse;
import com.foodai.backend.entity.DiaryItem;
import com.foodai.backend.entity.DiaryMeal;
import com.foodai.backend.entity.Food;
import com.foodai.backend.entity.MealType;
import com.foodai.backend.entity.User;
import com.foodai.backend.repository.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class FoodDiaryServiceTest {
    @Test void deletesOnlyRequestedItemAndPreservesPartialNutrition() {
        var meals=mock(DiaryMealRepository.class);var items=mock(DiaryItemRepository.class);
        var meal=new DiaryMeal();meal.setUser(new User(7L));meal.setMealType(MealType.LUNCH);ReflectionTestUtils.setField(meal,"id",12L);
        var deleted=new DiaryItem();ReflectionTestUtils.setField(deleted,"id",34L);
        var known=new DiaryItem();known.setCaloriesKcal(new BigDecimal("10"));known.setProteinG(BigDecimal.ONE);
        known.setCarbsG(new BigDecimal("2"));known.setFatG(new BigDecimal("3"));
        var unknown=new DiaryItem();
        when(meals.findOwnedForUpdate(12L,7L)).thenReturn(Optional.of(meal));
        when(items.findByIdAndMealId(34L,12L)).thenReturn(Optional.of(deleted));
        when(items.findByMealIdOrderByIdAsc(12L)).thenReturn(List.of(known,unknown));
        var service=new FoodDiaryService(meals,items,mock(FoodRepository.class),mock(RecognitionItemRepository.class),mock(UserSettingsRepository.class),new NutritionCalculator());
        var result=service.deleteItem(new User(7L),12L,34L);
        assertFalse(result.mealDeleted());assertEquals(DiaryResponse.Completeness.PARTIAL,result.meal().nutritionSummary().status());
        assertNull(result.meal().total());assertEquals(new BigDecimal("10.00"),result.meal().nutritionSummary().knownSubtotal().caloriesKcal());
        var order=inOrder(meals,items);order.verify(meals).findOwnedForUpdate(12L,7L);order.verify(items).findByIdAndMealId(34L,12L);
        order.verify(items).delete(deleted);order.verify(items).flush();order.verify(items).findByMealIdOrderByIdAsc(12L);
        verify(meals,never()).delete(any());
    }
    @Test void deletingLastItemDeletesEmptyMealAndReturnsExplicitResult() {
        var meals=mock(DiaryMealRepository.class);var items=mock(DiaryItemRepository.class);var meal=new DiaryMeal();var deleted=new DiaryItem();
        when(meals.findOwnedForUpdate(12L,7L)).thenReturn(Optional.of(meal));when(items.findByIdAndMealId(34L,12L)).thenReturn(Optional.of(deleted));
        when(items.findByMealIdOrderByIdAsc(12L)).thenReturn(List.of());
        var service=new FoodDiaryService(meals,items,mock(FoodRepository.class),mock(RecognitionItemRepository.class),mock(UserSettingsRepository.class),new NutritionCalculator());
        var result=service.deleteItem(new User(7L),12L,34L);
        assertTrue(result.mealDeleted());assertNull(result.meal());assertEquals(12L,result.mealId());assertEquals(34L,result.itemId());
        verify(meals).delete(meal);verify(meals).flush();
    }
    @Test void foreignMealOrWrongItemCannotBeDeleted() {
        var meals=mock(DiaryMealRepository.class);var items=mock(DiaryItemRepository.class);
        var service=new FoodDiaryService(meals,items,mock(FoodRepository.class),mock(RecognitionItemRepository.class),mock(UserSettingsRepository.class),new NutritionCalculator());
        assertEquals(org.springframework.http.HttpStatus.NOT_FOUND,assertThrows(com.foodai.backend.exception.FoodApiException.class,
                ()->service.deleteItem(new User(7L),12L,34L)).getStatus());
        verifyNoInteractions(items);
        when(meals.findOwnedForUpdate(12L,7L)).thenReturn(Optional.of(new DiaryMeal()));
        assertThrows(com.foodai.backend.exception.FoodApiException.class,()->service.deleteItem(new User(7L),12L,34L));
        verify(items,never()).delete(any());
    }
    @Test void itemFlushFailureNeverReturnsSuccessOrDeletesParent() throws Exception {
        var meals=mock(DiaryMealRepository.class);var items=mock(DiaryItemRepository.class);
        when(meals.findOwnedForUpdate(12L,7L)).thenReturn(Optional.of(new DiaryMeal()));when(items.findByIdAndMealId(34L,12L)).thenReturn(Optional.of(new DiaryItem()));
        doThrow(new IllegalStateException("TEST_ONLY write failure")).when(items).flush();
        var service=new FoodDiaryService(meals,items,mock(FoodRepository.class),mock(RecognitionItemRepository.class),mock(UserSettingsRepository.class),new NutritionCalculator());
        assertThrows(IllegalStateException.class,()->service.deleteItem(new User(7L),12L,34L));verify(meals,never()).delete(any());
        assertNotNull(FoodDiaryService.class.getMethod("deleteItem",User.class,Long.class,Long.class).getAnnotation(org.springframework.transaction.annotation.Transactional.class));
        assertEquals(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE,
                DiaryMealRepository.class.getMethod("findOwnedForUpdate",Long.class,Long.class).getAnnotation(org.springframework.data.jpa.repository.Lock.class).value());
    }
    @Test
    void rejectsEmptyMealPatchBeforeDatabaseAccess() {
        DiaryMealRepository meals = mock(DiaryMealRepository.class);
        FoodDiaryService service = new FoodDiaryService(meals,
                mock(DiaryItemRepository.class), mock(FoodRepository.class),
                mock(RecognitionItemRepository.class), mock(UserSettingsRepository.class),
                new NutritionCalculator());
        assertThrows(com.foodai.backend.exception.FoodApiException.class,
                () -> service.updateMeal(new User(7L), 99L,
                        new com.foodai.backend.dto.request.UpdateDiaryMealRequest(null, null, null)));
        verifyNoInteractions(meals);
    }

    @Test
    void rejectsEmptyItemUpdate() {
        DiaryMealRepository meals = mock(DiaryMealRepository.class);
        DiaryItemRepository items = mock(DiaryItemRepository.class);
        User user = new User(7L);
        DiaryMeal meal = new DiaryMeal();
        meal.setUser(user);
        when(meals.findOwnedForUpdate(99L, 7L)).thenReturn(Optional.of(meal));
        FoodDiaryService service = new FoodDiaryService(meals, items, mock(FoodRepository.class),
                mock(RecognitionItemRepository.class), mock(UserSettingsRepository.class),
                new NutritionCalculator());
        assertThrows(com.foodai.backend.exception.FoodApiException.class,
                () -> service.updateItem(user, 99L, 101L,
                        new com.foodai.backend.dto.request.UpdateDiaryItemRequest(null, null, null)));
        verifyNoInteractions(items);
    }

    @Test
    void createsCorrectNutritionSnapshotAndLocalDate() {
        DiaryMealRepository meals = mock(DiaryMealRepository.class);
        DiaryItemRepository items = mock(DiaryItemRepository.class);
        FoodRepository foods = mock(FoodRepository.class);
        RecognitionItemRepository recognitionItems = mock(RecognitionItemRepository.class);
        UserSettingsRepository settings = mock(UserSettingsRepository.class);
        FoodDiaryService service = new FoodDiaryService(meals, items, foods,
                recognitionItems, settings, new NutritionCalculator());

        Food food = mock(Food.class);
        when(food.getId()).thenReturn(1L);
        when(food.getNameVi()).thenReturn("Pho ga");
        when(food.getCatalogStatus()).thenReturn(Food.CatalogStatus.PUBLISHED);
        when(food.getStandardServingLabel()).thenReturn("1 bowl");
        when(food.getStandardServingGrams()).thenReturn(new BigDecimal("500.00"));
        when(food.getNutritionStatus()).thenReturn(Food.NutritionStatus.AVAILABLE);
        when(food.getCaloriesPer100gKcal()).thenReturn(new BigDecimal("84.00"));
        when(food.getProteinPer100gG()).thenReturn(new BigDecimal("7.60"));
        when(food.getCarbsPer100gG()).thenReturn(new BigDecimal("10.40"));
        when(food.getFatPer100gG()).thenReturn(new BigDecimal("2.40"));
        when(foods.findById(1L)).thenReturn(Optional.of(food));

        when(meals.save(any(DiaryMeal.class))).thenAnswer(inv -> {
            DiaryMeal meal = inv.getArgument(0);
            ReflectionTestUtils.setField(meal, "id", 99L);
            return meal;
        });
        AtomicReference<DiaryItem> created = new AtomicReference<>();
        when(items.save(any(DiaryItem.class))).thenAnswer(inv -> {
            DiaryItem item = inv.getArgument(0);
            ReflectionTestUtils.setField(item, "id", 100L);
            created.set(item);
            return item;
        });
        when(items.findByMealIdOrderByIdAsc(99L)).thenAnswer(inv -> List.of(created.get()));

        CreateDiaryMealRequest request = new CreateDiaryMealRequest(MealType.LUNCH,
                OffsetDateTime.parse("2026-11-01T12:30:00+07:00"), "Lunch",
                List.of(new CreateDiaryMealRequest.Item(1L, null, null, new BigDecimal("150.00"))));
        DiaryResponse.Meal result = service.create(new User(7L), request);

        assertEquals(LocalDate.of(2026, 11, 1), result.localMealDate());
        assertEquals(DiaryMeal.SourceType.MANUAL, result.sourceType());
        assertEquals(new BigDecimal("126.00"), result.total().caloriesKcal());
        assertEquals(new BigDecimal("0.300"), created.get().getPortionMultiplier());
        assertEquals("Pho ga", created.get().getFoodNameSnapshot());
    }
}
