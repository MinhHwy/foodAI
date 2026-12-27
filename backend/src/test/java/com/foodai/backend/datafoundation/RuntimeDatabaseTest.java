package com.foodai.backend.datafoundation;

import com.foodai.backend.recommendation.*;
import com.foodai.backend.repository.*;
import jakarta.validation.Validator;
import java.sql.*;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.core.env.SystemEnvironmentPropertySource;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.ObjectMapper;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class RuntimeDatabaseTest {
    private static final String URL = "jdbc:mysql://foodai-example.aivencloud.com:12548/defaultdb?sslMode=REQUIRED";

    private Connection connection(String url, String database, String cipher) throws SQLException {
        var c = mock(Connection.class);
        var metadata = mock(DatabaseMetaData.class);
        when(c.getMetaData()).thenReturn(metadata);
        when(metadata.getURL()).thenReturn(url);
        var statement = mock(Statement.class);
        when(c.createStatement()).thenReturn(statement);
        var db = mock(ResultSet.class);
        var tls = mock(ResultSet.class);
        when(statement.executeQuery("SELECT DATABASE()")).thenReturn(db);
        when(statement.executeQuery("SHOW SESSION STATUS LIKE 'Ssl_cipher'")).thenReturn(tls);
        when(db.next()).thenReturn(true);
        when(db.getString(1)).thenReturn(database);
        when(tls.next()).thenReturn(true);
        when(tls.getString(2)).thenReturn(cipher);
        return c;
    }

    @Test void permitsEncryptedAivenRuntimeButNeverTheImporter() throws SQLException {
        var c = connection(URL, "defaultdb", "TLS_AES_256_GCM_SHA384");
        assertEquals("defaultdb", RuntimeDatabase.requireSchema(c));
        assertThrows(IllegalStateException.class, () -> DataRepository.guard(c));
    }

    @Test void rejectsWrongHostSchemaAndUnencryptedSessions() throws SQLException {
        for (var c : new Connection[]{
                connection(URL.replace(".com", ".com.invalid"), "defaultdb", "TLS"),
                connection(URL.replace("/defaultdb", "/foodai"), "defaultdb", "TLS"),
                connection(URL, "foodai", "TLS"),
                connection(URL, "defaultdb", "")}) {
            assertThrows(IllegalStateException.class, () -> RuntimeDatabase.requireSchema(c));
        }
    }

    @Test void renderFeaturesStartWithoutInstantiatingTheStagingWriter() {
        try (var context = new AnnotationConfigApplicationContext()) {
            context.getEnvironment().getPropertySources().addFirst(new SystemEnvironmentPropertySource(
                    "systemEnvironment", Map.of("FOODAI_DATA02_ENABLED", "true", "FOODAI_COOKHOME_ENABLED", "true",
                    "FOODAI_ADMIN_PRICEREGION", "DN_PILOT", "FOODAI_ADMIN_OPERATIONALSOURCEOFFSET", "+00:00",
                    "FOODAI_COOKHOME_CATALOGSHA256", "3a06363e4ddd720eca8cf40fca33b7a50e0671f0046da0cd72234877767e18f4")));
            org.springframework.boot.context.properties.source.ConfigurationPropertySources.attach(context.getEnvironment());
            var jdbc = mock(JdbcTemplate.class);
            context.registerBean(JdbcTemplate.class, () -> jdbc);
            context.registerBean(ObjectMapper.class, () -> new ObjectMapper());
            for (Class<?> type : new Class<?>[]{Validator.class, UserProfileRepository.class,
                    UserGoalRepository.class, DiaryMealRepository.class, DiaryItemRepository.class,
                    UserAllergyRepository.class, UserDietaryPreferenceRepository.class,
                    UserSettingsRepository.class, FoodRepository.class}) {
                context.getBeanFactory().registerSingleton(type.getSimpleName(), mock(type));
            }
            context.register(DataFoundationConfiguration.class, RecommendationConfiguration.class,
                    CookHomeConfiguration.class, DataAlgorithmPriceSource.class);
            context.refresh();
            assertNotNull(context.getBean(NextMealRecommendationService.class));
            assertEquals("COOK_HOME_ESTIMATED_V1", context.getBean(CookHomePriceCatalog.class).version());
            assertEquals("DN_PILOT", context.getBean(DataAlgorithmPriceSource.class).resolveEffectiveRegion(null));
            assertEquals("+00:00", context.getEnvironment().getProperty("foodai.admin.operational-source-offset"));
            assertFalse(context.getBeanFactory().containsSingleton("dataRepository"));
            verify(jdbc).afterPropertiesSet();
            verifyNoMoreInteractions(jdbc);
        }
    }
}
