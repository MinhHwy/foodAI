"""Run opt-in transactional staging test; verify table row hashes, never export rows/secrets."""
import hashlib, os, pathlib, re, subprocess, json

ROOT=pathlib.Path(__file__).resolve().parents[2]
def main():
    values={}
    for line in (ROOT/'backend/config/credentials.local.properties').read_text(encoding='utf-8-sig').splitlines():
        if '=' in line and not line.lstrip().startswith('#'):
            key,value=line.split('=',1); values[key.strip()]=value.strip()
    def resolve(value): return re.sub(r'\$\{([^:}]+)(?::([^}]*))?\}',lambda m:os.environ.get(m[1],m[2] or ''),value)
    user=resolve(values['spring.datasource.username']); password=resolve(values['spring.datasource.password'])
    env=dict(os.environ,MYSQL_PWD=password,DATA02_STAGING_TEST='true',DATA02_TEST_DB_USER=user,
        DATA02_TEST_DB_PASSWORD=password,DATA02_TEST_DB_URL='jdbc:mysql://127.0.0.1:3306/foodai_staging?useUnicode=true&characterEncoding=UTF-8&serverTimezone=UTC')
    mysql=['C:/Program Files/MySQL/MySQL Server 8.0/bin/mysql.exe','--protocol=TCP','--host=127.0.0.1','--port=3306',
           '--user='+user,'--database=foodai_staging','--batch','--raw','--skip-column-names','--connect-timeout=5']
    def query(sql):
        result=subprocess.run(mysql,input=sql.encode(),capture_output=True,env=env)
        if result.returncode: raise RuntimeError('Staging SELECT failed; private diagnostics suppressed')
        return result.stdout
    if query('SELECT DATABASE(),@@port;').strip()!=b'foodai_staging\t3306': raise RuntimeError('Staging guard failed')
    tables=query("SELECT TABLE_NAME FROM INFORMATION_SCHEMA.TABLES WHERE TABLE_SCHEMA=DATABASE() AND TABLE_TYPE='BASE TABLE';").decode().splitlines()
    def hashes():
        result={}
        for table in tables:
            if not re.fullmatch('[A-Za-z0-9_]+',table): raise RuntimeError('Invalid identifier')
            result[table]=hashlib.sha256(b'\n'.join(sorted(query('SELECT * FROM `'+table+'`;').splitlines()))).hexdigest()
        return result
    before=hashes()
    run=subprocess.run(['cmd.exe','/c','mvnw.cmd','-q','-Dtest=Data02StagingIntegrationTest','test'],cwd=ROOT/'backend',env=env,capture_output=True)
    unchanged=before==hashes()
    print(json.dumps({'database':'foodai_staging','host':'127.0.0.1','port':3306,'tables':len(tables),
        'maven_exit':run.returncode,'all_table_rows_unchanged':unchanged,'raw_data_exported':False}))
    if run.returncode or not unchanged: raise RuntimeError('Staging integration failed; inspect sanitized Surefire results')
if __name__=='__main__':
    try: main()
    except Exception as error:
        print('BLOCKED:',str(error) if isinstance(error,RuntimeError) else type(error).__name__)
        raise SystemExit(1)
