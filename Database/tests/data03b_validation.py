"""Offline negative-path checks of the exact Java importer; never connects to MySQL."""
import copy
import json
from pathlib import Path
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[2]
manifest = json.loads((ROOT / 'Database/data/data03b/authored-pilot.json').read_text(encoding='utf-8'))
cp = str(ROOT / 'backend/target/classes') + ';' + (ROOT / 'backend/target/local-runtime-classpath.txt').read_text().strip()

def validate(document):
    with tempfile.TemporaryDirectory(prefix='foodai-data03b-validation-') as directory:
        path = Path(directory) / 'manifest.json'
        path.write_text(json.dumps(document, ensure_ascii=False), encoding='utf-8')
        return subprocess.run(['java', '-cp', cp, str(ROOT / 'Database/tools/Data03bCatalogImport.java'), str(path), '--validate'], capture_output=True).returncode == 0

assert validate(manifest)
cases = {
    'unmapped ingredient': lambda d: d['recipes'][0]['lines'][0].update(ingredientKey='unidentified'),
    'zero quantity': lambda d: d['recipes'][0]['lines'][0].update(quantity=0),
    'unsupported unit': lambda d: d['recipes'][0]['lines'][0].update(unit='SPOON'),
    'zero servings': lambda d: d['recipes'][0].update(servings=0),
    'duplicate recipe key': lambda d: d['recipes'][1].update(key=d['recipes'][0]['key']),
    'duplicate ingredient line': lambda d: d['recipes'][0]['lines'].append(d['recipes'][0]['lines'][0]),
    'missing steps': lambda d: d['recipes'][0].update(steps=[]),
    'unverified permission': lambda d: d['source'].update(permissionVerified=False),
    'false verification status': lambda d: d['recipes'][0].update(verificationStatus='KITCHEN_VERIFIED'),
}
for name, mutate in cases.items():
    document = copy.deepcopy(manifest)
    mutate(document)
    assert not validate(document), name
    print('PASS reject:', name)
print('PASS: valid manifest + 9 rejected invalid manifests; no database access')
