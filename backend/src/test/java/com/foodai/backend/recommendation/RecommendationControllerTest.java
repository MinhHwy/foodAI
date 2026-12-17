package com.foodai.backend.recommendation;

import com.foodai.backend.auth.CurrentUser;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.core.MethodParameter;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.support.*;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.mockito.Mockito.*;
import static org.junit.jupiter.api.Assertions.*;

class RecommendationControllerTest {
    @Test @SuppressWarnings("unchecked") void fc01ReadOnlyEndpointsValidateAndRejectContextDrift()throws Exception{
        try(var factory=jakarta.validation.Validation.buildDefaultValidatorFactory()){
            var f=new ChainPricingServiceTest.Fake();var chains=new ChainPricingService(f,ChainPricingServiceTest.registry(),ChainPricingServiceTest.CLOCK,true);
            var engine=new RecommendationEngine(ChainPricingServiceTest.CLOCK,java.time.Duration.ofDays(7),factory.getValidator());
            ObjectProvider<RecommendationService> provider=mock(ObjectProvider.class);when(provider.getIfAvailable()).thenReturn(new RecommendationService(f,engine,factory.getValidator(),true,chains));
            var mvc=MockMvcBuilders.standaloneSetup(new RecommendationController(provider)).setControllerAdvice(new RecommendationAdvice())
                .setCustomArgumentResolvers(new HandlerMethodArgumentResolver(){
                    public boolean supportsParameter(MethodParameter p){return p.getParameterType()==CurrentUser.class;}
                    public Object resolveArgument(MethodParameter p,ModelAndViewContainer c,NativeWebRequest r,WebDataBinderFactory b){return new CurrentUser(1L,"qa@example.invalid","QA","USER",0);}
                }).build();
            mvc.perform(get("/api/v1/recommendations/chains").param("region","DN_PILOT").param("priceChannel","RETAIL"))
                .andExpect(status().isOk()).andExpect(header().string("Cache-Control","no-store")).andExpect(jsonPath("$.pricingVersion").value("FC01_CHAIN_V1"));
            mvc.perform(get("/api/v1/recommendations/chains").param("region","DN_PILOT").param("priceChannel","RETAIL").param("extra","x")).andExpect(status().isBadRequest());
            String request=new tools.jackson.databind.ObjectMapper().writeValueAsString(ChainPricingServiceTest.request(f));
            // recipeIds() is an internal helper, not a wire field.
            var node=(tools.jackson.databind.node.ObjectNode)new tools.jackson.databind.ObjectMapper().readTree(request);node.remove("recipeIds");request=node.toString();
            mvc.perform(post("/api/v1/recommendations/menus/compare-chains").contentType("application/json").content(request))
                .andExpect(status().isOk()).andExpect(jsonPath("$.comparison.cheapestChainId").value("qa-a"));
            node.put("menuContextHash","0".repeat(64));mvc.perform(post("/api/v1/recommendations/menus/compare-chains").contentType("application/json").content(node.toString()))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("MENU_CONTEXT_CHANGED"));
            for(String bad:java.util.List.of("{","{}"," ".repeat(65537),request.replace("\"people\":2","\"people\":2,\"people\":2"),request.replace("\"people\":2","\"people\":\"2\""))){
                mvc.perform(post("/api/v1/recommendations/menus/compare-chains").contentType("application/json").content(bad)).andExpect(status().isBadRequest());
            }
            String legacy="{\"budgetVnd\":10000,\"people\":2,\"mealCount\":1,\"chainId\":null}";
            mvc.perform(post("/api/v1/recommendations/menus").contentType("application/json").content(legacy)).andExpect(status().isBadRequest());
        }
    }
    @Test @SuppressWarnings("unchecked") void rec04NegotiatesTypedPricingWithoutChangingLegacyWireFields() throws Exception {
        try(var factory=jakarta.validation.Validation.buildDefaultValidatorFactory()) {
            ObjectProvider<RecommendationService> provider=mock(ObjectProvider.class);
            var engine=new RecommendationEngine(java.time.Clock.fixed(RecommendationEngineTest.NOW,java.time.ZoneOffset.UTC),java.time.Duration.ofDays(7),factory.getValidator());
            var catalog=new RecommendationCatalog(){public RecommendationContract.Catalog load(String region){return new RecommendationContract.Catalog(java.util.List.of(RecommendationEngineTest.candidate(1,null,true,true)),false);}};
            when(provider.getIfAvailable()).thenReturn(new RecommendationService(catalog,engine,factory.getValidator(),true));
            var mvc=MockMvcBuilders.standaloneSetup(new RecommendationController(provider)).setControllerAdvice(new RecommendationAdvice())
                .setCustomArgumentResolvers(new HandlerMethodArgumentResolver(){
                    public boolean supportsParameter(MethodParameter p){return p.getParameterType()==CurrentUser.class;}
                    public Object resolveArgument(MethodParameter p,ModelAndViewContainer c,NativeWebRequest r,WebDataBinderFactory b){return new CurrentUser(1L,"qa@example.invalid","QA","USER",0);}
                }).build();
            String legacy="{\"budgetVnd\":10000,\"people\":2,\"mealCount\":1,\"region\":\"QA_REGION\"}";
            mvc.perform(post("/api/v1/recommendations/menus").contentType("application/json").content(legacy))
                .andExpect(status().isOk()).andExpect(jsonPath("$.pricingVersion").doesNotExist()).andExpect(jsonPath("$.pricing").doesNotExist())
                .andExpect(jsonPath("$.meals[0].dishes[0].pricing").doesNotExist());
            String aware=legacy.substring(0,legacy.length()-1)+",\"pricingMode\":\"PRICE_AWARE_V1\"}";
            mvc.perform(post("/api/v1/recommendations/menus").contentType("application/json").content(aware))
                .andExpect(status().isOk()).andExpect(jsonPath("$.pricingVersion").value("REC04_V1"))
                .andExpect(jsonPath("$.pricing.quality").value("ESTIMATED")).andExpect(jsonPath("$.pricing.menuCost.raw").doesNotExist())
                .andExpect(jsonPath("$.pricing.shoppingScopes.length()").value(2)).andExpect(jsonPath("$.pricing.budgetAssessment.guaranteed").value(false));
            mvc.perform(post("/api/v1/recommendations/menus").contentType("application/json").content(aware.replace("PRICE_AWARE_V1","BAD_MODE")))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_RECOMMENDATION_REQUEST"));
        }
    }
    @Test @SuppressWarnings("unchecked") void authenticationAndDisabledModuleAreExplicit() {
        ObjectProvider<RecommendationService> provider=mock(ObjectProvider.class);
        var controller=new RecommendationController(provider);
        assertEquals(401,assertThrows(RecommendationController.Failure.class,()->controller.menus(null,null)).status);
        verifyNoInteractions(provider);
        assertEquals(503,assertThrows(RecommendationController.Failure.class,()->controller.menus(new CurrentUser(1L,"qa@example.invalid","QA","USER",0),null)).status);
    }
    @Test @SuppressWarnings("unchecked") void invalidRequestCannotLoadCatalogAndEmptyCatalogIsHttp200() throws Exception {
        ObjectProvider<RecommendationService> provider=mock(ObjectProvider.class);var service=mock(RecommendationService.class);
        when(provider.getIfAvailable()).thenReturn(service);
        var mvc=MockMvcBuilders.standaloneSetup(new RecommendationController(provider)).setControllerAdvice(new RecommendationAdvice())
            .setCustomArgumentResolvers(new HandlerMethodArgumentResolver() {
                public boolean supportsParameter(MethodParameter p) { return p.getParameterType()==CurrentUser.class; }
                public Object resolveArgument(MethodParameter p,ModelAndViewContainer c,NativeWebRequest r,WebDataBinderFactory b) { return new CurrentUser(1L,"qa@example.invalid","QA","USER",0); }
            }).build();
        mvc.perform(post("/api/v1/recommendations/menus").contentType("application/json").content("{\"budgetVnd\":0,\"people\":2,\"mealCount\":1}"))
            .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_RECOMMENDATION_REQUEST"));
        verifyNoInteractions(service);
        try(var factory=jakarta.validation.Validation.buildDefaultValidatorFactory()) {
        when(service.recommend(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.eq(1L))).thenReturn(new RecommendationEngine(java.time.Clock.fixed(RecommendationEngineTest.NOW,java.time.ZoneOffset.UTC),java.time.Duration.ofDays(7),factory.getValidator())
            .recommend(RecommendationEngineTest.request("10000",2,1,1,false),new RecommendationContract.Catalog(java.util.List.of(),false)));
        }
        mvc.perform(post("/api/v1/recommendations/menus").contentType("application/json").content("{\"budgetVnd\":10000,\"people\":2,\"mealCount\":1}"))
            .andExpect(status().isOk()).andExpect(header().string("Cache-Control","no-store"))
            .andExpect(jsonPath("$.status").value("NO_ELIGIBLE_RECIPES")).andExpect(jsonPath("$.meals").isEmpty());
    }
}
