package com.foodai.backend.datafoundation;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.*;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.dao.DuplicateKeyException;
import java.time.Instant;
import java.math.BigDecimal;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;
import static com.foodai.backend.datafoundation.DataModel.*;

/** Explicit staging-only synthetic records; entire test transaction is rolled back. */
@EnabledIfEnvironmentVariable(named="DATA02_STAGING_TEST",matches="true")
class Data02StagingIntegrationTest {
    @Test void schemaImportsDuplicatesAndForeignKeysWithRollback() throws Exception {
        String url=System.getenv("DATA02_TEST_DB_URL");
        assertEquals("jdbc:mysql://127.0.0.1:3306/foodai_staging?useUnicode=true&characterEncoding=UTF-8&serverTimezone=UTC",url);
        var source=new DriverManagerDataSource(url,System.getenv("DATA02_TEST_DB_USER"),System.getenv("DATA02_TEST_DB_PASSWORD"));
        try (var connection=source.getConnection()) { DataRepository.guard(connection); }
        var jdbc=new JdbcTemplate(source); var repo=new DataRepository(jdbc);
        var transaction=new TransactionTemplate(new DataSourceTransactionManager(source));
        long before=jdbc.queryForObject("SELECT COUNT(*) FROM ingredients",Long.class);
        transaction.execute(status -> {
            var now=Instant.now();String key="QA_ONLY_"+java.util.UUID.randomUUID();
            var provenance=new Provenance("SYNTHETIC_TEST_ONLY",key,"https://example.invalid/qa-only","TEST_ONLY_NOT_PRODUCTION",true,null,now);
            var ingredient=new Ingredient(key,"QA synthetic ingredient",FoodState.RAW,provenance);
            long id=repo.importIngredient(ingredient);
            assertThrows(DuplicateKeyException.class,()->repo.importIngredient(ingredient));
            long recipe=repo.importRecipe(new Recipe(key,null,"QA only recipe",new BigDecimal("2"),
                    List.of(new RecipeLine(key,new BigDecimal("100"),Unit.G)),List.of("QA fixture only; not a cooking instruction"),provenance));
            assertEquals("DRAFT",jdbc.queryForObject("SELECT status FROM recipes WHERE id=?",String.class,recipe));
            assertEquals(1,jdbc.queryForObject("SELECT COUNT(*) FROM recipe_steps WHERE recipe_id=?",Integer.class,recipe));
            repo.importNutrition(id,new Nutrition(BigDecimal.ZERO,null,null,null,FoodState.RAW,"TEST_ONLY",provenance));
            repo.importPrice(id,new Price(BigDecimal.ONE,BigDecimal.ONE,Unit.KG,"VND","QA_ONLY",now,provenance));
            assertNull(jdbc.queryForObject("SELECT protein_g FROM nutrition_references WHERE ingredient_id=?",BigDecimal.class,id));
            var constraint=assertThrows(org.springframework.jdbc.UncategorizedSQLException.class,()->jdbc.update("INSERT INTO recipe_steps(recipe_id,step_number,instruction) VALUES(?,?,?)",recipe,0,"QA"));
            assertEquals(3819,constraint.getSQLException().getErrorCode());
            status.setRollbackOnly(); return null;
        });
        assertEquals(before,jdbc.queryForObject("SELECT COUNT(*) FROM ingredients",Long.class));
    }
}
