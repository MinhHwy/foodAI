package com.foodai.backend.recommendation;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;
import static org.junit.jupiter.api.Assertions.*;

class CookHomeContractTest {
    final ObjectMapper json=new ObjectMapper();
    final String base="{\"budgetVnd\":150000,\"people\":2,\"mealCount\":1,\"region\":\"QA_ONLY\"}";
    @Test void defaultsAndStrictTypes() {
        var request=CookHomeContract.parse(json.readTree(base));
        assertEquals("CONSUMPTION",request.budgetBasis());assertEquals(0,request.reserveRate().signum());assertFalse(request.recalculation());
        for(String bad:new String[]{base.replace("150000","\"150000\""),base.replace("\"people\":2","\"people\":2.5"),
                base.replace("\"people\":2","\"people\":21"),base.replace("QA_ONLY"," "),base.replace("}",",\"reserveRate\":10}"),
                base.replace("}",",\"typo\":1}"),base.replace("}",",\"selection\":null}")})
            assertThrows(IllegalArgumentException.class,()->CookHomeContract.parse(json.readTree(bad)));
    }
    @Test void duplicatePantryAndSelectionRejected() {
        String pantry="{\"ingredientId\":42,\"quantity\":50,\"unit\":\"G\"}";
        assertThrows(IllegalArgumentException.class,()->CookHomeContract.parse(json.readTree(base.replace("}",",\"pantry\":["+pantry+","+pantry+"]}"))));
        String selected=base.replace("}",",\"selection\":[{\"mealNumber\":1,\"recipeIds\":[7]}]}");
        assertTrue(CookHomeContract.parse(json.readTree(selected)).recalculation());
        assertThrows(IllegalArgumentException.class,()->CookHomeContract.parse(json.readTree(selected.replace("[7]","[7,7]"))));
    }
}
