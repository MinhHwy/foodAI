"""Reviewed source-data pilot: inspect by default; apply requires scoped backup and Java validation."""
import argparse, datetime, hashlib, json, os, pathlib, re, subprocess

ROOT=pathlib.Path(__file__).resolve().parents[2]
DATA=ROOT/'Database/data/data03b/authored-pilot.json'
PRIVATE=ROOT/'artifacts/data03b'
def main():
    parser=argparse.ArgumentParser();parser.add_argument('--apply',action='store_true');args=parser.parse_args()
    document=json.loads(DATA.read_text(encoding='utf-8'))
    if not (document['pilotId']=='DATA03B_AUTHORED_V1' and document['license']=='USER_AUTHORIZED_ORIGINAL_DRAFT' and document['source']['permissionVerified'] is True):
        raise RuntimeError('Unreviewed pilot manifest')
    props={}
    for line in (ROOT/'backend/config/credentials.local.properties').read_text(encoding='utf-8-sig').splitlines():
        if '=' in line and not line.lstrip().startswith('#'):
            k,v=line.split('=',1);props[k.strip()]=v.strip()
    def resolve(value):return re.sub(r'\$\{([^:}]+)(?::([^}]*))?\}',lambda m:os.environ.get(m[1],m[2] or ''),value)
    user=resolve(props['spring.datasource.username']);password=resolve(props['spring.datasource.password'])
    env=dict(os.environ,MYSQL_PWD=password,DATA03_DB_USER=user,DATA03_DB_PASSWORD=password,DATA03_APPLY='true')
    base=['--protocol=TCP','--host=127.0.0.1','--port=3306','--user='+user]
    binary=pathlib.Path('C:/Program Files/MySQL/MySQL Server 8.0/bin')
    def query(sql):
        r=subprocess.run([str(binary/'mysql.exe'),*base,'--database=foodai_staging','--batch','--raw','--skip-column-names','--default-character-set=utf8mb4','--connect-timeout=5'],input=sql.encode(),capture_output=True,env=env)
        if r.returncode:raise RuntimeError('MySQL operation failed; diagnostics suppressed')
        return r.stdout
    identity=query('SELECT DATABASE(),@@port,@@server_uuid;').strip()
    if not identity.startswith(b'foodai_staging\t3306\t'):raise RuntimeError('Staging identity guard failed')
    print('GUARD PASS: 127.0.0.1:3306/foodai_staging',flush=True)
    cp=str(ROOT/'backend/target/classes')+';'+(ROOT/'backend/target/local-runtime-classpath.txt').read_text().strip()
    validation=subprocess.run(['java','-cp',cp,str(ROOT/'Database/tools/Data03bCatalogImport.java'),str(DATA),'--validate'],capture_output=True)
    if validation.returncode:raise RuntimeError('Recipe validation failed; no writes')
    print('VALIDATION PASS: original draft provenance, units, servings, mappings and unique identities',flush=True)
    if not args.apply:return
    if subprocess.run(['git','check-ignore','--quiet','artifacts/data03b/probe.sql'],cwd=ROOT).returncode!=0:
        raise RuntimeError('Backup directory is not Git ignored')
    if subprocess.check_output(['git','ls-files','--','artifacts/data03b'],cwd=ROOT).strip():
        raise RuntimeError('Private backup directory has tracked files')
    PRIVATE.mkdir(parents=True,exist_ok=True)
    tables=query("SELECT TABLE_NAME FROM INFORMATION_SCHEMA.TABLES WHERE TABLE_SCHEMA=DATABASE() AND TABLE_TYPE='BASE TABLE';").decode().splitlines()
    new={'ingredients','recipes','recipe_ingredients','recipe_steps','nutrition_references','ingredient_reference_prices'}
    old=sorted(set(tables)-new)
    if len(old)!=20 or not new.issubset(tables):raise RuntimeError('Unexpected staging schema scope')
    def hashes(names):
        values={}
        for name in names:
            assert re.fullmatch('[A-Za-z0-9_]+',name)
            values[name]=hashlib.sha256(b'\n'.join(sorted(query('SELECT * FROM `'+name+'`;').splitlines()))).hexdigest()
        return values
    before=hashes(old);all_before=hashes(tables)
    baseline={name:set(query('SELECT * FROM `'+name+'`;').splitlines()) for name in tables}
    receipt=PRIVATE/'receipt.json';digest=hashlib.sha256(DATA.read_bytes()).hexdigest()
    if receipt.exists():
        previous=json.loads(receipt.read_text())
        if previous['manifest_sha256']!=digest:raise RuntimeError('Pilot changed after import; explicit version/review required')
    stamp=datetime.datetime.now(datetime.timezone.utc).strftime('%Y%m%dT%H%M%S%fZ')
    backup=PRIVATE/('before-import-'+stamp+'.sql')
    result=subprocess.run([str(binary/'mysqldump.exe'),*base,'--single-transaction','--no-tablespaces','--set-gtid-purged=OFF',
        '--skip-comments','--default-character-set=utf8mb4','--result-file='+str(backup),'foodai_staging'],capture_output=True,env=env)
    if result.returncode or not backup.exists() or backup.stat().st_size==0:raise RuntimeError('Backup failed; no import')
    backup_data=backup.read_bytes()
    if any(('CREATE TABLE `'+name+'`').encode() not in backup_data for name in tables):raise RuntimeError('Incomplete backup schema; no import')
    if query('SELECT DATABASE(),@@port,@@server_uuid;').strip()!=identity:raise RuntimeError('Server identity changed')
    cp=str(ROOT/'backend/target/classes')+';'+(ROOT/'backend/target/local-runtime-classpath.txt').read_text().strip()
    result=subprocess.run(['java','-cp',cp,str(ROOT/'Database/tools/Data03bCatalogImport.java'),str(DATA)],env=env,capture_output=True)
    unchanged=before==hashes(old)
    preserved=all(rows.issubset(set(query('SELECT * FROM `'+name+'`;').splitlines())) for name,rows in baseline.items())
    report={'database':'foodai_staging','old_tables':len(old),'old_rows_unchanged':unchanged,'all_preexisting_rows_preserved':preserved,'manifest_sha256':digest,
        'backup':backup.name,'backup_sha256':hashlib.sha256(backup_data).hexdigest(),'java_exit':result.returncode,
        'all_rows_unchanged_on_retry':all_before==hashes(tables),'nutrition_rows':int(query('SELECT COUNT(*) FROM nutrition_references;')),
        'price_rows':int(query('SELECT COUNT(*) FROM ingredient_reference_prices;')),
        'counts':{name:int(query('SELECT COUNT(*) FROM `'+name+'`;')) for name in sorted(new)}}
    (PRIVATE/('verification-'+stamp+'.json')).write_text(json.dumps(report,indent=2))
    print(json.dumps(report),flush=True)
    if result.returncode or not unchanged or not preserved:raise RuntimeError('Import failed or legacy data changed; inspect privately')
    receipt.write_text(json.dumps(report,indent=2))
if __name__=='__main__':
    try:main()
    except Exception as error:
        print('BLOCKED:',str(error) if isinstance(error,RuntimeError) else type(error).__name__)
        raise SystemExit(1)
