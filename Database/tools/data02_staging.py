"""Guarded DATA02-only MySQL schema operation. Default is SELECT-only inspection.
Never prints SQL errors, credentials, rows, dump contents or subprocess arguments.
"""
import argparse, datetime, hashlib, json, os, pathlib, re, subprocess

ROOT = pathlib.Path(__file__).resolve().parents[2]
BIN = pathlib.Path('C:/Program Files/MySQL/MySQL Server 8.0/bin')
TABLES = ['ingredients', 'recipes', 'recipe_ingredients', 'recipe_steps',
          'nutrition_references', 'ingredient_reference_prices']
SQL = ROOT / 'Database/migrations/drafts'
PRIVATE = ROOT / 'artifacts/data02'

def main():
    parser = argparse.ArgumentParser()
    group = parser.add_mutually_exclusive_group()
    group.add_argument('--apply', action='store_true')
    group.add_argument('--rollback', action='store_true')
    args = parser.parse_args()
    props = {}
    for line in (ROOT / 'backend/config/credentials.local.properties').read_text(encoding='utf-8-sig').splitlines():
        if '=' in line and not line.lstrip().startswith('#'):
            key, value = line.split('=', 1); props[key.strip()] = value.strip()
    def resolve(value):
        return re.sub(r'\$\{([^:}]+)(?::([^}]*))?\}', lambda m: os.environ.get(m[1], m[2] or ''), value)
    username = resolve(props['spring.datasource.username'])
    password = resolve(props['spring.datasource.password'])
    if not username or not password: raise RuntimeError('Missing configured MySQL access')
    env = dict(os.environ, MYSQL_PWD=password)
    connection = ['--protocol=TCP', '--host=127.0.0.1', '--port=3306', '--user=' + username]
    mysql = [str(BIN / 'mysql.exe'), *connection, '--database=foodai_staging', '--batch',
             '--raw', '--skip-column-names', '--connect-timeout=5', '--default-character-set=utf8mb4']
    def query(sql):
        result = subprocess.run(mysql, input=sql.encode('utf-8'), capture_output=True, env=env)
        if result.returncode: raise RuntimeError('MySQL operation failed; diagnostics suppressed')
        return result.stdout
    def identity():
        values = query('SELECT DATABASE(),@@port,@@server_uuid;').decode().strip().split('\t')
        if len(values) != 3 or values[:2] != ['foodai_staging', '3306']:
            raise RuntimeError('Database guard failed')
        return values[2]
    server = identity()
    names = query("SELECT TABLE_NAME FROM INFORMATION_SCHEMA.TABLES WHERE TABLE_SCHEMA=DATABASE() AND TABLE_TYPE='BASE TABLE' ORDER BY TABLE_NAME;").decode().splitlines()
    present = set(names).intersection(TABLES)
    print('GUARD PASS: TCP 127.0.0.1:3306, SELECT DATABASE()=foodai_staging', flush=True)
    print('DATA02 tables present:', len(present), 'of 6', flush=True)
    if present:
        print('DATA02 row counts:', json.dumps({table:int(query('SELECT COUNT(*) FROM `' + table + '`;').strip()) for table in TABLES if table in present}), flush=True)
    if not args.apply and not args.rollback: return
    # All private dumps/receipts must be outside the Git index and ignored BEFORE creating them.
    if subprocess.run(['git', 'check-ignore', '--quiet', 'artifacts/data02/probe.sql'], cwd=ROOT).returncode:
        raise RuntimeError('Private backup directory is not Git ignored')
    if subprocess.check_output(['git', 'ls-files', '--', 'artifacts/data02'], cwd=ROOT).strip():
        raise RuntimeError('Private artifact directory contains tracked files')
    PRIVATE.mkdir(parents=True, exist_ok=True)
    receipt = PRIVATE / 'migration-receipt.json'
    def signatures():
        # Rolled-back fixture inserts can advance AUTO_INCREMENT without changing schema/rows.
        return {name: hashlib.sha256(re.sub(rb' AUTO_INCREMENT=\d+', b'', query('SHOW CREATE TABLE `' + name + '`;'))).hexdigest() for name in TABLES}
    if args.apply and present:
        if present == set(TABLES) and receipt.exists():
            old = json.loads(receipt.read_text())
            if old['server'] == server and old['schema_signatures'] == signatures():
                print('ALREADY_APPLIED: schema matches owned receipt; no writes'); return
        raise RuntimeError('STOP: pre-existing or partial DATA02 namespace; no overwrite')
    old = None
    if args.rollback:
        if present != set(TABLES) or not receipt.exists(): raise RuntimeError('No complete owned migration receipt')
        old = json.loads(receipt.read_text())
        if old['server'] != server or old['schema_signatures'] != signatures(): raise RuntimeError('Ownership/schema mismatch')
        if any(query('SELECT COUNT(*) FROM `' + table + '`;').strip() != b'0' for table in TABLES):
            raise RuntimeError('STOP: DATA02 has records; automatic destructive rollback forbidden')
    existing = [name for name in names if name not in TABLES]
    def hashes():
        result = {}
        for name in existing:
            if not re.fullmatch('[A-Za-z0-9_]+', name): raise RuntimeError('Invalid table identifier')
            result[name] = hashlib.sha256(b'\n'.join(sorted(query('SELECT * FROM `' + name + '`;').splitlines()))).hexdigest()
        return result
    before = hashes()
    stamp = datetime.datetime.now(datetime.timezone.utc).strftime('%Y%m%dT%H%M%S%fZ')
    backup = PRIVATE / ('before-' + ('rollback-' if args.rollback else 'forward-') + stamp + '.sql')
    dumped = subprocess.run([str(BIN / 'mysqldump.exe'), *connection, '--single-transaction',
        '--no-tablespaces', '--set-gtid-purged=OFF', '--skip-comments', '--default-character-set=utf8mb4',
        '--result-file=' + str(backup), 'foodai_staging'], capture_output=True, env=env)
    if dumped.returncode or not backup.exists() or backup.stat().st_size == 0:
        raise RuntimeError('Backup failed; no schema operation started')
    contents = backup.read_bytes()
    if any(('CREATE TABLE `' + name + '`').encode() not in contents for name in names):
        raise RuntimeError('Backup missing expected schema; no operation started')
    if identity() != server: raise RuntimeError('Server changed after backup')
    script = SQL / ('20261116_data02_rollback.sql' if args.rollback else '20261116_data02_forward.sql')
    text = '\n'.join(line for line in script.read_text().splitlines() if not line.startswith('--'))
    statements = [sql.strip() for sql in text.split(';') if sql.strip()]
    expected = list(reversed(TABLES)) if args.rollback else TABLES
    prefix = 'DROP TABLE ' if args.rollback else 'CREATE TABLE '
    if len(statements) != 6 or any(not re.match(re.escape(prefix + table) + (r'\s*\(' if args.apply else r'$'), statement)
        for statement, table in zip(statements, expected)):
        raise RuntimeError('Unexpected migration scope')
    try:
        for statement in statements: query(statement + ';')
    finally:
        unchanged = before == hashes()
        (PRIVATE / ('verification-' + stamp + '.json')).write_text(json.dumps({
            'database': 'foodai_staging', 'backup': backup.name, 'backup_sha256': hashlib.sha256(contents).hexdigest(),
            'existing_tables': len(existing), 'existing_rows_unchanged': unchanged, 'direction': 'rollback' if args.rollback else 'forward'}))
        print('Existing table rows unchanged:', unchanged, flush=True)
        if not unchanged: raise RuntimeError('Existing data changed; investigate immediately')
    if args.apply:
        receipt.write_text(json.dumps({'server': server, 'schema_signatures': signatures(), 'backup': backup.name}))
    else:
        receipt.rename(PRIVATE / ('rolled-back-receipt-' + stamp + '.json'))
    print('PASS:', 'empty owned DATA02 rollback' if args.rollback else 'six additive DATA02 tables', flush=True)

if __name__ == '__main__':
    try: main()
    except Exception as error:
        # Fixed diagnostic only: never include driver output, credentials or raw rows.
        print('BLOCKED:', str(error) if isinstance(error, RuntimeError) else type(error).__name__)
        raise SystemExit(1)
