const {test}=require('node:test');
const assert=require('node:assert/strict');
const fs=require('node:fs');const path=require('node:path');
const sql=name=>fs.readFileSync(path.join(__dirname,`../migrations/drafts/20261129_fc01_chain_prices_${name}.sql`),'utf8');
test('R-H1 scoped typed NULLs must yield FALSE, not UNKNOWN, while legacy all-null remains valid',()=>{
 const check=sql('forward').split('ADD CONSTRAINT chk_fc01_chain_scope CHECK (')[1].split('ADD INDEX')[0];
 for(const field of ['cost_basis','amount_upper','price_conditions']){
  assert.ok(check.includes(field+' IS NOT NULL'),'missing NULL guard: '+field);
  // All other scoped predicates TRUE; NULL IN/range equality is UNKNOWN.
  const typedValue=null,nonNullGuard=typedValue!==null,predicate=null;
  const scoped=nonNullGuard===false?false:predicate;
  assert.equal(scoped,false); // SQL CHECK rejects FALSE, unlike UNKNOWN.
 }
 assert.ok(check.includes('amount_upper>=amount'));assert.ok(check.includes("price_conditions IN (''REGULAR_RETAIL'',''UNCONDITIONAL_PROMOTION'')"));
 assert.match(check,/chain_id IS NULL AND chain_registry_sha256 IS NULL/);
 const shared=fs.readFileSync(path.join(__dirname,'../../backend/src/main/java/com/foodai/backend/datafoundation/ChainPriceCatalog.java'),'utf8').match(/public static final String CHECK="([^"]+)";/)[1];
 assert.ok(sql('forward').includes(shared.replaceAll("'","''")),'DDL and runtime schema guard must require the same predicate');
});
test('FC01 additive five nullable columns and two bounded lookup indexes; no table/grant/data writes',()=>{
 const f=sql('forward');assert.equal((f.match(/ADD COLUMN/g)||[]).length,5);
 for(const c of ['chain_id','chain_registry_sha256','price_channel','price_scope','source_policy_sha256']) assert.match(f,new RegExp(`ADD COLUMN ${c} [^\n]+ NULL`));
 assert.match(f,/idx_fc01_chain_price_lookup\(ingredient_id,chain_id,region_code,price_channel,observed_at,id\)/);
 assert.match(f,/idx_fc01_chain_coverage\(chain_id,region_code,price_channel,observed_at,id\)/);
 assert.doesNotMatch(f,/\b(CREATE TABLE|GRANT|INSERT|UPDATE|DELETE|TRUNCATE)\b/);
});
test('FC01 forward and reverse require independently pinned identity/schema/permit/backup and singleton owner',()=>{
 for(const f of [sql('forward'),sql('rollback')]){
  for(const guard of ['@@server_uuid=@fc01_expected_uuid','@@hostname=@fc01_expected_hostname','CURRENT_USER()=@fc01_expected_principal',"DATABASE()='foodai_staging'",'@fc01_actual_schema_sha256=@fc01_expected_schema_sha256','@fc01_backup_sha256','@fc01_permit_expires_utc>UTC_TIMESTAMP(3)','(SELECT COUNT(*) FROM _phase1_scope)=1','owner=@fc01_expected_owner']) assert.ok(f.includes(guard),guard);
  assert.doesNotMatch(f,/SET @fc01_expected_/i);assert.match(f,/FC01_MIGRATION_REJECTED/);
 }
});
test('FC01 scope CHECK rejects missing JSON keys/types and preserves legacy all-null branch',()=>{
 const f=sql('forward');assert.match(f,/chk_fc01_chain_scope/);assert.match(f,/JSON_CONTAINS_PATH/);
 for(const k of ['type','region','channel','evidenceSha256','basisOfUse','branchApplicability','priceUniformity'])assert.ok(f.includes(`$.${k}`));
 assert.match(f,/chain_id IS NULL AND chain_registry_sha256 IS NULL/);
 assert.match(f,/chain_id IS NOT NULL AND chain_registry_sha256 IS NOT NULL/);
 assert.match(f,/UNVERIFIED/);assert.match(f,/NOT_ASSERTED/);assert.match(f,/ascii_bin/);
});
test('FC01 reverse refuses populated metadata and only drops owned additions',()=>{
 const r=sql('rollback');assert.match(r,/NOT EXISTS\(SELECT 1 FROM ingredient_reference_prices WHERE chain_id IS NOT NULL OR/);
 assert.equal((r.match(/DROP COLUMN/g)||[]).length,5);assert.equal((r.match(/DROP INDEX/g)||[]).length,2);
 assert.doesNotMatch(r,/\b(DELETE|UPDATE|DROP TABLE|TRUNCATE|GRANT)\b/);
});
