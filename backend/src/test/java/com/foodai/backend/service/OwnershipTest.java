package com.foodai.backend.service;

import com.foodai.backend.entity.User;
import com.foodai.backend.entity.RecognitionItem;
import com.foodai.backend.entity.RecognitionSession;
import com.foodai.backend.dto.request.ConfirmRecognitionItemRequest;
import java.math.BigDecimal;
import java.util.List;
import com.foodai.backend.exception.FoodApiException;
import com.foodai.backend.repository.*;
import com.foodai.backend.auth.CurrentUser;
import java.security.Principal;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class OwnershipTest {
    @Test
    void reviewKeepsOwnerAndBoxes() {
        var sessions = mock(RecognitionSessionRepository.class);
        var items = mock(RecognitionItemRepository.class);
        var service = new RecognitionService(sessions, items, mock(RecognitionFeedbackRepository.class),
                mock(FoodRepository.class), new NutritionCalculator());
        var session = mock(RecognitionSession.class);
        when(session.getId()).thenReturn(100L);
        when(session.getStatus()).thenReturn(RecognitionSession.Status.COMPLETED);
        when(sessions.findByIdAndUserId(100L, 7L)).thenReturn(Optional.of(session));
        var item = new RecognitionItem();
        item.setSession(session);
        item.setItemStatus(RecognitionItem.ItemStatus.PREDICTED);
        item.setBboxX(new BigDecimal("0.25"));
        item.setBboxY(new BigDecimal("0.4"));
        item.setBboxWidth(new BigDecimal("0.3"));
        item.setBboxHeight(new BigDecimal("0.6"));
        when(items.findBySessionIdOrderByIdAsc(100L)).thenReturn(List.of(item, new RecognitionItem()));
        when(items.findLockedById(41L)).thenReturn(Optional.of(item));
        var owner = new User(7L);
        var before = service.get(100L, owner).items();
        assertEquals(item.getBboxX(), before.getFirst().bboxX());
        assertEquals(item.getBboxY(), before.getFirst().bboxY());
        assertNull(before.getLast().bboxX());
        var reject = new ConfirmRecognitionItemRequest(RecognitionItem.ItemStatus.REJECTED, null, null, null, null);
        assertEquals(HttpStatus.NOT_FOUND, assertThrows(FoodApiException.class,
                () -> service.confirm(100L, 41L, reject, new User(8L))).getStatus());
        verify(items, never()).findLockedById(any());
        var after = service.confirm(100L, 41L, reject, owner).items();
        assertEquals(item.getBboxWidth(), after.getFirst().bboxWidth());
        assertEquals(item.getBboxHeight(), after.getFirst().bboxHeight());
        assertEquals(before.getLast(), after.getLast());
        assertEquals(HttpStatus.CONFLICT, assertThrows(FoodApiException.class,
                () -> service.confirm(100L, 41L, reject, owner)).getStatus());
    }

    @Test
    void rejectsAnonymousRequests() {
        CurrentFoodUser resolver = new CurrentFoodUser(mock(UserRepository.class));
        FoodApiException ex = assertThrows(FoodApiException.class, () -> resolver.require(null));
        assertEquals(HttpStatus.UNAUTHORIZED, ex.getStatus());
    }

    @Test
    void resolvesOnlyActiveKnownUserByVerifiedPrincipalEmail() {
        UserRepository users = mock(UserRepository.class);
        User active = new User(7L);
        active.setEmail("user@example.com");
        when(users.findByEmail("user@example.com")).thenReturn(Optional.of(active));
        assertEquals(7L, new CurrentFoodUser(users).require((Principal) () -> "user@example.com").getId());
    }

    @Test
    void jwtPrincipalNameResolvesTheSameActiveUserForDiaryAndRecognition() {
        UserRepository users = mock(UserRepository.class);
        User active = new User(7L);
        active.setEmail("user@example.com");
        CurrentUser jwtPrincipal = new CurrentUser(7L, "user@example.com", "Food User", "USER", 0);
        UsernamePasswordAuthenticationToken authentication = new UsernamePasswordAuthenticationToken(
                jwtPrincipal, null, jwtPrincipal.authorities());
        when(users.findByEmail("user@example.com")).thenReturn(Optional.of(active));

        assertEquals("user@example.com", authentication.getName());
        assertSame(active, new CurrentFoodUser(users).require(authentication));
    }

    @Test
    void recognitionSessionMustBelongToUser() {
        RecognitionSessionRepository sessions = mock(RecognitionSessionRepository.class);
        RecognitionService service = new RecognitionService(sessions,
                mock(RecognitionItemRepository.class), mock(RecognitionFeedbackRepository.class),
                mock(FoodRepository.class), new NutritionCalculator());
        FoodApiException ex = assertThrows(FoodApiException.class,
                () -> service.get(100L, new User(7L)));
        assertEquals(HttpStatus.NOT_FOUND, ex.getStatus());
        verify(sessions).findByIdAndUserId(100L, 7L);
    }

    @Test
    void diaryMustBelongToUser() {
        DiaryMealRepository meals = mock(DiaryMealRepository.class);
        FoodDiaryService service = new FoodDiaryService(meals,
                mock(DiaryItemRepository.class), mock(FoodRepository.class),
                mock(RecognitionItemRepository.class), mock(UserSettingsRepository.class),
                new NutritionCalculator());
        FoodApiException ex = assertThrows(FoodApiException.class,
                () -> service.get(new User(7L), 101L));
        assertEquals(HttpStatus.NOT_FOUND, ex.getStatus());
        verify(meals).findByIdAndUserId(101L, 7L);
    }
}
