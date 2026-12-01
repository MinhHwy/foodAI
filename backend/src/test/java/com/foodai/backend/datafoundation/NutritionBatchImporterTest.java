package com.foodai.backend.datafoundation;

import org.junit.jupiter.api.Test;
import org.mockito.MockedConstruction;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import org.springframework.jdbc.core.*;
import org.springframework.transaction.support.*;
import javax.sql.DataSource;
import java.time.*;
import java.util.*;
import java.math.BigDecimal;
import org.springframework.transaction.TransactionStatus;
import static org.mockito.ArgumentMatchers.*;

class NutritionBatchImporterTest {
    /** Stateful JDBC/transaction doubles: never contact MySQL or claim live recovery coverage. */
    static class BulkFixture {
        final JdbcTemplate jdbc=mock(JdbcTemplate.class);
        final List<Map<String,Object>> ingredients=new ArrayList<>(),nutrition=new ArrayList<>();
        final NutritionBatchImporter importer;
        final BulkNutritionPreparation.Entry entry;
        boolean failNutrition,duplicateIngredient,sharedIngredient;
        int ingredientWrites,nutritionWrites;
        @SuppressWarnings("unchecked") BulkFixture() {
            var selected=UsdaOfflineNutrition.reviewed(UsdaOfflineNutritionTest.document()).getFirst();
            var i=new DataModel.Ingredient(selected.ingredientKey(),"QA carrot",selected.nutrition().state(),selected.nutrition().provenance());
            entry=new BulkNutritionPreparation.Entry(i,selected.nutrition(),List.of("QA carrot"),"a".repeat(64));
            var tx=mock(TransactionTemplate.class);
            when(tx.execute(any())).thenAnswer(a->{
                var beforeI=copy(ingredients);var beforeN=copy(nutrition);
                try{return ((TransactionCallback<Object>)a.getArgument(0)).doInTransaction(mock(TransactionStatus.class));}
                catch(RuntimeException|Error failure){ingredients.clear();ingredients.addAll(beforeI);nutrition.clear();nutrition.addAll(beforeN);throw failure;}
            });
            importer=spy(new NutritionBatchImporter(jdbc,tx,CLOCK));
            doNothing().when(importer).bulkGuard(any());
            doAnswer(a->copy(ingredients)).when(importer).ingredientsProjection();
            doAnswer(a->copy(nutrition)).when(importer).projection();
            doReturn("d".repeat(64)).when(importer).dependencies();doReturn("e".repeat(64)).when(importer).recipesProjection();
            when(jdbc.queryForList(anyString(),anyString())).thenAnswer(a->copy(ingredients.stream().filter(r->r.get("ingredient_key").equals(a.getArgument(1))).toList()));
            when(jdbc.queryForList(anyString(),anyLong())).thenAnswer(a->copy(nutrition.stream().filter(r->r.get("ingredient_id").equals(a.getArgument(1))).toList()));
            when(jdbc.queryForMap(anyString(),anyLong())).thenAnswer(a->{
                List<Map<String,Object>> table=a.<String>getArgument(0).contains("nutrition_references")?nutrition:ingredients;
                return new HashMap<>(table.stream().filter(r->r.get("id").equals(a.getArgument(1))).findFirst().orElseThrow());
            });
            when(jdbc.queryForObject(anyString(),eq(Integer.class),anyLong(),anyLong(),anyLong())).thenAnswer(a->sharedIngredient?1:0);
            when(jdbc.update(startsWith("DELETE FROM nutrition_references"),anyLong(),anyLong())).thenAnswer(a->nutrition.removeIf(r->r.get("id").equals(a.getArgument(1)))?1:0);
            when(jdbc.update(startsWith("DELETE FROM ingredients"),anyLong())).thenAnswer(a->ingredients.removeIf(r->r.get("id").equals(a.getArgument(1)))?1:0);
        }
        static List<Map<String,Object>> copy(List<Map<String,Object>> rows){return rows.stream().map(r->(Map<String,Object>)new HashMap<>(r)).toList();}
        Map<String,Object> source(DataModel.Provenance p) {
            var row=new HashMap<String,Object>();row.put("source_name",p.source());row.put("source_record_id",p.externalId());row.put("source_url",p.sourceUrl());row.put("license_code",p.license());row.put("permission_verified",true);row.put("source_updated_at",p.updatedAt());row.put("retrieved_at",p.retrievedAt());return row;
        }
        MockedConstruction<DataRepository> writers() {
            return mockConstruction(DataRepository.class,(writer,context)->{
                when(writer.importIngredient(any())).thenAnswer(a->{
                    ingredientWrites++;if(duplicateIngredient)throw new org.springframework.dao.DuplicateKeyException("QA concurrent unique key");
                    var row=source(entry.ingredient().provenance());row.putAll(Map.of("id",100L,"ingredient_key",entry.ingredient().key(),"name_vi",entry.ingredient().name(),"food_state",entry.ingredient().state().name()));ingredients.add(row);return 100L;
                });
                when(writer.importNutrition(anyLong(),any())).thenAnswer(a->{
                    nutritionWrites++;if(failNutrition)throw new org.springframework.dao.DataIntegrityViolationException("QA failure");
                    var n=entry.nutrition();var row=source(n.provenance());row.putAll(Map.of("id",200L,"ingredient_id",100L,"basis_grams",new BigDecimal("100"),"food_state",n.state().name(),"energy_method",n.energyMethod()));
                    row.put("kcal",n.kcal());row.put("protein_g",n.protein());row.put("fat_g",n.fat());row.put("carbs_g",n.carbs());nutrition.add(row);return 200L;
                });
            });
        }
        NutritionBatchImporter.BulkPermit permit(String operation,String receiptHash) {
            var b=new NutritionBatchImporter.Permit(true,NOW.plusSeconds(60),"QA","a".repeat(64),"a".repeat(64),"b".repeat(64),NutritionBatchImporterTest.permit(true,NOW).identity(),NutritionBatchImporter.hash(nutrition),"d".repeat(64));
            return new NutritionBatchImporter.BulkPermit(b,operation,NutritionBatchImporter.hash(ingredients),"e".repeat(64),receiptHash,20,20);
        }
    }
    @Test void bulkCreatesBothAtomicallyAndFreshPermitReapplyIsUnchanged() {
        var f=new BulkFixture();try(var ignored=f.writers()) {
            var receipt=f.importer.executeBulk(List.of(f.entry),f.permit("APPLY",null));
            assertEquals(1,receipt.owned().size());assertTrue(receipt.owned().getFirst().ingredientCreated());
            var again=f.importer.executeBulk(List.of(f.entry),f.permit("APPLY",null));
            assertEquals("UNCHANGED",again.rows().getFirst().disposition());assertTrue(again.owned().isEmpty());
            assertEquals(1,f.ingredientWrites);assertEquals(1,f.nutritionWrites);
        }
    }
    @Test void bulkNutritionFailureRollsBackNewIngredientAndDoesNotRetry() {
        var f=new BulkFixture();f.failNutrition=true;try(var ignored=f.writers()) {
            assertThrows(org.springframework.dao.DataIntegrityViolationException.class,()->f.importer.executeBulk(List.of(f.entry),f.permit("APPLY",null)));
            assertTrue(f.ingredients.isEmpty());assertTrue(f.nutrition.isEmpty());assertEquals(1,f.nutritionWrites);
        }
    }
    @Test void bulkConcurrentMissingKeyConflictPropagatesOnceWithoutPartialRows() {
        var f=new BulkFixture();f.duplicateIngredient=true;try(var ignored=f.writers()) {
            assertThrows(org.springframework.dao.DuplicateKeyException.class,()->f.importer.executeBulk(List.of(f.entry),f.permit("APPLY",null)));
            assertEquals(1,f.ingredientWrites);assertEquals(0,f.nutritionWrites);assertTrue(f.ingredients.isEmpty());
        }
    }
    @Test void bulkOwnedRollbackRestoresOriginalProjections() {
        var f=new BulkFixture();try(var ignored=f.writers()) {
            var receipt=f.importer.executeBulk(List.of(f.entry),f.permit("APPLY",null));
            f.importer.rollbackBulk(receipt,f.permit("ROLLBACK",receipt.digest()));
            assertTrue(f.ingredients.isEmpty());assertTrue(f.nutrition.isEmpty());
        }
    }
    @Test void bulkRollbackRefusesSharedIngredientAndRestoresDeletedReferenceOnFailure() {
        var f=new BulkFixture();try(var ignored=f.writers()) {
            var receipt=f.importer.executeBulk(List.of(f.entry),f.permit("APPLY",null));f.sharedIngredient=true;
            assertThrows(IllegalStateException.class,()->f.importer.rollbackBulk(receipt,f.permit("ROLLBACK",receipt.digest())));
            assertEquals(1,f.ingredients.size());assertEquals(1,f.nutrition.size());
            f.sharedIngredient=false;f.nutrition.getFirst().put("kcal",new BigDecimal("999"));
            assertThrows(IllegalStateException.class,()->f.importer.rollbackBulk(receipt,f.permit("ROLLBACK",receipt.digest())));
            assertEquals(1,f.nutrition.size());
        }
    }
    @Test void bulkWrongOperationStaleHashAliasAndReceiptTamperFailClosed() {
        var f=new BulkFixture();
        assertThrows(IllegalStateException.class,()->f.importer.executeBulk(List.of(f.entry),f.permit("ROLLBACK","f".repeat(64))));
        var stale=f.permit("APPLY",null);f.ingredients.add(new HashMap<>(Map.of("id",999L,"name_vi","QA carrot","ingredient_key","other")));
        assertThrows(IllegalStateException.class,()->f.importer.executeBulk(List.of(f.entry),stale));
        assertThrows(IllegalStateException.class,()->f.importer.executeBulk(List.of(f.entry),f.permit("APPLY",null)));
        f.ingredients.clear();try(var ignored=f.writers()) {
            var receipt=f.importer.executeBulk(List.of(f.entry),f.permit("APPLY",null));
            assertThrows(IllegalStateException.class,()->f.importer.rollbackBulk(receipt,f.permit("ROLLBACK","f".repeat(64))));
        }
    }
    @SuppressWarnings("unchecked") static Map<String,Object> productionJdbcMap(Map<String,Object> values) throws Exception {
        return productionJdbcMap(values,false);
    }
    @SuppressWarnings("unchecked") static Map<String,Object> productionJdbcMap(Map<String,Object> values,boolean missingTypedValue) throws Exception {
        // Obtain the real production JdbcTemplate row mapper without acquiring any connection.
        var source=mock(DataSource.class);var importer=new NutritionBatchImporter(source,CLOCK);
        var field=NutritionBatchImporter.class.getDeclaredField("jdbc");field.setAccessible(true);
        var method=JdbcTemplate.class.getDeclaredMethod("getColumnMapRowMapper");method.setAccessible(true);
        var mapper=(RowMapper<Map<String,Object>>)method.invoke(field.get(importer));
        var rs=mock(java.sql.ResultSet.class);var metadata=mock(java.sql.ResultSetMetaData.class);
        when(rs.getMetaData()).thenReturn(metadata);when(metadata.getColumnCount()).thenReturn(values.size());
        int index=0;
        for(var entry:new TreeMap<>(values).entrySet()) {
            int column=++index;when(metadata.getColumnLabel(column)).thenReturn(entry.getKey());
            when(rs.getObject(column)).thenReturn(entry.getValue());
            if(entry.getValue() instanceof LocalDateTime local) {
                // Driver getter defines the connection timezone conversion. Do not infer it
                // from JVM/default UTC; this synthetic driver represents UTC+07 wall time.
                when(rs.getTimestamp(column)).thenReturn(missingTypedValue?null:java.sql.Timestamp.from(local.toInstant(ZoneOffset.ofHours(7))));
            } else if(entry.getValue() instanceof java.sql.Timestamp timestamp)when(rs.getTimestamp(column)).thenReturn(timestamp);
        }
        var result=mapper.mapRow(rs,0);verifyNoInteractions(source);return result;
    }
    static List<UsdaOfflineNutrition.Selected> datedBatch() {
        var doc=UsdaOfflineNutritionTest.document();UsdaOfflineNutritionTest.row(doc).put("publicationDate","2026-01-01");
        return UsdaOfflineNutrition.reviewed(doc);
    }
    @Test void rh2DefaultLocalDateTimeAndLegacyTimestampUseDriverTimezoneWithoutClassCast() throws Exception {
        var n=datedBatch().getFirst().nutrition();
        for(Object time:List.of(LocalDateTime.of(2026,1,1,7,0),java.sql.Timestamp.from(Instant.parse("2026-01-01T00:00:00Z")))) {
            var row=existing(42);row.put("source_updated_at",time);
            var mapped=productionJdbcMap(row);
            assertTrue(assertDoesNotThrow(()->NutritionBatchImporter.same(mapped,n)));
            assertEquals(Instant.parse("2026-01-01T00:00:00Z"),mapped.get("source_updated_at"));
        }
    }
    @Test void rh2ChangedAndNullPublicationRemainDistinctAndBackupHashRoundTrips() throws Exception {
        var row=existing(42);row.put("source_updated_at",LocalDateTime.of(2026,1,1,7,0));
        row.put("retrieved_at",java.sql.Timestamp.from(NOW));var normalized=productionJdbcMap(row);
        var saved=new HashMap<>(normalized);saved.put("source_updated_at","2026-01-01T00:00:00Z");saved.put("retrieved_at",NOW.toString());
        assertEquals(NutritionBatchImporter.hash(List.of(normalized)),NutritionBatchImporter.hash(List.of(saved)));
        var n=datedBatch().getFirst().nutrition();
        row.put("source_updated_at",LocalDateTime.of(2026,1,2,7,0));assertFalse(NutritionBatchImporter.same(productionJdbcMap(row),n));
        row.put("source_updated_at",null);assertFalse(NutritionBatchImporter.same(productionJdbcMap(row),n));
        assertTrue(NutritionBatchImporter.same(productionJdbcMap(row),UsdaOfflineNutrition.reviewed(UsdaOfflineNutritionTest.document()).getFirst().nutrition()));
    }
    @Test void rh2DatedUnchangedRerunDoesNotInsertEvenWhenRetrievalTimeDiffers() throws Exception {
        var jdbc=mock(JdbcTemplate.class);var importer=prepared(jdbc);
        var raw=existing(42);raw.put("source_updated_at",LocalDateTime.of(2026,1,1,7,0));raw.put("retrieved_at",java.sql.Timestamp.from(NOW.minusSeconds(300)));
        var row=productionJdbcMap(raw);
        when(jdbc.queryForList("SELECT * FROM nutrition_references ORDER BY id")).thenReturn(List.of(row));
        when(jdbc.queryForList(anyString(),eq(1L))).thenReturn(List.of(row));
        try(var writers=mockConstruction(DataRepository.class)) {
            var receipt=importer.execute(datedBatch(),forRows(List.of(row)),true);
            assertEquals("UNCHANGED",receipt.rows().getFirst().disposition());
            verify(writers.constructed().getFirst(),never()).importNutrition(anyLong(),any());
        }
    }
    @Test void rh2MissingTypedValueFailsClosedInsteadOfDroppingPublicationDate() {
        assertThrows(java.sql.SQLException.class,()->productionJdbcMap(Map.of("source_updated_at",LocalDateTime.of(2026,1,1,7,0)),true));
    }
    @Test void rh2UnnormalizedWallTimeIsNeverAssignedAGuessedTimezone() {
        var row=existing(42);row.put("source_updated_at",LocalDateTime.of(2026,1,1,7,0));
        assertThrows(IllegalArgumentException.class,()->NutritionBatchImporter.hash(List.of(row)));
        assertThrows(IllegalArgumentException.class,()->NutritionBatchImporter.same(row,datedBatch().getFirst().nutrition()));
    }
    static final Instant NOW=Instant.parse("2026-11-26T00:00:00Z");
    static final Clock CLOCK=Clock.fixed(NOW,ZoneOffset.UTC);
    static NutritionBatchImporter.Permit permit(boolean approved,Instant expiry) {
        return new NutritionBatchImporter.Permit(approved,expiry,"QA_ONLY","a".repeat(64),"a".repeat(64),"b".repeat(64),
            new NutritionBatchImporter.Identity("QA_HOST","QA_UUID","QA_OWNER","qa@127.0.0.1"),"c".repeat(64),"d".repeat(64));
    }
    @Test void invalidAuthorizationNeverAcquiresConnection() {
        var source=mock(DataSource.class);var importer=new NutritionBatchImporter(source,CLOCK);
        for(var p:List.of(permit(false,NOW.plusSeconds(60)),permit(true,NOW),permit(true,NOW.plusSeconds(86401))))
            assertThrows(IllegalStateException.class,()->importer.execute(List.of(),p,true));
        verifyNoInteractions(source);
    }
    @Test void emptyBatchNeverAcquiresConnection() {
        var source=mock(DataSource.class);var importer=new NutritionBatchImporter(source,CLOCK);
        assertThrows(IllegalStateException.class,()->importer.execute(List.of(),permit(true,NOW.plusSeconds(60)),true));verifyNoInteractions(source);
    }
    @Test void hashMismatchBlocksBeforeDatabase() {
        var p=new NutritionBatchImporter.Permit(true,NOW.plusSeconds(60),"QA","a".repeat(64),"c".repeat(64),"b".repeat(64),permit(true,NOW).identity(),"c".repeat(64),"d".repeat(64));
        assertThrows(IllegalStateException.class,()->p.validate(CLOCK));
    }
    @Test void semanticEqualityDoesNotTreatNullAsZeroOrChangeSource() {
        var n=UsdaOfflineNutrition.reviewed(UsdaOfflineNutritionTest.document()).getFirst().nutrition();
        var row=new HashMap<String,Object>();row.put("basis_grams",100);row.put("kcal",new BigDecimal("12.500000"));row.put("protein_g",BigDecimal.ZERO);
        row.put("food_state","RAW");row.put("energy_method","LEGACY");row.put("source_name",n.provenance().source());row.put("source_record_id","123");
        row.put("source_url",n.provenance().sourceUrl());row.put("license_code","CC0-1.0");row.put("permission_verified",true);
        assertTrue(NutritionBatchImporter.same(row,n));row.put("fat_g",BigDecimal.ZERO);assertFalse(NutritionBatchImporter.same(row,n));
        row.remove("fat_g");row.put("source_name","OTHER");assertFalse(NutritionBatchImporter.same(row,n));
    }
    @Test void scopedHashDetectsMutationsAndNormalizesColumnOrder() {
        var first=new LinkedHashMap<String,Object>();first.put("id",1);first.put("kcal",null);
        var second=new LinkedHashMap<String,Object>();second.put("kcal",null);second.put("id",1);
        assertEquals(NutritionBatchImporter.hash(List.of(first)),NutritionBatchImporter.hash(List.of(second)));
        second.put("kcal",0);assertNotEquals(NutritionBatchImporter.hash(List.of(first)),NutritionBatchImporter.hash(List.of(second)));
    }
    static Map<String,Object> existing(long id) {
        var n=UsdaOfflineNutrition.reviewed(UsdaOfflineNutritionTest.document()).getFirst().nutrition();
        var r=new HashMap<String,Object>();r.put("id",id);r.put("ingredient_id",1L);r.put("basis_grams",100);
        r.put("kcal",n.kcal());r.put("protein_g",n.protein());r.put("food_state","RAW");r.put("energy_method","LEGACY");
        r.put("source_name",n.provenance().source());r.put("source_record_id","123");r.put("source_url",n.provenance().sourceUrl());
        r.put("license_code","CC0-1.0");r.put("permission_verified",true);return r;
    }
    static NutritionBatchImporter.Permit forRows(List<Map<String,Object>> rows) {
        var p=permit(true,NOW.plusSeconds(60));
        return new NutritionBatchImporter.Permit(true,p.expiresAt(),p.batchId(),p.subsetHash(),p.expectedSubsetHash(),p.backupHash(),p.identity(),NutritionBatchImporter.hash(rows),"d".repeat(64));
    }
    @SuppressWarnings("unchecked") NutritionBatchImporter prepared(JdbcTemplate jdbc) {
        var tx=mock(TransactionTemplate.class);
        when(tx.execute(any())).thenAnswer(a->((TransactionCallback<Object>)a.getArgument(0)).doInTransaction(mock(TransactionStatus.class)));
        var importer=spy(new NutritionBatchImporter(jdbc,tx,CLOCK));
        doNothing().when(importer).guard(any());doReturn("d".repeat(64)).when(importer).dependencies();
        when(jdbc.queryForMap(anyString(),eq("data03b-carrot"))).thenReturn(Map.of("id",1L,"food_state","RAW"));
        return importer;
    }
    @Test void dryRunNewNeverConstructsWriterAndUnchangedRerunDoesNotInsert() {
        var jdbc=mock(JdbcTemplate.class);var importer=prepared(jdbc);
        when(jdbc.queryForList("SELECT * FROM nutrition_references ORDER BY id")).thenReturn(List.of());
        when(jdbc.queryForList(anyString(),eq(1L))).thenReturn(List.of());
        var batch=UsdaOfflineNutrition.reviewed(UsdaOfflineNutritionTest.document());
        try(var writers=mockConstruction(DataRepository.class)) {
            var r=importer.execute(batch,forRows(List.of()),false);assertEquals("NEW",r.rows().getFirst().disposition());assertTrue(writers.constructed().isEmpty());
        }
        var row=existing(42);when(jdbc.queryForList("SELECT * FROM nutrition_references ORDER BY id")).thenReturn(List.of(row));
        when(jdbc.queryForList(anyString(),eq(1L))).thenReturn(List.of(row));
        try(var writers=mockConstruction(DataRepository.class)) {
            var r=importer.execute(batch,forRows(List.of(row)),true);assertEquals("UNCHANGED",r.rows().getFirst().disposition());
            verify(writers.constructed().getFirst(),never()).importNutrition(anyLong(),any());
        }
    }
    @Test void insertedReceiptContainsOnlyOwnedIdAndRetainsPreexistingRows() {
        var jdbc=mock(JdbcTemplate.class);var importer=prepared(jdbc);var old=existing(9);old.put("ingredient_id",2L);
        when(jdbc.queryForList("SELECT * FROM nutrition_references ORDER BY id")).thenReturn(List.of(old),List.of(old,existing(55)));
        when(jdbc.queryForList(anyString(),eq(1L))).thenReturn(List.of());
        try(var writers=mockConstruction(DataRepository.class,(writer,context)->when(writer.importNutrition(anyLong(),any())).thenReturn(55L))) {
            var r=importer.execute(UsdaOfflineNutrition.reviewed(UsdaOfflineNutritionTest.document()),forRows(List.of(old)),true);
            assertEquals(List.of(new NutritionBatchImporter.Row(55,"INSERTED","data03b-carrot")),r.rows());
            assertEquals("NUTRITION_REFERENCES_ONLY",r.integrityScope());
        }
    }
    @Test void conflictsAndConcurrentInsertFailuresPropagateWithoutRetry() {
        var jdbc=mock(JdbcTemplate.class);var importer=prepared(jdbc);var old=existing(9);old.put("kcal",new BigDecimal("999"));
        when(jdbc.queryForList("SELECT * FROM nutrition_references ORDER BY id")).thenReturn(List.of(old));
        when(jdbc.queryForList(anyString(),eq(1L))).thenReturn(List.of(old));
        var batch=UsdaOfflineNutrition.reviewed(UsdaOfflineNutritionTest.document());
        assertThrows(IllegalStateException.class,()->importer.execute(batch,forRows(List.of(old)),false));
        when(jdbc.queryForList("SELECT * FROM nutrition_references ORDER BY id")).thenReturn(List.of());
        when(jdbc.queryForList(anyString(),eq(1L))).thenReturn(List.of());
        try(var writers=mockConstruction(DataRepository.class,(writer,context)->when(writer.importNutrition(anyLong(),any())).thenThrow(new org.springframework.dao.DuplicateKeyException("QA")))) {
            assertThrows(org.springframework.dao.DuplicateKeyException.class,()->importer.execute(batch,forRows(List.of()),true));
            verify(writers.constructed().getFirst(),times(1)).importNutrition(anyLong(),any());
        }
    }
    @Test void duplicateSelectionStateMismatchAndStaleBackupFail() {
        var jdbc=mock(JdbcTemplate.class);var importer=prepared(jdbc);var batch=UsdaOfflineNutrition.reviewed(UsdaOfflineNutritionTest.document());
        assertThrows(IllegalStateException.class,()->importer.execute(List.of(batch.getFirst(),batch.getFirst()),forRows(List.of()),false));
        when(jdbc.queryForList("SELECT * FROM nutrition_references ORDER BY id")).thenReturn(List.of(existing(10)));
        assertThrows(IllegalStateException.class,()->importer.execute(batch,forRows(List.of()),false));
        when(jdbc.queryForList("SELECT * FROM nutrition_references ORDER BY id")).thenReturn(List.of());
        when(jdbc.queryForMap(anyString(),eq("data03b-carrot"))).thenReturn(Map.of("id",1L,"food_state","COOKED"));
        assertThrows(IllegalStateException.class,()->importer.execute(batch,forRows(List.of()),false));
    }
    @Test void actualConnectionGuardRejectsWrongEndpointIdentityRolesOwnerAndDependencies() throws Exception {
        for(String fault:List.of("NONE","URL","DATABASE","UUID","HOST","PRINCIPAL","ROLE","MANDATORY","OWNER","TRIGGER","VIEW","DEPENDENCY")) {
            var jdbc=mock(JdbcTemplate.class);var c=mock(java.sql.Connection.class);var metadata=mock(java.sql.DatabaseMetaData.class);
            when(c.getMetaData()).thenReturn(metadata);
            when(metadata.getURL()).thenReturn("jdbc:mysql://127.0.0.1:3306/"+(fault.equals("URL")?"foodai":"foodai_staging"));
            var statement=mock(java.sql.Statement.class);when(c.createStatement()).thenReturn(statement);
            var db=mock(java.sql.ResultSet.class);when(db.next()).thenReturn(true);when(db.getString(1)).thenReturn(fault.equals("DATABASE")?"foodai":"foodai_staging");when(db.getInt(2)).thenReturn(3306);
            when(statement.executeQuery("SELECT DATABASE(), @@port")).thenReturn(db);
            var identity=mock(java.sql.ResultSet.class);when(identity.next()).thenReturn(true);
            when(identity.getString(1)).thenReturn(fault.equals("HOST")?"OTHER":"QA_HOST");
            when(identity.getString(2)).thenReturn(fault.equals("UUID")?"OTHER":"QA_UUID");
            when(identity.getString(3)).thenReturn(fault.equals("PRINCIPAL")?"OTHER":"qa@127.0.0.1");
            when(identity.getString(4)).thenReturn(fault.equals("ROLE")?"OTHER":"NONE");when(identity.getString(5)).thenReturn(fault.equals("MANDATORY")?"OTHER":"");
            when(statement.executeQuery(startsWith("SELECT @@hostname"))).thenReturn(identity);
            when(jdbc.execute(org.mockito.ArgumentMatchers.<ConnectionCallback<Void>>any())).thenAnswer(a->((ConnectionCallback<?>)a.getArgument(0)).doInConnection(c));
            when(jdbc.queryForList("SELECT owner FROM _phase1_scope",String.class)).thenReturn(List.of(fault.equals("OWNER")?"OTHER":"QA_OWNER"));
            when(jdbc.queryForObject(contains("INFORMATION_SCHEMA.TRIGGERS"),eq(Integer.class))).thenReturn(fault.equals("TRIGGER")?1:0);
            when(jdbc.queryForObject(contains("INFORMATION_SCHEMA.TABLES"),eq(Integer.class))).thenReturn(fault.equals("VIEW")?0:1);
            when(jdbc.queryForObject(contains("INFORMATION_SCHEMA.KEY_COLUMN_USAGE"),eq(Integer.class))).thenReturn(fault.equals("DEPENDENCY")?1:0);
            var importer=new NutritionBatchImporter(jdbc,mock(TransactionTemplate.class),CLOCK);
            if(fault.equals("NONE")) assertDoesNotThrow(()->importer.guard(permit(true,NOW).identity()));
            else assertThrows(IllegalStateException.class,()->importer.guard(permit(true,NOW).identity()),fault);
        }
    }
}
