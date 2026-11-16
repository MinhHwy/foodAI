package com.foodai.backend;

import com.foodai.backend.controller.*;
import com.foodai.backend.dto.response.*;
import com.foodai.backend.entity.*;
import com.foodai.backend.exception.*;
import com.foodai.backend.service.*;
import java.time.*;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

/** HTTP/DTO/advice integration only, no Spring context, DataSource or live DB. */
class MvpHttpContractTest {
    @Test void recognitionConfirmDiaryAndReloadContracts() throws Exception {
        var recognition=mock(RecognitionService.class);
        var diary=mock(FoodDiaryService.class);
        var current=mock(CurrentFoodUser.class);var user=new User(7L);
        when(current.require(any())).thenReturn(user);
        var session=new RecognitionResponse(12L,RecognitionSession.Status.COMPLETED,
            "https://res.cloudinary.com/test.png","foodai-yolov8-v1",List.of());
        when(recognition.create(any(),eq(user))).thenReturn(session);
        when(recognition.confirm(eq(12L),eq(34L),any(),eq(user))).thenReturn(session);
        var meal=new DiaryResponse.Meal(56L,MealType.LUNCH,LocalDateTime.of(2026,11,10,5,0),
            LocalDate.of(2026,11,10),DiaryMeal.SourceType.RECOGNITION,null,null,List.of(),null);
        when(diary.create(eq(user),any())).thenReturn(meal);
        when(diary.history(eq(user),any(),any())).thenReturn(new DiaryResponse.History(
            LocalDate.of(2026,11,10),LocalDate.of(2026,11,10),null,List.of(meal),null));
        var mvc=MockMvcBuilders.standaloneSetup(new RecognitionController(recognition,current),
            new FoodDiaryController(diary,current)).setControllerAdvice(new FoodApiExceptionHandler()).build();
        mvc.perform(post("/api/v1/recognitions/sessions").contentType("application/json")
            .content("{\"imageUrl\":\"https://res.cloudinary.com/test.png\"}"))
            .andExpect(status().isCreated()).andExpect(jsonPath("$.data.sessionId").value(12));
        mvc.perform(patch("/api/v1/recognitions/12/items/34/review").contentType("application/json")
            .content("{\"status\":\"CONFIRMED\",\"foodId\":39}"))
            .andExpect(status().isOk());
        mvc.perform(post("/api/v1/diary/meals").contentType("application/json")
            .content("{\"mealType\":\"LUNCH\",\"eatenAt\":\"2026-11-10T12:00:00+07:00\",\"items\":[{\"recognitionItemId\":34}]}"))
            .andExpect(status().isCreated()).andExpect(jsonPath("$.data.id").value(56));
        mvc.perform(get("/api/v1/diary/daily").param("date","2026-11-10"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.data.meals[0].id").value(56));
        when(diary.create(eq(user),any())).thenThrow(new FoodApiException(HttpStatus.CONFLICT,"Already logged"));
        mvc.perform(post("/api/v1/diary/meals").contentType("application/json")
            .content("{\"mealType\":\"LUNCH\",\"eatenAt\":\"2026-11-10T12:00:00+07:00\",\"items\":[{\"recognitionItemId\":34}]}"))
            .andExpect(status().isConflict()).andExpect(jsonPath("$.success").value(false));
    }
}
