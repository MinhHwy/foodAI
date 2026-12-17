package com.foodai.backend.discovery;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.foodai.backend.auth.CurrentUser;
import com.foodai.backend.common.error.ApiExceptionHandler;
import com.foodai.backend.discovery.poi.PoiSearchService;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.core.MethodParameter;
import tools.jackson.databind.ObjectMapper;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.ModelAndViewContainer;

class DiscoveryControllerTest {

    private static MockMvc buildMvc(DiscoveryService service, CurrentUser principal) {
        PoiSearchService poiSearchService = mock(PoiSearchService.class);
        return MockMvcBuilders.standaloneSetup(
                        new DiscoveryController(service, poiSearchService, new ObjectMapper()))
                .setControllerAdvice(new ApiExceptionHandler())
                .setCustomArgumentResolvers(new HandlerMethodArgumentResolver() {
                    @Override
                    public boolean supportsParameter(MethodParameter parameter) {
                        return parameter.getParameterType().equals(CurrentUser.class);
                    }

                    @Override
                    public Object resolveArgument(MethodParameter parameter, ModelAndViewContainer mavContainer,
                            NativeWebRequest webRequest, WebDataBinderFactory binderFactory) {
                        return principal;
                    }
                })
                .build();
    }

    @Test
    void feedReturns200ForAuthenticatedUser() throws Exception {
        DiscoveryService service = mock(DiscoveryService.class);
        when(service.getFeed(eq(42L), any(), any(), any(), any(), any(), any(), anyInt(), anyInt()))
                .thenReturn(new DiscoveryContract.FeedResponse(
                        List.of(),
                        new DiscoveryContract.AllergyContext(false, List.of(), null),
                        0, 20, 0, 0
                ));

        MockMvc mvc = buildMvc(service, new CurrentUser(42L, "user@foodai.test", "User", "USER", 1));
        mvc.perform(get("/api/v1/discovery/feed"))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.page").value(0));
    }

    @Test
    void gachaRejectsUnauthenticatedUserWith401() throws Exception {
        DiscoveryService service = mock(DiscoveryService.class);
        MockMvc mvc = buildMvc(service, null);

        mvc.perform(post("/api/v1/discovery/gacha")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void gachaReturnsPickedResponseForAuthenticatedUser() throws Exception {
        DiscoveryService service = mock(DiscoveryService.class);
        DiscoveryContract.DiscoveryDish dish = new DiscoveryContract.DiscoveryDish(
                "recipe:1", 39L, 1L, "Phở bò", null, "PLACEHOLDER_FALLBACK",
                List.of("BREAKFAST", "LUNCH"), "NOODLE_SOUP",
                DiscoveryContract.IngredientCoverageStatus.COMPLETE,
                true, true, "DN_PILOT",
                new DiscoveryContract.CostData("UNKNOWN", null, null, "VND"),
                new DiscoveryContract.DishSearchMeta("Phở bò", List.of("phở bò"),
                        DiscoveryContract.DiscoveryIntent.EXACT_POPULAR_DISH, "https://www.google.com/maps/search/?api=1&query=pho")
        );
        when(service.spinGacha(eq(42L), any()))
                .thenReturn(new DiscoveryContract.GachaResponse(
                        DiscoveryContract.GachaStatus.PICKED, 5, 4, dish,
                        new DiscoveryContract.AllergyContext(false, List.of(), null)));

        MockMvc mvc = buildMvc(service, new CurrentUser(42L, "user@foodai.test", "User", "USER", 1));
        mvc.perform(post("/api/v1/discovery/gacha")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"mealType\":\"LUNCH\",\"mode\":\"ALL\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PICKED"))
                .andExpect(jsonPath("$.dish.dishKey").value("recipe:1"));
    }
}
