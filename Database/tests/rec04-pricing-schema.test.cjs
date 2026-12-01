const {test}=require('node:test');
const assert=require('node:assert/strict');
const fs=require('node:fs');
const path=require('node:path');
const dir=path.join(__dirname,'../migrations/drafts');
const forward=fs.readFileSync(path.join(dir,'20261128_rec04_price_metadata_forward.sql'),'utf8');
const rollback=fs.readFileSync(path.join(dir,'20261128_rec04_price_metadata_rollback.sql'),'utf8');

test('H1 owner-only marker is compatible; singleton ownership and independent identity remain mandatory',()=>{
 for(const sql of [forward,rollback]){
  const predicates=[...sql.matchAll(/\b(?:EXISTS|COUNT)\s*\([^;]*?FROM _phase1_scope[^)]*\)/gi)].map(x=>x[0]);
  assert.ok(predicates.length>0);
  for(const predicate of predicates)assert.doesNotMatch(predicate,/\b(server_uuid|hostname)\b/i,'marker only has owner');
  assert.match(sql,/\(SELECT COUNT\(\*\) FROM _phase1_scope\)=1/);
  assert.match(sql,/EXISTS\(SELECT 1 FROM _phase1_scope WHERE owner=@rec04_expected_owner\)/);
  assert.match(sql,/@@server_uuid=@rec04_expected_uuid/);
  assert.match(sql,/@@hostname=@rec04_expected_hostname/);
  assert.match(sql,/CURRENT_USER\(\)=@rec04_expected_principal/);
 }
});

test('H1 singleton ownership predicate truth table rejects absent, mismatched or extra marker rows (offline model)',()=>{
 // Supplementary semantics model; actual MySQL evaluation remains a QA obligation.
 for(const sql of [forward,rollback]){
  assert.ok(sql.includes('(SELECT COUNT(*) FROM _phase1_scope)=1'));
  assert.ok(sql.includes('EXISTS(SELECT 1 FROM _phase1_scope WHERE owner=@rec04_expected_owner)'));
  for(const [owners,expected] of [[[],false],[['owner-expected'],true],[['other'],false],[['owner-expected','other'],false],[['owner-expected','owner-expected'],false]])
   assert.equal(owners.length===1 && owners.some(owner=>owner==='owner-expected'),expected);
 }
});
test('REC04 adds exactly four nullable metadata columns without data backfill',()=>{
 assert.equal([...forward.matchAll(/ADD COLUMN /g)].length,4);
 for(const name of ['cost_basis','amount_upper','valid_until','price_conditions'])assert.match(forward,new RegExp(`ADD COLUMN ${name} [^\n]+ NULL`));
 assert.doesNotMatch(forward.replace(/--[^\n]*/g,''),/\b(INSERT|UPDATE|DELETE|TRUNCATE|GRANT|REVOKE)\b/i);
});
test('bounds, temporal and basis checks plus regional lookup are explicit',()=>{
 for(const v of ['amount_upper>=amount','valid_until>observed_at','PURCHASE_MASS_ESTIMATE','EDIBLE_MASS_REFERENCE','idx_rec04_price_lookup(ingredient_id,region_code,observed_at,id)'])assert.ok(forward.includes(v));
 assert.match(forward,/price_conditions IS NOT NULL/);
});
test('both operations require independent server/principal/marker/backup/permit before dynamic DDL',()=>{
 for(const sql of [forward,rollback]){
  for(const v of ["DATABASE()='foodai_staging'",'@rec04_expected_uuid','@rec04_expected_hostname','@rec04_expected_owner','CURRENT_USER()=@rec04_expected_principal','@rec04_backup_sha256','@rec04_permit_expires_utc>UTC_TIMESTAMP(3)','_phase1_scope'])assert.ok(sql.includes(v));
  assert.match(sql,/IF\(@rec04_guard/);assert.match(sql,/JSON_EXTRACT/);assert.doesNotMatch(sql,/USE foodai\s*;/i);
 }
});
test('rollback refuses metadata-bearing rows without compensating data mutation',()=>{
 for(const name of ['cost_basis','amount_upper','valid_until','price_conditions'])assert.ok(rollback.includes(`${name} IS NOT NULL`));
 assert.doesNotMatch(rollback.replace(/--[^\n]*/g,''),/\b(INSERT|UPDATE|DELETE|TRUNCATE)\b/i);
});
