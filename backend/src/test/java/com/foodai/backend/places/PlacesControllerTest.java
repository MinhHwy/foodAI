package com.foodai.backend.places;

import com.foodai.backend.auth.CurrentUser;
import org.junit.jupiter.api.Test;
import org.springframework.core.MethodParameter;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.support.*;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

class PlacesControllerTest {
    @Test void validatesPostConsentAndHidesRejectedCoordinates() throws Exception {
        PlacesService service=mock(PlacesService.class);
        var mvc=MockMvcBuilders.standaloneSetup(new PlacesController(service)).setControllerAdvice(new PlacesAdvice())
                .setCustomArgumentResolvers(new HandlerMethodArgumentResolver() {
                    public boolean supportsParameter(MethodParameter p){return p.getParameterType()==CurrentUser.class;}
                    public Object resolveArgument(MethodParameter p,ModelAndViewContainer c,NativeWebRequest r,WebDataBinderFactory b){return new CurrentUser(1L,"qa@example.invalid","QA","USER",0);}
                }).build();
        String body="{\"latitude\":999,\"longitude\":106,\"radiusMeters\":1500,\"mode\":\"grocery\",\"category\":\"all\",\"consent\":false}";
        mvc.perform(post("/api/v1/places/nearby").contentType("application/json").content(body))
            .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_SEARCH"))
            .andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("999"))));
        verifyNoInteractions(service);
        when(service.search(anyLong(),any())).thenReturn(new PlacesController.Result(java.util.List.of(),"Geoapify / OpenStreetMap","STRAIGHT_LINE",20));
        mvc.perform(post("/api/v1/places/nearby").contentType("application/json").content(body.replace("999","10").replace("false","true")))
            .andExpect(status().isOk()).andExpect(header().string("Cache-Control","no-store"))
            .andExpect(jsonPath("$.places").isEmpty());
    }
    @Test void unauthenticatedControllerCallCannotReachProvider() {
        PlacesService service=mock(PlacesService.class);
        org.junit.jupiter.api.Assertions.assertThrows(PlacesFailure.class,()->new PlacesController(service).nearby(null,null));
        verifyNoInteractions(service);
    }
}
