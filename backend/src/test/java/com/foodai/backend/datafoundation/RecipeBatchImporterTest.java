package com.foodai.backend.datafoundation;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.*;
import org.springframework.transaction.TransactionStatus;
import javax.sql.DataSource;
import java.time.*;
import java.util.*;
import static com.foodai.backend.datafoundation.DataModel.*;

class RecipeBatchImporterTest {
    static final Instant NOW=Instant.parse("2026-01-01T00:00:00Z");static final Clock CLOCK=Clock.fixed(NOW,ZoneOffset.UTC);
    static final NutritionBatchImporter.Identity ID=new NutritionBatchImporter.Identity("QA_HOST","QA_UUID","QA_OWNER","QA@127.0.0.1");
    static class Fixture {
        final JdbcTemplate jdbc=mock(JdbcTemplate.class);final Map<String,List<Map<String,Object>>> data=new LinkedHashMap<>();
        final RecipeCatalogPreparation.Prepared prepared;final byte[] receipt;final String pin;final RecipeBatchImporter importer;boolean failLine,duplicate;int writes;
        Fixture()throws Exception{
            var f=new RecipeCatalogPreparationTest.Fixture();prepared=f.prepared();receipt=f.approval(prepared);pin=ReferenceRecipePreparation.bytesHash(receipt);
            for(String t:RecipeBatchImporter.TABLES)data.put(t,new ArrayList<>());
            data.get("ingredients").addAll(RecipeCatalogPreparation.rows(f.context.path("ingredients")));data.get("nutrition_references").addAll(RecipeCatalogPreparation.rows(f.context.path("nutrition")));
            for(int i=1;i<=5;i++)data.get("recipes").add(new HashMap<>(Map.of("id",""+i,"recipe_key","qa-old-"+i,"title","QA old "+i,"status","PUBLISHED")));
            var tx=mock(TransactionTemplate.class);
            when(tx.execute(any())).thenAnswer(a->{var saved=new RecipeBatchImporter.Snapshot(data);try{return ((TransactionCallback<?>)a.getArgument(0)).doInTransaction(mock(TransactionStatus.class));}catch(RuntimeException|Error e){data.clear();saved.tables().forEach((k,v)->data.put(k,new ArrayList<>(v)));throw e;}});
            importer=spy(new RecipeBatchImporter(jdbc,tx,CLOCK));doNothing().when(importer).guard(any());doAnswer(a->data.get(a.getArgument(0))).when(importer).rows(anyString());
            when(jdbc.update(startsWith("UPDATE recipes"),anyLong(),anyString(),anyString(),anyString())).thenAnswer(a->{var row=data.get("recipes").stream().filter(r->Long.parseLong(r.get("id").toString())==a.<Long>getArgument(1)).findFirst().orElseThrow();row.put("status","PUBLISHED");return 1;});
            when(jdbc.update(startsWith("DELETE FROM recipe_steps"),anyLong())).thenAnswer(a->delete("recipe_steps","recipe_id",a.getArgument(1)));
            when(jdbc.update(startsWith("DELETE FROM recipe_ingredients"),anyLong())).thenAnswer(a->delete("recipe_ingredients","recipe_id",a.getArgument(1)));
            when(jdbc.update(startsWith("DELETE FROM recipes"),anyLong(),anyString())).thenAnswer(a->delete("recipes","id",a.getArgument(1)));
        }
        int delete(String table,String key,long id){int before=data.get(table).size();data.get(table).removeIf(r->Long.parseLong(r.get(key).toString())==id);return before-data.get(table).size();}
        org.mockito.MockedConstruction<DataRepository> writers(){return mockConstruction(DataRepository.class,(repo,c)->when(repo.importRecipe(any())).thenAnswer(a->{
            writes++;if(duplicate)throw new org.springframework.dao.DuplicateKeyException("QA unique conflict");Recipe recipe=a.getArgument(0);long id=100+writes;var p=recipe.provenance();
            var row=new HashMap<String,Object>();row.put("id",""+id);row.put("recipe_key",recipe.key());row.put("title",recipe.title());row.put("yield_servings",recipe.servings().toString());row.put("food_id",null);row.put("status","DRAFT");row.put("source_name",p.source());row.put("source_record_id",p.externalId());row.put("source_url",p.sourceUrl());row.put("license_code",p.license());row.put("permission_verified","true");row.put("source_updated_at",null);row.put("retrieved_at",p.retrievedAt().toString());data.get("recipes").add(row);
            if(failLine)throw new org.springframework.dao.DataIntegrityViolationException("QA line failure");
            for(var line:recipe.ingredients()){
                var ingredient=data.get("ingredients").stream().filter(i->line.ingredientKey().equals(i.get("ingredient_key"))).findFirst().orElseThrow();long lineId=500+data.get("recipe_ingredients").size();
                data.get("recipe_ingredients").add(new HashMap<>(Map.of("id",""+lineId,"recipe_id",""+id,"ingredient_id",ingredient.get("id"),"quantity",line.quantity().toString(),"unit_code",line.unit().name())));
            }
            int step=0;for(String text:recipe.steps())data.get("recipe_steps").add(new HashMap<>(Map.of("id",""+(1000+data.get("recipe_steps").size()),"recipe_id",""+id,"step_number",""+(++step),"instruction",text)));
            return id;
        }));}
        RecipeBatchImporter.Permit permit(String operation,int count,String hash){return new RecipeBatchImporter.Permit(true,operation,NOW.plusSeconds(60),ID,prepared.manifestHash(),prepared.contextHash(),pin,"b".repeat(64),importer.snapshot().digest(),List.of(prepared.recipes().getFirst().key()),count,hash);}
        RecipeBatchImporter.Receipt apply(int max){return importer.apply(prepared,receipt,pin,permit("APPLY",max,null));}
    }
    @Test void atomicCreatePublicationAndStrictZeroInsertReapplyPreservePilot()throws Exception{
        var f=new Fixture();String original=f.importer.snapshot().digest();try(var writers=f.writers()){
            var r=f.apply(1);assertEquals(1,r.owned().size());assertEquals(6,f.data.get("recipes").size());var noOp=f.apply(0);assertEquals(1,noOp.unchanged());assertTrue(noOp.owned().isEmpty());assertEquals(1,f.writes);
            f.importer.rollback(f.prepared,f.receipt,f.pin,f.permit("ROLLBACK",0,r.digest()),r);assertEquals(original,f.importer.snapshot().digest());assertEquals(5,f.data.get("recipes").size());
        }
    }
    @Test void failedLineOrUniqueConflictLeavesNoPartialRowsAndNoRetry()throws Exception{
        for(boolean conflict:List.of(false,true)){
            var f=new Fixture();f.failLine=!conflict;f.duplicate=conflict;String before=f.importer.snapshot().digest();try(var writers=f.writers()){
                assertThrows(RuntimeException.class,()->f.apply(1));assertEquals(before,f.importer.snapshot().digest());assertEquals(1,f.writes);
            }
        }
    }
    @Test void zeroCapAndUnapprovedAuthorityNeverCreateWriter()throws Exception{
        var f=new Fixture();try(var writers=f.writers()){
            assertThrows(RuntimeException.class,()->f.apply(0));assertEquals(0,f.writes);assertTrue(writers.constructed().isEmpty());
            assertThrows(RuntimeException.class,()->f.importer.apply(f.prepared,f.receipt,"f".repeat(64),f.permit("APPLY",1,null)));assertTrue(writers.constructed().isEmpty());
        }
    }
    @Test void changedRowsOrExtraChildrenPreventOwnedRecovery()throws Exception{
        var f=new Fixture();try(var writers=f.writers()){
            var r=f.apply(1);f.data.get("recipe_steps").getFirst().put("instruction","changed");String changed=f.importer.snapshot().digest();
            assertThrows(RuntimeException.class,()->f.importer.rollback(f.prepared,f.receipt,f.pin,f.permit("ROLLBACK",0,r.digest()),r));assertEquals(changed,f.importer.snapshot().digest());
            assertThrows(RuntimeException.class,()->f.apply(0));
        }
    }
    @Test void staleBaselineWrongOperationExpiryAndBatchKeysFailClosed()throws Exception{
        var f=new Fixture();var p=f.permit("APPLY",1,null);f.data.get("recipe_steps").add(new HashMap<>(Map.of("id","9999","recipe_id","1","step_number","1","instruction","QA changed")));
        assertThrows(RuntimeException.class,()->f.importer.apply(f.prepared,f.receipt,f.pin,p));
        for(Instant expiry:List.of(NOW,NOW.plusSeconds(86401))){var bad=new RecipeBatchImporter.Permit(true,"APPLY",expiry,ID,p.manifestHash(),p.contextHash(),p.approvalPin(),p.backupHash(),p.beforeHash(),p.keys(),1,null);assertThrows(RuntimeException.class,()->f.importer.apply(f.prepared,f.receipt,f.pin,bad));}
        assertThrows(RuntimeException.class,()->f.importer.apply(f.prepared,f.receipt,f.pin,f.permit("ROLLBACK",1,"f".repeat(64))));
        var source=mock(DataSource.class);var importer=new RecipeBatchImporter(source,CLOCK);assertThrows(RuntimeException.class,()->importer.apply(f.prepared,f.receipt,null,p));verifyNoInteractions(source);
    }
    @Test void snapshotRoundTripPreservesNullDecimalsAndHash()throws Exception{
        var f=new Fixture();var snapshot=f.importer.snapshot();var m=RecipeCatalogPreparationTest.M;
        assertEquals(snapshot.digest(),m.readValue(m.writeValueAsBytes(snapshot),RecipeBatchImporter.Snapshot.class).digest());
    }
    @Test void existingDraftIsNotSilentlyPublished()throws Exception{
        var f=new Fixture();try(var writers=f.writers()){
            var r=f.apply(1);f.data.get("recipes").stream().filter(x->RecipeBatchImporter.id(x)==r.owned().getFirst().id()).findFirst().orElseThrow().put("status","DRAFT");
            String before=f.importer.snapshot().digest();assertThrows(RuntimeException.class,()->f.apply(0));assertEquals(before,f.importer.snapshot().digest());assertEquals(1,f.writes);
        }
    }
    @Test void actualGuardRejectsEndpointCalendarIdentityRolesOwnerEnginesTriggersAndReferences()throws Exception{
        for(String fault:List.of("NONE","URL","CALENDAR","UUID","ROLE","OWNER","ENGINE","TRIGGER","FK")){
            var jdbc=mock(JdbcTemplate.class);var c=mock(java.sql.Connection.class);var meta=mock(java.sql.DatabaseMetaData.class);var stmt=mock(java.sql.Statement.class);
            when(c.getMetaData()).thenReturn(meta);when(meta.getURL()).thenReturn("jdbc:mysql://127.0.0.1:3306/"+(fault.equals("URL")?"foodai":"foodai_staging")+"?serverTimezone="+(fault.equals("CALENDAR")?"OTHER":"UTC"));when(c.createStatement()).thenReturn(stmt);
            var db=mock(java.sql.ResultSet.class);when(db.next()).thenReturn(true);when(db.getString(1)).thenReturn("foodai_staging");when(db.getInt(2)).thenReturn(3306);when(stmt.executeQuery("SELECT DATABASE(), @@port")).thenReturn(db);
            var identity=mock(java.sql.ResultSet.class);when(identity.next()).thenReturn(true);when(identity.getString(1)).thenReturn(ID.hostname());when(identity.getString(2)).thenReturn(fault.equals("UUID")?"OTHER":ID.uuid());when(identity.getString(3)).thenReturn(ID.principal());when(identity.getString(4)).thenReturn(fault.equals("ROLE")?"OTHER":"NONE");when(identity.getString(5)).thenReturn("");when(stmt.executeQuery(startsWith("SELECT @@hostname"))).thenReturn(identity);
            when(jdbc.execute(org.mockito.ArgumentMatchers.<org.springframework.jdbc.core.ConnectionCallback<Void>>any())).thenAnswer(a->((org.springframework.jdbc.core.ConnectionCallback<?>)a.getArgument(0)).doInConnection(c));
            when(jdbc.queryForList("SELECT owner FROM _phase1_scope",String.class)).thenReturn(List.of(fault.equals("OWNER")?"OTHER":ID.owner()));
            when(jdbc.queryForObject(anyString(),eq(Integer.class),anyString())).thenAnswer(a->a.<String>getArgument(0).contains("TRIGGERS")?(fault.equals("TRIGGER")?1:0):(fault.equals("ENGINE")?0:1));
            when(jdbc.queryForObject(contains("KEY_COLUMN_USAGE"),eq(Integer.class))).thenReturn(fault.equals("FK")?1:0);
            var importer=new RecipeBatchImporter(jdbc,mock(TransactionTemplate.class),CLOCK);
            if(fault.equals("NONE"))assertDoesNotThrow(()->importer.guard(ID));else assertThrows(RuntimeException.class,()->importer.guard(ID),fault);
        }
    }
}
