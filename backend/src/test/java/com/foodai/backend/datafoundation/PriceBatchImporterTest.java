package com.foodai.backend.datafoundation;

import org.junit.jupiter.api.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import java.time.*;
import java.util.*;
import org.mockito.MockedConstruction;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.*;
import static com.foodai.backend.datafoundation.PriceCatalogPreparationTest.*;

/** Stateful transaction doubles only; does not connect to a database or perform real recovery. */
class PriceBatchImporterTest {
    @Test void v3ExpiredRecoveryCannotApplyDirectlyAndOwnedRollbackPreservesFullMetadata()throws Exception{
        try(var f=new Fixture(true,true)){
            String before=f.snapshot().digest();var receipt=f.apply(1);f.now.set(NOW.plusSeconds(31));
            var source=new PriceCatalogPreparationTest.Fixture();byte[] registry=PriceCatalogPreparationTest.chainFixture(source);
            var recovery=PriceCatalogPreparation.parseForRecovery(f.document,f.contextBytes,registry,f.clock);
            assertThrows(RuntimeException.class,()->f.importer.apply(recovery,f.approval,f.pin,f.permit("APPLY",0,null)));
            var freshPermit=f.permit("ROLLBACK",0,receipt.digest());
            f.importer.rollback(recovery,f.approval,f.pin,freshPermit,receipt);
            assertEquals(before,f.snapshot().digest());assertEquals(1,f.deletes);assertEquals(1,f.inserts);
        }
    }
    @Test void v3AtomicMetadataNoOpOwnedRollbackAndDrift()throws Exception{
        try(var f=new Fixture(true,true)){
            String baseline=f.snapshot().digest();var receipt=f.apply(1);assertEquals(3,receipt.schemaVersion());
            assertEquals(f.prepared.chainRegistryHash(),receipt.chainRegistrySha256());assertEquals(1,receipt.scopeHashes().size());
            assertEquals(1,f.apply(0).unchanged());assertEquals(1,f.inserts);
            var row=f.data.get("ingredient_reference_prices").getFirst();Object original=row.put("price_channel","ONLINE");
            assertThrows(RuntimeException.class,()->f.apply(0));assertEquals(0,f.deletes);f.data.get("ingredient_reference_prices").getFirst().put("price_channel",original);
            f.importer.rollback(f.prepared,f.approval,f.pin,f.permit("ROLLBACK",0,receipt.digest()),receipt);
            assertEquals(baseline,f.snapshot().digest());assertEquals(1,f.deletes);
        }
    }
    @Test void v3SchemaPredicateKeepsBooleanAndJsonStructure(){
        assertDoesNotThrow(()->PriceBatchImporter.sqlShape(ChainPriceCatalog.CHECK));
        assertNotEquals(PriceBatchImporter.sqlShape(ChainPriceCatalog.CHECK),PriceBatchImporter.sqlShape(ChainPriceCatalog.CHECK+" OR chain_id IS NOT NULL"));
    }
    @Test void rh1StaleTypedAndLegacyRowsRecoverWithNewOperationPermitOnly()throws Exception{
        for(boolean typed:List.of(false,true))try(var f=new Fixture(typed)){
            String baseline=f.snapshot().digest();var receipt=f.apply(1);f.now.set(NOW.plus(Duration.ofDays(8)));
            var recovery=PriceCatalogPreparation.parseForRecovery(f.document,f.contextBytes,f.clock);
            var old=f.permit("ROLLBACK",0,receipt.digest());
            assertThrows(RuntimeException.class,()->f.importer.rollback(recovery,f.approval,f.pin,old,receipt));
            var current=new PriceBatchImporter.Permit(true,"ROLLBACK",f.clock.instant().plusSeconds(60),ID,old.documentHash(),old.contextHash(),old.approvalPin(),old.backupHash(),old.beforeHash(),old.ids(),0,receipt.digest());
            f.importer.rollback(recovery,f.approval,f.pin,current,receipt);assertEquals(baseline,f.snapshot().digest());assertEquals(1,f.deletes);
        }
    }
    @Test void rh1ExpiredOwnedRecoveryPassesGuardsButApplyAndRuntimeStayRejected()throws Exception{
        try(var f=new Fixture(true)){
            String baseline=f.snapshot().digest();var receipt=f.apply(1);assertEquals(1,f.apply(0).unchanged());
            f.now.set(NOW.plusSeconds(31));var recovery=PriceCatalogPreparation.parseForRecovery(f.document,f.contextBytes,f.clock);
            assertThrows(RuntimeException.class,()->f.importer.apply(recovery,f.approval,f.pin,f.permit("APPLY",0,null)));
            assertThrows(RuntimeException.class,()->f.apply(0));assertEquals(1,f.inserts);
            f.importer.rollback(recovery,f.approval,f.pin,f.permit("ROLLBACK",0,receipt.digest()),receipt);
            assertEquals(1,f.deletes);assertEquals(baseline,f.snapshot().digest());
        }
    }
    @Test void rh1RecoveryOnlyValueCannotApplyEvenWhileQuoteIsFresh()throws Exception{
        try(var f=new Fixture(true)){
            var recovery=PriceCatalogPreparation.parseForRecovery(f.document,f.contextBytes,f.clock);
            assertThrows(RuntimeException.class,()->f.importer.apply(recovery,f.approval,f.pin,f.permit("APPLY",1,null)));
            verify(f.tx,never()).execute(any());assertEquals(0,f.inserts);
        }
    }
    @Test void rh1ExpiredRecoveryRefusesOwnershipMetadataAndExpiredOperationPermit()throws Exception{
        for(String fault:List.of("ownership","metadata","operationPermit"))try(var f=new Fixture(true)){
            var receipt=f.apply(1);f.now.set(NOW.plusSeconds(31));var recovery=PriceCatalogPreparation.parseForRecovery(f.document,f.contextBytes,f.clock);
            if(fault.equals("metadata"))f.data.get("ingredient_reference_prices").getFirst().put("cost_basis","EDIBLE_MASS_REFERENCE");
            if(fault.equals("ownership")){
                var owned=receipt.owned().getFirst();receipt=new PriceBatchImporter.Receipt(receipt.documentHash(),receipt.ids(),List.of(new PriceBatchImporter.Owned(owned.id()+1,owned.observationId(),owned.rowHash())),receipt.unchanged(),receipt.beforeHash(),receipt.afterHash(),2);
            }
            if(fault.equals("operationPermit"))f.now.set(NOW.plusSeconds(61));
            var checkedReceipt=receipt;var permit=f.permit("ROLLBACK",0,receipt.digest());String before=f.snapshot().digest();
            assertThrows(RuntimeException.class,()->f.importer.rollback(recovery,f.approval,f.pin,permit,checkedReceipt));
            assertEquals(before,f.snapshot().digest());assertEquals(0,f.deletes);assertEquals(1,f.inserts);
        }
    }
    @Test void historicalV1ReceiptDigestRemainsReadableButCannotMasqueradeAsTyped()throws Exception{
        try(var f=new Fixture()){
            var receipt=f.apply(1);var node=(tools.jackson.databind.node.ObjectNode)M.valueToTree(receipt);node.remove("schemaVersion");
            var old=M.treeToValue(node,PriceBatchImporter.Receipt.class);assertEquals(1,old.schemaVersion());assertEquals(receipt.digest(),old.digest());
            f.importer.rollback(f.prepared,f.approval,f.pin,f.permit("ROLLBACK",0,old.digest()),old);assertEquals(1,f.deletes);
        }
        try(var f=new Fixture(true)){
            var receipt=f.apply(1);var node=(tools.jackson.databind.node.ObjectNode)M.valueToTree(receipt);node.remove("schemaVersion");
            var old=M.treeToValue(node,PriceBatchImporter.Receipt.class);
            assertThrows(RuntimeException.class,()->f.importer.rollback(f.prepared,f.approval,f.pin,f.permit("ROLLBACK",0,old.digest()),old));assertEquals(0,f.deletes);
        }
    }
    @Test void constraintComparisonPreservesBooleanGrouping(){
        assertEquals(PriceBatchImporter.sqlShape("a IS NULL OR b>=a"),PriceBatchImporter.sqlShape("((`a` is null) or (`b` >= `a`))"));
        assertNotEquals(PriceBatchImporter.sqlShape("(a IS NULL OR b IS NOT NULL) AND (b IS NULL OR b IN ('X'))"),
                PriceBatchImporter.sqlShape("a IS NULL OR (b IS NOT NULL AND b IS NULL) OR b IN ('X')"));
        assertThrows(RuntimeException.class,()->PriceBatchImporter.sqlShape("1=1"));
    }
    static final NutritionBatchImporter.Identity ID=new NutritionBatchImporter.Identity("QA_HOST","QA_UUID","QA_OWNER","QA@127.0.0.1");
    static final class Fixture implements AutoCloseable {
        final JdbcTemplate jdbc=mock(JdbcTemplate.class);final TransactionTemplate tx=mock(TransactionTemplate.class);
        final Map<String,List<Map<String,Object>>> data=new LinkedHashMap<>();
        final PriceCatalogPreparation.Prepared prepared;final byte[] approval;final String pin;
        final byte[] document,contextBytes;
        final MockedConstruction<RecipeBatchImporter> snapshots;final MockedConstruction<DataRepository> writers;
        final PriceBatchImporter importer;int inserts,deletes;boolean failWrite,badDependency;
        int metadataCount=4;boolean badType,badCheck,expireAfterInsert;final java.util.concurrent.atomic.AtomicReference<Instant> now=new java.util.concurrent.atomic.AtomicReference<>(NOW);
        final Clock clock=new Clock(){public ZoneId getZone(){return ZoneOffset.UTC;}public Clock withZone(ZoneId zone){return this;}public Instant instant(){return now.get();}};
        Fixture()throws Exception{this(false,false);}
        Fixture(boolean typed)throws Exception{this(typed,false);}
        Fixture(boolean typed,boolean chainVersion)throws Exception{
            var f=new PriceCatalogPreparationTest.Fixture();
            byte[] registry=chainVersion?PriceCatalogPreparationTest.chainFixture(f):null;
            if(chainVersion)((tools.jackson.databind.node.ObjectNode)f.doc.path("observations").get(0)).put("validUntil",NOW.plusSeconds(30).toString()).put("expiryEvidenceSha256","e".repeat(64));
            else if(typed)typed(f).put("validUntil",NOW.plusSeconds(30).toString()).put("expiryEvidenceSha256","e".repeat(64));else f.point();
            document=M.writeValueAsBytes(f.doc);contextBytes=f.contextBytes.clone();
            prepared=chainVersion?PriceCatalogPreparation.parse(document,contextBytes,registry,clock):f.prepare();approval=chainVersion?PriceCatalogPreparationTest.chainReceipt(f,prepared):typed?typedReceipt(f,prepared):f.receipt(prepared);pin=PriceCatalogPreparation.hash(approval);
            for(var table:RecipeBatchImporter.TABLES)data.put(table,new ArrayList<>());
            data.get("ingredients").addAll(RecipeCatalogPreparation.rows(f.context.path("ingredients")));
            data.get("nutrition_references").addAll(RecipeCatalogPreparation.rows(f.context.path("nutrition")));
            for(int i=1;i<=30;i++)data.get("recipes").add(new TreeMap<>(Map.of("id",Integer.toString(i),"recipe_key","qa-recipe-"+i,"status","PUBLISHED")));
            when(tx.execute(any())).thenAnswer(inv->{
                var saved=new RecipeBatchImporter.Snapshot(data);
                try{return ((TransactionCallback<?>)inv.getArgument(0)).doInTransaction(mock(TransactionStatus.class));}
                catch(RuntimeException e){data.clear();saved.tables().forEach((k,v)->data.put(k,new ArrayList<>(v.stream().map(r->(Map<String,Object>)new TreeMap<>(r)).toList())));throw e;}
            });
            when(jdbc.queryForObject(anyString(),eq(Integer.class))).thenAnswer(a->badDependency?1:0);
            when(jdbc.queryForList(startsWith("SELECT column_name,data_type"))).thenAnswer(a->{
                var rows=new ArrayList<Map<String,Object>>();
                if(a.<String>getArgument(0).contains("'chain_id'")){
                    for(String name:List.of("chain_id","chain_registry_sha256","price_channel","price_scope","source_policy_sha256")){
                        var row=new HashMap<String,Object>();row.put("column_name",name);row.put("is_nullable","YES");row.put("collation_name","ascii_bin");
                        row.put("data_type",name.equals("price_scope")?"json":name.equals("chain_id")||name.equals("price_channel")?"varchar":"char");
                        row.put("character_maximum_length",name.equals("chain_id")?80:name.equals("price_channel")?16:64);rows.add(row);
                    }return rows;
                }
                for(String name:List.of("cost_basis","amount_upper","valid_until","price_conditions")){
                    var row=new HashMap<String,Object>();row.put("column_name",name);row.put("is_nullable","YES");
                    row.put("data_type",name.equals("amount_upper")?"decimal":name.equals("valid_until")?"datetime":"varchar");
                    row.put("numeric_precision",18);row.put("numeric_scale",badType?5:6);row.put("datetime_precision",3);row.put("character_maximum_length",32);rows.add(row);
                }return rows.subList(0,metadataCount);
            });
            when(jdbc.queryForList(startsWith("SELECT cc.check_clause"))).thenReturn(List.of(Map.of("check_clause",ChainPriceCatalog.CHECK,"enforced","YES")));
            when(jdbc.queryForList(startsWith("SELECT index_name,GROUP_CONCAT"))).thenReturn(List.of(
                Map.of("index_name","idx_fc01_chain_price_lookup","cols","ingredient_id,chain_id,region_code,price_channel,observed_at,id","prefixes",0,"non_unique",1),
                Map.of("index_name","idx_fc01_chain_coverage","cols","chain_id,region_code,price_channel,observed_at,id","prefixes",0,"non_unique",1)));
            when(jdbc.queryForList(startsWith("SELECT tc.constraint_name"))).thenAnswer(a->{
                var expressions=Map.of("chk_rec04_basis","cost_basis IS NULL OR cost_basis IN ('PURCHASE_MASS_ESTIMATE','EDIBLE_MASS_REFERENCE','LEGACY_UNSPECIFIED')",
                        "chk_rec04_upper","amount_upper IS NULL OR amount_upper>=amount","chk_rec04_expiry","valid_until IS NULL OR valid_until>observed_at",
                        "chk_rec04_conditions","(cost_basis IS NULL OR price_conditions IS NOT NULL) AND (price_conditions IS NULL OR price_conditions IN ('REGULAR_RETAIL','UNCONDITIONAL_PROMOTION','CONDITIONAL_PRICE'))");
                return expressions.entrySet().stream().map(e->Map.<String,Object>of("constraint_name",e.getKey(),"check_clause",badCheck?"1=1":e.getValue(),"enforced","YES")).toList();
            });
            when(jdbc.execute(any(org.springframework.jdbc.core.ConnectionCallback.class))).thenAnswer(a->{
                var connection=mock(java.sql.Connection.class);var meta=mock(java.sql.DatabaseMetaData.class);
                when(connection.getMetaData()).thenReturn(meta);when(meta.getURL()).thenReturn("jdbc:mysql://127.0.0.1:3306/foodai_staging?serverTimezone=UTC");
                var guardStatement=mock(java.sql.Statement.class);var guardResult=mock(java.sql.ResultSet.class);
                when(connection.createStatement()).thenReturn(guardStatement);when(guardStatement.executeQuery("SELECT DATABASE(), @@port")).thenReturn(guardResult);
                when(guardResult.next()).thenReturn(true);when(guardResult.getString(1)).thenReturn("foodai_staging");when(guardResult.getInt(2)).thenReturn(3306);
                when(connection.prepareStatement(startsWith("INSERT INTO ingredient_reference_prices"),eq(java.sql.Statement.RETURN_GENERATED_KEYS))).thenAnswer(call->{
                    String sql=call.getArgument(0);assertTrue(sql.contains("cost_basis,amount_upper,valid_until,price_conditions"));
                    var statement=mock(java.sql.PreparedStatement.class);var args=new TreeMap<Integer,Object>();
                    doAnswer(v->{args.put(v.getArgument(0),v.getArgument(1));return null;}).when(statement).setObject(anyInt(),any());
                    doAnswer(v->{assertEquals("UTC",v.<Calendar>getArgument(2).getTimeZone().getID());args.put(v.getArgument(0),v.<java.sql.Timestamp>getArgument(1).toInstant());return null;}).when(statement).setTimestamp(anyInt(),any(),any(Calendar.class));
                    when(statement.executeUpdate()).thenAnswer(v->{
                        inserts++;var columns=new ArrayList<>(List.of("ingredient_id","amount","basis_quantity","unit_code","currency_code","region_code","observed_at","reference_only","source_name","source_record_id","source_url","license_code","permission_verified","source_updated_at","retrieved_at","cost_basis","amount_upper","valid_until","price_conditions"));
                        if(sql.contains(",chain_id,"))columns.addAll(List.of("chain_id","chain_registry_sha256","price_channel","price_scope","source_policy_sha256"));
                        var row=new TreeMap<String,Object>();row.put("id","1000");for(int i=0;i<columns.size();i++)row.put(columns.get(i),args.get(i+1)==null?null:args.get(i+1).toString());
                        data.get("ingredient_reference_prices").add(row);if(expireAfterInsert)now.set(NOW.plusSeconds(30));
                        if(failWrite)throw new org.springframework.dao.DataIntegrityViolationException("SYNTHETIC_TYPED_WRITE_FAILURE");return 1;
                    });
                    var keys=mock(java.sql.ResultSet.class);when(statement.getGeneratedKeys()).thenReturn(keys);when(keys.next()).thenReturn(true,false);when(keys.getLong(1)).thenReturn(1000L);return statement;
                });
                return a.<org.springframework.jdbc.core.ConnectionCallback<?>>getArgument(0).doInConnection(connection);
            });
            when(jdbc.update(startsWith("DELETE FROM ingredient_reference_prices"),any(Object[].class))).thenAnswer(a->{
                Object[] args=a.getArguments();long id=((Number)args[1]).longValue();boolean removed=data.get("ingredient_reference_prices").removeIf(row->RecipeBatchImporter.id(row)==id);if(removed)deletes++;return removed?1:0;
            });
            snapshots=mockConstruction(RecipeBatchImporter.class,(mock,context)->{
                when(mock.snapshot()).thenAnswer(a->new RecipeBatchImporter.Snapshot(data));
                when(mock.rows(anyString())).thenAnswer(a->data.get(a.<String>getArgument(0)).stream().map(r->(Map<String,Object>)new TreeMap<>(r)).toList());
            });
            writers=mockConstruction(DataRepository.class,(mock,context)->when(mock.importPrice(anyLong(),any())).thenAnswer(a->{
                inserts++;long id=1000+data.get("ingredient_reference_prices").size();var price=a.<DataModel.Price>getArgument(1);var source=price.provenance();var row=new TreeMap<String,Object>();
                row.put("id",Long.toString(id));row.put("ingredient_id",Long.toString(a.getArgument(0)));row.put("amount",price.amount().toString());row.put("basis_quantity",price.basisQuantity().toString());
                row.put("unit_code",price.unit().name());row.put("currency_code",price.currency());row.put("region_code",price.region());row.put("observed_at",price.observedAt().toString());row.put("reference_only","true");
                row.put("source_name",source.source());row.put("source_record_id",source.externalId());row.put("source_url",source.sourceUrl());row.put("license_code",source.license());row.put("permission_verified","true");row.put("source_updated_at",source.updatedAt()==null?null:source.updatedAt().toString());row.put("retrieved_at",source.retrievedAt().toString());
                data.get("ingredient_reference_prices").add(row);if(failWrite)throw new org.springframework.dao.DataIntegrityViolationException("SYNTHETIC_WRITE_FAILURE");return id;
            }));
            importer=new PriceBatchImporter(jdbc,tx,clock);
        }
        RecipeBatchImporter.Snapshot snapshot(){return new RecipeBatchImporter.Snapshot(data);}
        PriceBatchImporter.Permit permit(String mode,int cap,String receipt){return new PriceBatchImporter.Permit(true,mode,NOW.plusSeconds(60),ID,prepared.documentHash(),prepared.contextHash(),pin,"b".repeat(64),snapshot().digest(),List.of(prepared.points().getFirst().id()),cap,receipt);}
        PriceBatchImporter.Receipt apply(int cap){return importer.apply(prepared,approval,pin,permit("APPLY",cap,null));}
        public void close(){writers.close();snapshots.close();}
    }
    @Test void v2AtomicMetadataInsertNoOpAndOwnedRollback()throws Exception{
        try(var f=new Fixture(true)){
            var before=f.snapshot().digest();var receipt=f.apply(1);assertEquals(2,receipt.schemaVersion());
            var row=f.data.get("ingredient_reference_prices").getFirst();assertEquals("PURCHASE_MASS_ESTIMATE",row.get("cost_basis"));
            assertEquals("10000",row.get("amount_upper"));assertEquals(NOW.plusSeconds(30).toString(),row.get("valid_until"));assertEquals("REGULAR_RETAIL",row.get("price_conditions"));
            row.put("amount","10000.000000");row.put("amount_upper","10000.000000");assertEquals(1,f.apply(0).unchanged());assertEquals(1,f.inserts);
            // Restore exact row representation for hash-based ownership recovery, not for no-op equality.
            row.put("amount","10000");row.put("amount_upper","10000");
            f.importer.rollback(f.prepared,f.approval,f.pin,f.permit("ROLLBACK",0,receipt.digest()),receipt);
            assertEquals(before,f.snapshot().digest());assertEquals(1,f.deletes);assertTrue(f.writers.constructed().isEmpty());
        }
    }
    @TestFactory java.util.stream.Stream<DynamicTest> v2MetadataDriftRefusesNoOpAndRecovery(){
        return java.util.stream.Stream.of("cost_basis","amount_upper","valid_until","price_conditions","license_code","permission_verified").map(column->DynamicTest.dynamicTest(column,()->{
            try(var f=new Fixture(true)){
                var receipt=f.apply(1);var row=f.data.get("ingredient_reference_prices").getFirst();row.put(column,column.equals("amount_upper")?"20000":null);String changed=f.snapshot().digest();
                assertThrows(RuntimeException.class,()->f.apply(0));assertThrows(RuntimeException.class,()->f.importer.rollback(f.prepared,f.approval,f.pin,f.permit("ROLLBACK",0,receipt.digest()),receipt));
                assertEquals(changed,f.snapshot().digest());assertEquals(0,f.deletes);assertEquals(1,f.inserts);
            }
        }));
    }
    @Test void v2MissingPartialWrongTypeAndDriftedConstraintsNeverInsert()throws Exception{
        try(var f=new Fixture(true)){
            for(int count:List.of(0,1,2,3)){f.metadataCount=count;assertThrows(RuntimeException.class,()->f.apply(1));}
            f.metadataCount=4;f.badType=true;assertThrows(RuntimeException.class,()->f.apply(1));f.badType=false;f.badCheck=true;
            assertThrows(RuntimeException.class,()->f.apply(1));assertEquals(0,f.inserts);assertTrue(f.writers.constructed().isEmpty());
        }
    }
    @Test void v2ExpiryAtCommitAndWriteFailureRollbackAtomically()throws Exception{
        for(boolean expiry:List.of(false,true))try(var f=new Fixture(true)){
            String before=f.snapshot().digest();f.expireAfterInsert=expiry;f.failWrite=!expiry;
            assertThrows(RuntimeException.class,()->f.apply(1));assertEquals(before,f.snapshot().digest());assertEquals(1,f.inserts);
        }
    }
    @Test void v2UnapprovedPermitIdsFailBeforeTransaction()throws Exception{
        try(var f=new Fixture(true)){
            var p=f.permit("APPLY",1,null);var invalid=new PriceBatchImporter.Permit(true,"APPLY",p.expiresAt(),ID,p.documentHash(),p.contextHash(),p.approvalPin(),p.backupHash(),p.beforeHash(),List.of("not-approved"),1,null);
            assertThrows(RuntimeException.class,()->f.importer.apply(f.prepared,f.approval,f.pin,invalid));verify(f.tx,never()).execute(any());
        }
    }
    @Test void atomicInsertNoOpAndOwnedRecoveryPreserveProtectedTables()throws Exception{
        try(var f=new Fixture()){
            String before=f.snapshot().digest();var receipt=f.apply(1);assertEquals(1,receipt.owned().size());assertEquals(1,f.inserts);
            var noOp=f.apply(0);assertEquals(1,noOp.unchanged());assertTrue(noOp.owned().isEmpty());assertEquals(1,f.inserts);
            f.importer.rollback(f.prepared,f.approval,f.pin,f.permit("ROLLBACK",0,receipt.digest()),receipt);
            assertEquals(1,f.deletes);assertEquals(before,f.snapshot().digest());assertEquals(30,f.data.get("recipes").size());assertEquals(69,f.data.get("nutrition_references").size());assertEquals(77,f.data.get("ingredients").size());
        }
    }
    @Test void writerFailureRollsBackAndDoesNotRetry()throws Exception{
        try(var f=new Fixture()){f.failWrite=true;String before=f.snapshot().digest();assertThrows(RuntimeException.class,()->f.apply(1));assertEquals(before,f.snapshot().digest());assertEquals(1,f.inserts);}
    }
    @Test void zeroCapInvalidAuthorityAndDependenciesNeverWrite()throws Exception{
        try(var f=new Fixture()){
            assertThrows(RuntimeException.class,()->f.apply(0));assertEquals(0,f.inserts);assertTrue(f.writers.constructed().isEmpty());
            assertThrows(RuntimeException.class,()->f.importer.apply(f.prepared,f.approval,"f".repeat(64),f.permit("APPLY",1,null)));
            f.badDependency=true;assertThrows(RuntimeException.class,()->f.apply(1));assertEquals(0,f.inserts);
        }
    }
    @Test void changedPriceCannotBeOverwrittenOrRecovered()throws Exception{
        try(var f=new Fixture()){
            var receipt=f.apply(1);f.data.get("ingredient_reference_prices").getFirst().put("amount","9999");String changed=f.snapshot().digest();
            assertThrows(RuntimeException.class,()->f.apply(0));assertThrows(RuntimeException.class,()->f.importer.rollback(f.prepared,f.approval,f.pin,f.permit("ROLLBACK",0,receipt.digest()),receipt));
            assertEquals(changed,f.snapshot().digest());assertEquals(0,f.deletes);
        }
    }
    @Test void staleBaselineAndExpiredPermitFailClosed()throws Exception{
        try(var f=new Fixture()){
            var p=f.permit("APPLY",1,null);f.data.get("recipe_steps").add(new TreeMap<>(Map.of("id","1","recipe_id","1","instruction","QA changed")));
            assertThrows(RuntimeException.class,()->f.importer.apply(f.prepared,f.approval,f.pin,p));assertEquals(0,f.inserts);
            var expired=new PriceBatchImporter.Permit(true,"APPLY",NOW,ID,p.documentHash(),p.contextHash(),p.approvalPin(),p.backupHash(),f.snapshot().digest(),p.ids(),1,null);
            assertThrows(RuntimeException.class,()->f.importer.apply(f.prepared,f.approval,f.pin,expired));
        }
    }
    @Test void identityGuardIsCalledInsideTransactionAndReceiptIsBound()throws Exception{
        try(var f=new Fixture()){
            var receipt=f.apply(1);verify(f.snapshots.constructed().getFirst(),times(2)).guard(ID);verify(f.jdbc).queryForList("SELECT id FROM ingredients ORDER BY id FOR UPDATE");verify(f.jdbc).queryForList("SELECT id FROM ingredient_reference_prices ORDER BY id FOR UPDATE");
            assertThrows(RuntimeException.class,()->f.importer.rollback(f.prepared,f.approval,f.pin,f.permit("ROLLBACK",0,"a".repeat(64)),receipt));assertEquals(0,f.deletes);
        }
    }
    @Test void invalidBatchBoundsFailBeforeTransactionAndStagingGuardFailureStopsWriter()throws Exception{
        try(var f=new Fixture()){
            var p=f.permit("APPLY",1,null);
            for(var ids:List.of(List.<String>of(),List.of(p.ids().getFirst(),p.ids().getFirst()))){
                var bad=new PriceBatchImporter.Permit(true,"APPLY",p.expiresAt(),ID,p.documentHash(),p.contextHash(),p.approvalPin(),p.backupHash(),p.beforeHash(),ids,1,null);
                assertThrows(RuntimeException.class,()->f.importer.apply(f.prepared,f.approval,f.pin,bad));
            }
            verify(f.tx,never()).execute(any()); // Constructor timeout configuration is not transaction execution.
            doThrow(new IllegalStateException("SYNTHETIC_IDENTITY_GUARD")).when(f.snapshots.constructed().getFirst()).guard(ID);
            assertThrows(RuntimeException.class,()->f.apply(1));assertTrue(f.writers.constructed().isEmpty());assertEquals(0,f.inserts);
        }
    }
}
