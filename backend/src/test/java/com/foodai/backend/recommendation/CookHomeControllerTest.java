package com.foodai.backend.recommendation;

import com.foodai.backend.auth.CurrentUser;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.method.support.*;
import org.springframework.core.MethodParameter;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.web.context.request.NativeWebRequest;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class CookHomeControllerTest {
    @Test void authenticatedUnavailableAndStrictValidationAreScopedAndNoStore() throws Exception {
        ObjectProvider<CookHomeService> provider=mock(ObjectProvider.class);
        var mvc=MockMvcBuilders.standaloneSetup(new CookHomeController(provider)).setControllerAdvice(new CookHomeAdvice())
            .setCustomArgumentResolvers(new HandlerMethodArgumentResolver(){
                public boolean supportsParameter(MethodParameter p){return p.getParameterType()==CurrentUser.class;}
                public Object resolveArgument(MethodParameter p,ModelAndViewContainer c,NativeWebRequest r,WebDataBinderFactory b){return new CurrentUser(1L,"qa@example.invalid","QA","USER",0);}
            }).build();
        String request="{\"budgetVnd\":1000,\"people\":2,\"mealCount\":1,\"region\":\"QA_ONLY\"}";
        mvc.perform(post("/api/v1/recommendations/cook-home/menus").contentType("application/json").content(request))
            .andExpect(status().isServiceUnavailable()).andExpect(header().string("Cache-Control","no-store"))
            .andExpect(jsonPath("$.code").value("RECOMMENDATIONS_NOT_CONFIGURED"));
        mvc.perform(post("/api/v1/recommendations/cook-home/menus").contentType("application/json").content(request.replace("}",",\"reserveRate\":10}")))
            .andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").value("INVALID_RECOMMENDATION_REQUEST"));
        CookHomeService fixture=new CookHomeServiceTest().service(CookHomeCostCalculator.Verification.ESTIMATED,new java.math.BigDecimal("100"));
        when(provider.getIfAvailable()).thenReturn(fixture);
        String body=mvc.perform(post("/api/v1/recommendations/cook-home/menus").contentType("application/json")
                .content(request.replace("}",",\"allowUnverifiedCost\":true}")))
            .andExpect(status().isOk()).andExpect(header().string("Cache-Control","no-store"))
            .andExpect(jsonPath("$.contractVersion").value("COOK_HOME_V1"))
            .andExpect(jsonPath("$.totals.consumption.base.reference").value(72))
            .andExpect(jsonPath("$.shopping[0].purchaseQuantity").value(200)).andReturn().getResponse().getContentAsString();
        String capture=System.getProperty("cook.home.captureFixture");
        if(capture!=null){
            java.nio.file.Path target=java.nio.file.Path.of(capture).toAbsolutePath().normalize();
            org.junit.jupiter.api.Assertions.assertTrue(target.startsWith(java.nio.file.Path.of("src/test/resources").toAbsolutePath().normalize()));
            java.nio.file.Files.writeString(target,body,java.nio.charset.StandardCharsets.UTF_8);
        }else{
            try(var input=getClass().getResourceAsStream("/cook-home-contract-fixtures.json")){
                org.junit.jupiter.api.Assertions.assertNotNull(input);
                var mapper=new tools.jackson.databind.ObjectMapper();
                org.junit.jupiter.api.Assertions.assertEquals(mapper.readTree(input.readAllBytes()),mapper.readTree(body));
            }
        }
    }
    @Test void noPrincipalIsUnauthorizedWithoutCatalogAccess() throws Exception {
        ObjectProvider<CookHomeService> provider=mock(ObjectProvider.class);
        var mvc=MockMvcBuilders.standaloneSetup(new CookHomeController(provider)).setControllerAdvice(new CookHomeAdvice())
            .setCustomArgumentResolvers(new HandlerMethodArgumentResolver(){
                public boolean supportsParameter(MethodParameter p){return p.getParameterType()==CurrentUser.class;}
                public Object resolveArgument(MethodParameter p,ModelAndViewContainer c,NativeWebRequest r,WebDataBinderFactory b){return null;}
            }).build();
        mvc.perform(post("/api/v1/recommendations/cook-home/menus").contentType("application/json").content("{}"))
            .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
        verifyNoInteractions(provider);
    }
}
