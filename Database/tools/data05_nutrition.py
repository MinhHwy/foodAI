"""DATA-05 explicit USDA acquisition and offline candidate extraction. No DB defaults."""
import argparse
import csv
import copy
import hashlib
import io
import json
import re
import stat
import subprocess
import urllib.parse
import urllib.request
import zipfile
from datetime import datetime, timezone
from decimal import Decimal, InvalidOperation
from pathlib import Path, PurePosixPath

SOURCES = {
    'FOUNDATION': ('October 2026', '2026-10', 'https://fdc.nal.usda.gov/fdc-datasets/FoodData_Central_foundation_food_csv_2026-10-29.zip'),
    'SR_LEGACY': ('April 2018', '2018-04', 'https://fdc.nal.usda.gov/fdc-datasets/FoodData_Central_sr_legacy_food_csv_2018-04.zip'),
    'SUPPORTING': ('October 2022', '2022-10', 'https://fdc.nal.usda.gov/fdc-datasets/FoodData_Central_Supporting_Data_csv_2022-10-28.zip'),
}
PATTERNS = {
    'data03-hmong-mustard-greens': r'mustard.*(?:raw|greens)',
    'data03-water': r'^water,',
    'data03b-button-mushroom': r'mushrooms?, (?:white|button).*raw',
    'data03b-carrot': r'^carrots?,.*raw',
    'data03b-cooking-oil': r'^oil, (?:soybean|sunflower|canola)',
    'data03b-cucumber': r'^cucumber.*raw',
    'data03b-pumpkin': r'^pumpkin, raw',
    'data03b-rice-vinegar': r'^vinegar.*rice',
    'data03b-salt': r'^salt, table',
    'data03b-scallion': r'(?:onions?, spring|green onion).*raw',
    'data03b-sugar': r'^sugars?, granulated',
    'data03b-tofu': r'^tofu, raw',
    'data03b-tomato': r'^tomatoes?,.*raw',
}
UNKNOWN = {'data03-water', 'data03b-cooking-oil', 'data03b-rice-vinegar',
           'data03b-salt', 'data03b-sugar', 'data03b-tofu'}
NUTRIENTS = {1003: 'protein', 1004: 'fat', 1005: 'carbs', 1008: 'kcal', 2047: 'kcal', 2048: 'kcal'}
REFERENCE_SELECTIONS = {
    'data03-water': ('174158', 'Nước không phụ gia'),
    'data03b-button-mushroom': ('169251', 'Nấm mỡ trắng'),
    'data03b-carrot': ('2258586', 'Cà rốt trưởng thành sống'),
    'data03b-cooking-oil': ('171411', 'Dầu đậu nành'),
    'data03b-cucumber': ('2346406', 'Dưa chuột giữ vỏ sống'),
    'data03b-salt': ('173468', 'Muối ăn'),
    'data03b-scallion': ('170005', 'Hành lá gồm phần trắng và lá xanh'),
    'data03b-sugar': ('169655', 'Đường trắng dạng hạt'),
    'data03b-tofu': ('172476', 'Đậu phụ regular calcium sulfate'),
    'data03b-tomato': ('170457', 'Cà chua đỏ chín sống'),
}
REFERENCE_FILES = ('reference-definitions.pending.json', 'recipe-normalization.pending.json', 'conversions.pending.json')

def content_sha(value):
    return hashlib.sha256(json.dumps(value, ensure_ascii=False, sort_keys=True, separators=(',', ':'), allow_nan=False).encode('utf-8')).hexdigest()

def prepare_reference_review(mapping_path, recipe_paths, directory, portion_archive=None):
    """Prepare proposals only. Owner selections never imply source/mapping approval."""
    directory = Path(directory)
    if any((directory / name).exists() for name in REFERENCE_FILES):
        raise FileExistsError('Reference proposal collision; originals are never overwritten')
    source = json.loads(Path(mapping_path).read_text(encoding='utf-8'))
    validate(source)
    if any(m['status'] != 'PENDING' for m in source['mappings']):
        raise ValueError('Preparation requires the preserved PENDING candidate baseline')
    definitions = []
    for key, (fdc, name) in REFERENCE_SELECTIONS.items():
        matches = [m for m in source['mappings'] if m['ingredientKey'] == key and m['fdcId'] == fdc]
        if len(matches) != 1:
            raise ValueError('Missing or ambiguous Owner-selected candidate')
        candidate = copy.deepcopy(matches[0])
        definitions.append(dict(ingredientKey=key, referenceVersion='data05-reference-v1', canonicalName=name,
            selectedFdcId=fdc, proposedIngredientKey='data05-ref-' + key.removeprefix('data03b-').removeprefix('data03-') + '-v1',
            status='PENDING', selectionStatus='OWNER_SELECTED_CANDIDATE', referenceBasis='ESTIMATED_REFERENCE',
            sourceReview=dict(status='PENDING', reviewedBy=None, reviewedAt=None, evidence=[]),
            mappingReview=dict(status='PENDING', reviewedBy=None, reviewedAt=None, evidence=[]),
            stateReview=dict(status='PENDING', originalState=candidate['ingredientState'],
                proposedState='RAW' if candidate['ingredientState']=='RAW' and candidate['state']=='RAW' else None,
                rationale='Đề xuất trạng thái đầu vào theo định nghĩa; chưa phê duyệt, không đổi state trong DB'),
            conditions=['Chỉ áp dụng định nghĩa tham chiếu, không đại diện mọi sản phẩm thị trường',
                        'Xác nhận phần ăn được, sơ chế và vai trò trong recipe trước khi duyệt'],
            conditional=key=='data03b-tofu',
            limitation='Đậu phụ phải đúng regular calcium sulfate; nếu recipe không phù hợp thì giữ Pending' if key=='data03b-tofu' else 'Dữ liệu dinh dưỡng là tham chiếu để ước tính, không đo món đã nấu',
            sourceRecordSha256=content_sha(candidate), sourceRecord=candidate))
    definition_doc=dict(task='DATA-05', schemaVersion=1, mode='REFERENCE_REVIEW_ONLY', status='PENDING',
        sourceMappingSha256=sha(mapping_path), definitions=definitions,
        unresolved=[dict(ingredientKey=k,status='PENDING') for k in ('data03-hmong-mustard-greens','data03b-pumpkin','data03b-rice-vinegar')],
        eligibleForStagingApply=False)
    conversion_doc=dict(task='DATA-05', schemaVersion=1, mode='REFERENCE_REVIEW_ONLY',status='PENDING',
        definitionsSha256=content_sha(definition_doc), conversions=[dict(ingredientKey=key,selectedFdcId=REFERENCE_SELECTIONS[key][0],
            referenceVersion='data05-reference-v1',status='PENDING',gramsPerMl=None,source=None,
            reviewedBy=None,reviewedAt=None,conditions=None,
            reason='Chưa duyệt nguồn và điều kiện g/mL; không mặc định mật độ hoặc suy từ cup/spoon')
            for key in ('data03-water','data03b-cooking-oil')])
    if portion_archive:
        receipt=json.loads(Path(str(portion_archive)+'.receipt.json').read_text(encoding='utf-8'))
        if receipt.get('type')!='SR_LEGACY' or receipt.get('sha256')!=sha(portion_archive) or receipt not in source['sources']:
            raise ValueError('Portion archive does not match source baseline')
        portions=list(rows(portion_archive,'food_portion.csv',['id','fdc_id','amount','gram_weight','measure_unit_id','modifier']))
        for c in conversion_doc['conversions']:
            c['sourceObservations']=[dict(status='OBSERVED_NOT_APPROVED',table='food_portion.csv',
                archiveSha256=receipt['sha256'],sourceUrl='https://fdc.nal.usda.gov/food-details/'+c['selectedFdcId'],
                raw=portion,unitDefinitionStatus='MODIFIER_REQUIRES_REVIEW') for portion in portions if portion['fdc_id']==c['selectedFdcId']]
    recipes, bindings = [], []
    selected={d['ingredientKey']:d for d in definitions}
    seen=set()
    for path in recipe_paths:
        doc=json.loads(Path(path).read_text(encoding='utf-8-sig'))
        bindings.append(dict(sourceFile=Path(path).name,sha256=sha(path),sourceName=doc.get('sourceName'),sourceUrl=doc.get('sourceUrl'),license=doc.get('license')))
        for recipe in doc['recipes']:
            if recipe['key'] in seen:raise ValueError('Duplicate source recipe key')
            seen.add(recipe['key'])
            serving=Decimal(str(recipe['servings']))
            if not serving.is_finite() or serving<=0 or serving>=Decimal('100000000') or serving.as_tuple().exponent < -4:
                raise ValueError('Recipe yield outside DECIMAL(12,4)')
            if not recipe['lines'] or not recipe['steps'] or any(not isinstance(s,str) or not s.strip() for s in recipe['steps']):
                raise ValueError('Invalid original recipe')
            ingredient_keys=set()
            for line in recipe['lines']:
                q=scalar(str(line['quantity']))
                if q is None or Decimal(q)<=0 or line['unit'] not in ('G','KG','ML','L','PIECE') or line['ingredientKey'] in ingredient_keys:
                    raise ValueError('Invalid original recipe line')
                ingredient_keys.add(line['ingredientKey'])
            after=copy.deepcopy(recipe);after['key']=recipe['key']+'-data05-reference-v1';after['title']=recipe['title']+' [tham chiếu USDA — đề xuất]'
            changes=[]
            for before,line in zip(recipe['lines'],after['lines']):
                definition=selected.get(before['ingredientKey'])
                if definition:
                    line['ingredientKey']=definition['proposedIngredientKey']
                changes.append(dict(originalIngredientKey=before['ingredientKey'],before=copy.deepcopy(before),after=copy.deepcopy(line),
                    proposedState=definition['stateReview']['proposedState'] if definition else None,
                    canonicalName=definition['canonicalName'] if definition else None,
                    gramProposal=str(before['quantity']) if before['unit']=='G' else str(__import__('decimal').Decimal(str(before['quantity']))*1000) if before['unit']=='KG' else None,
                    status='PENDING',roleReview='REQUIRES_RECIPE_REVIEW',
                    reason='Đề xuất phiên bản tách biệt, không sửa recipe gốc; state/role/conversion chưa được duyệt'))
            recipes.append(dict(originalKey=recipe['key'],proposedVersionKey=after['key'],status='PENDING',
                originalSha256=content_sha(recipe),original=copy.deepcopy(recipe),proposed=after,
                changes=changes,sourceBinding=bindings[-1],assumptions='Nước nấu/hấp chưa được tự loại trừ hoặc coi là lượng ăn được',eligibleForStagingApply=False))
    recipe_doc=dict(task='DATA-05',schemaVersion=1,mode='REFERENCE_REVIEW_ONLY',status='PENDING',
        definitionsSha256=content_sha(definition_doc),sourceFiles=bindings,recipes=recipes,eligibleForStagingApply=False)
    # No output is written before all source documents/identities have been validated.
    for filename,value in zip(REFERENCE_FILES,(definition_doc,recipe_doc,conversion_doc)):write_new(directory/filename,value)
    return dict(mode='REFERENCE_REVIEW_ONLY',definitions=len(definitions),recipes=len(recipes),conversions=2,
                approved=0,eligibleForStagingApply=False,databaseAccess=False)

def sha(path):
    h = hashlib.sha256()
    with Path(path).open('rb') as f:
        for chunk in iter(lambda: f.read(1024 * 1024), b''):
            h.update(chunk)
    return h.hexdigest()

def write_new(path, value):
    path = Path(path)
    path.parent.mkdir(parents=True, exist_ok=True)
    with path.open('x', encoding='utf-8', newline='\n') as f:
        json.dump(value, f, ensure_ascii=False, indent=2)
        f.write('\n')

def acquire(kind, directory):
    label, release, url = SOURCES[kind]
    directory = Path(directory)
    directory.mkdir(parents=True, exist_ok=True)
    target = directory / Path(urllib.parse.urlparse(url).path).name
    # Exclusive file: collision is an error; failed downloads are never reused.
    with target.open('xb') as out:
        request = urllib.request.Request(url, headers={'User-Agent': 'FoodAI-DATA05-offline-pilot/1.0'})
        with urllib.request.urlopen(request, timeout=60) as response:
            final = urllib.parse.urlparse(response.url)
            if final.scheme != 'https' or final.hostname != 'fdc.nal.usda.gov':
                raise ValueError('Non-USDA redirect')
            size = 0
            for chunk in iter(lambda: response.read(1024 * 1024), b''):
                size += len(chunk)
                if size > 100 * 1024 * 1024:
                    raise ValueError('Archive download size exceeded')
                out.write(chunk)
    inspect_zip(target)
    receipt = dict(type=kind, release=release, releaseLabel=label, downloadUrl=url,
                   downloadedAt=datetime.now(timezone.utc).isoformat(), archive=target.name,
                   sha256=sha(target), checksumOrigin='LOCALLY_COMPUTED',
                   officialChecksumStatus='NOT_VERIFIED', license='CC0-1.0')
    write_new(str(target) + '.receipt.json', receipt)
    return receipt

def inspect_zip(path):
    with zipfile.ZipFile(path) as archive:
        members = archive.infolist()
        seen = set()
        total = 0
        if len(members) > 200:
            raise ValueError('Archive member limit')
        for m in members:
            p = PurePosixPath(m.filename)
            folded = m.filename.casefold()
            if (p.is_absolute() or '..' in p.parts or '\\' in m.orig_filename or '\x00' in m.orig_filename or ':' in m.filename
                    or folded in seen or stat.S_ISLNK(m.external_attr >> 16)):
                raise ValueError('Unsafe archive member')
            seen.add(folded)
            total += m.file_size
            if m.file_size > 500 * 1024 * 1024 or total > 1024 * 1024 * 1024:
                raise ValueError('Expanded archive limit')
        return [m.filename for m in members]

def rows(path, filename, required):
    members = inspect_zip(path)
    matches = [m for m in members if PurePosixPath(m).name == filename]
    if len(matches) != 1:
        raise ValueError('Missing or ambiguous CSV: ' + filename)
    with zipfile.ZipFile(path) as z, z.open(matches[0]) as f:
        # UTF-8 decodes ASCII too; strict mode never replaces malformed bytes.
        reader = csv.DictReader(io.TextIOWrapper(f, encoding='utf-8-sig', errors='strict', newline=''))
        if not reader.fieldnames or len(set(reader.fieldnames)) != len(reader.fieldnames) or not set(required) <= set(reader.fieldnames):
            raise ValueError('CSV schema mismatch: ' + filename)
        for row in reader:
            if None in row:
                raise ValueError('Malformed CSV row')
            yield row

def scalar(raw, qualifier=None):
    if qualifier not in (None, '', '0', '0.0'):
        return None
    if raw is None or raw == '':
        return None
    try:
        value = Decimal(raw)
    except InvalidOperation as e:
        raise ValueError('Invalid nutrient amount') from e
    if not value.is_finite() or value < 0 or value >= Decimal('1000000000000') or value.as_tuple().exponent < -6:
        raise ValueError('Nutrient outside DECIMAL(18,6)')
    return str(value)

def unique_rows(path, filename, required, key):
    """Reject identity ambiguity before filtering or materializing dictionaries."""
    seen = set()
    for row in rows(path, filename, required):
        identifier = row.get(key)
        if not isinstance(identifier, str) or not re.fullmatch(r'[1-9][0-9]*', identifier):
            raise ValueError('Invalid ' + filename + ' CSV identifier')
        if identifier in seen:
            raise ValueError('Duplicate ' + filename + ' CSV identifier')
        seen.add(identifier)
        yield row

def extract(archives, output, supporting=None):
    sources, candidates = [], []
    for kind, path in archives:
        path = Path(path)
        receipt = json.loads(Path(str(path) + '.receipt.json').read_text(encoding='utf-8'))
        if kind not in ('FOUNDATION', 'SR_LEGACY') or receipt['sha256'] != sha(path) or receipt['downloadUrl'] != SOURCES[kind][2] or receipt['type'] != kind:
            raise ValueError('Source receipt mismatch')
        sources.append(receipt)
        available = inspect_zip(path)
        nutrient_path = path if any(PurePosixPath(m).name == 'nutrient.csv' for m in available) else supporting
        if not nutrient_path:
            raise ValueError('Official supporting nutrient definitions required')
        if Path(nutrient_path) != path:
            support_receipt = json.loads(Path(str(nutrient_path) + '.receipt.json').read_text(encoding='utf-8'))
            if support_receipt['sha256'] != sha(nutrient_path) or support_receipt['type'] != 'SUPPORTING' or support_receipt['downloadUrl'] != SOURCES['SUPPORTING'][2]:
                raise ValueError('Supporting receipt mismatch')
            if support_receipt not in sources:
                sources.append(support_receipt)
        units = {int(r['id']): r['unit_name'].upper() for r in unique_rows(nutrient_path, 'nutrient.csv', ['id', 'unit_name'], 'id')}
        foods = {}
        expected = 'foundation_food' if kind == 'FOUNDATION' else 'sr_legacy_food'
        for r in unique_rows(path, 'food.csv', ['fdc_id', 'data_type', 'description'], 'fdc_id'):
            keys = [k for k, pattern in PATTERNS.items() if re.search(pattern, r['description'], re.I)]
            if keys and r['data_type'] == expected:
                foods[r['fdc_id']] = (r, keys, [])
        for r in rows(path, 'food_nutrient.csv', ['fdc_id', 'nutrient_id', 'amount']):
            if r['fdc_id'] in foods and int(r['nutrient_id']) in NUTRIENTS:
                foods[r['fdc_id']][2].append(r)
        for fdc_id, (food, keys, nutrients) in foods.items():
            for key in keys:
                energy = 1008 if kind == 'SR_LEGACY' else (2048 if any(int(n['nutrient_id']) == 2048 for n in nutrients) else 2047)
                selected, issues = {}, []
                for nid in (energy, 1003, 1004, 1005):
                    records = [n for n in nutrients if int(n['nutrient_id']) == nid]
                    unit = units.get(nid)
                    if len(records) > 1 or unit != ('KCAL' if nid == energy else 'G'):
                        issues.append('DUPLICATE_OR_UNIT:' + str(nid))
                        value = None
                    else:
                        try:
                            raw = records[0] if records else None
                            value = scalar(raw['amount'], raw.get('loq')) if raw else None
                            # CSV has no explicit LOQ column in this release. A Foundation zero
                            # needs qualifier review, not an assumption that it is measured zero.
                            if raw and (raw.get('footnote', '').strip() or
                                        (kind == 'FOUNDATION' and value is not None and Decimal(value) == 0 and 'loq' not in raw)):
                                issues.append('QUALIFIER_REVIEW:' + str(nid)); value = None
                        except ValueError:
                            issues.append('INVALID_AMOUNT:' + str(nid)); value = None
                    selected[NUTRIENTS[nid]] = value
                candidates.append(dict(ingredientKey=key, ingredientState='UNKNOWN' if key in UNKNOWN else 'RAW',
                    status='PENDING', reason='Exact identity, edible part and processing require human review; no approval inferred from search',
                    fdcId=fdc_id, description=food['description'], dataType=kind, release=receipt['release'],
                    publicationDate=food.get('publication_date') or None, basisGrams='100', state='RAW' if re.search(r'\braw\b', food['description'], re.I) else 'UNKNOWN',
                    energyMethod={1008:'LEGACY',2047:'ATWATER_GENERAL',2048:'ATWATER_SPECIFIC'}[energy],
                    nutrients=selected, rawNutrients=nutrients, nutrientUnits={str(n):units.get(n) for n in (energy,1003,1004,1005)},
                    archiveSha256=receipt['sha256'], retrievedAt=receipt['downloadedAt'], issues=issues,
                    sourceUrl='https://fdc.nal.usda.gov/food-details/' + fdc_id))
    document = dict(task='DATA-05', sources=sources, mappings=candidates,
                    inventory=[dict(ingredientKey=k, status='PENDING', candidateCount=sum(c['ingredientKey']==k for c in candidates)) for k in PATTERNS])
    write_new(output, document)
    return document

def validate(document):
    if document.get('task') != 'DATA-05' or not isinstance(document.get('mappings'), list):
        raise ValueError('Invalid DATA-05 document')
    for m in document['mappings']:
        if m['status'] not in ('PENDING','APPROVED','REJECTED') or m['ingredientKey'] not in PATTERNS or not re.fullmatch(r'[1-9][0-9]*', m['fdcId']):
            raise ValueError('Invalid mapping')
        for value in m['nutrients'].values():
            scalar(value)
    return {'mode':'OFFLINE_DRY_RUN', 'mappings':len(document['mappings']),
            'approved':sum(m['status']=='APPROVED' for m in document['mappings']), 'databaseAccess':False}

def java_cli(mode, document, authorization=None, receipt=None, rollback=None):
    repo = Path(__file__).resolve().parents[2]
    document = Path(document).resolve()
    if mode != '--validate':
        if not authorization or not receipt or not rollback:
            raise ValueError('Explicit private authorization and new receipt/rollback paths required')
        auth = json.loads(Path(authorization).read_text(encoding='utf-8'))
        if (auth.get('approved') is not True or auth.get('task') != 'DATA-05'
                or auth.get('operation') != mode or auth.get('subsetSha256') != sha(document)):
            raise ValueError('Authorization rejected before launching Java')
    cp = repo / 'backend/target/local-runtime-classpath.txt'
    if not cp.is_file():
        raise ValueError('Compiled backend and explicit runtime classpath required')
    classpath = str(repo / 'backend/target/classes') + __import__('os').pathsep + cp.read_text(encoding='utf-8-sig').strip()
    cmd = ['java', '--class-path', classpath, str(repo / 'Database/tools/Data05NutritionImport.java'), mode, str(document)]
    if mode != '--validate':cmd += [str(Path(p).resolve()) for p in (authorization,receipt,rollback)]
    completed = subprocess.run(cmd, capture_output=True, text=True, timeout=90)
    # Sanitized fixed status; never relay third-party exceptions or JDBC/credential output.
    if completed.returncode:
        raise ValueError('Java DATA05 validation/authorization/guard failed; no automatic retry')
    return dict(mode=mode, javaExit=0, execution='EXPLICIT', output='See scoped receipt' if mode!='--validate' else 'OFFLINE_VALIDATED')

def validate_reference_review(directory):
    """Delegate to pure Java validation; never route these documents into apply."""
    repo=Path(__file__).resolve().parents[2]
    paths=[Path(directory)/name for name in REFERENCE_FILES]
    defs,recipes,conversions=[json.loads(p.read_text(encoding='utf-8')) for p in paths]
    baseline=repo/'Database/data/data05/mappings.pending.json'
    if defs['sourceMappingSha256']!=sha(baseline):raise ValueError('Source candidate baseline drift')
    candidates=json.loads(baseline.read_text(encoding='utf-8'))['mappings']
    for d in defs['definitions']:
        matches=[c for c in candidates if c['ingredientKey']==d['ingredientKey'] and c['fdcId']==d['selectedFdcId']]
        if len(matches)!=1 or d['sourceRecord']!=matches[0]:raise ValueError('Source record baseline drift')
    known={p.name:p for p in (repo/'Database/data/data03/sapa-pilot.json',repo/'Database/data/data03b/authored-pilot.json')}
    if len(recipes['sourceFiles'])!=len(known) or {b['sourceFile'] for b in recipes['sourceFiles']}!=set(known):
        raise ValueError('Recipe source bindings incomplete or duplicated')
    originals={}
    for binding in recipes['sourceFiles']:
        if binding['sourceFile'] not in known or sha(known[binding['sourceFile']])!=binding['sha256']:
            raise ValueError('Recipe baseline drift')
        for r in json.loads(known[binding['sourceFile']].read_text(encoding='utf-8-sig'))['recipes']:
            if r['key'] in originals:raise ValueError('Duplicate original recipe')
            originals[r['key']]=(r,binding)
    if len(recipes['recipes'])!=len(originals) or {r['originalKey'] for r in recipes['recipes']}!=set(originals):
        raise ValueError('Recipe proposal inventory drift')
    for r in recipes['recipes']:
        original,binding=originals[r['originalKey']]
        if r['original']!=original or r['sourceBinding']!=binding:raise ValueError('Original recipe baseline drift')
    cp=repo/'backend/target/local-runtime-classpath.txt'
    if not cp.is_file():raise ValueError('Compiled backend/runtime classpath required')
    classpath=str(repo/'backend/target/classes')+__import__('os').pathsep+cp.read_text(encoding='utf-8-sig').strip()
    run=subprocess.run(['java','--class-path',classpath,str(repo/'Database/tools/Data05NutritionImport.java'),'--validate-reference-review',*[str(p.resolve()) for p in paths]],capture_output=True,text=True,timeout=60)
    if run.returncode:raise ValueError('Offline reference validation blocked; no retry/apply fallback')
    return json.loads(run.stdout)

def main():
    p = argparse.ArgumentParser(description=__doc__)
    modes = p.add_mutually_exclusive_group(required=True)
    modes.add_argument('--acquire', choices=SOURCES)
    modes.add_argument('--extract', action='store_true')
    modes.add_argument('--dry-run', type=Path)
    modes.add_argument('--java-validate', type=Path)
    modes.add_argument('--inspect-staging', type=Path)
    modes.add_argument('--apply', type=Path)
    modes.add_argument('--prepare-reference-review', action='store_true')
    modes.add_argument('--validate-reference-review', type=Path)
    p.add_argument('--authorization', type=Path)
    p.add_argument('--receipt', type=Path)
    p.add_argument('--rollback-draft', type=Path)
    p.add_argument('--directory', type=Path)
    p.add_argument('--foundation', type=Path)
    p.add_argument('--sr-legacy', type=Path)
    p.add_argument('--supporting', type=Path)
    p.add_argument('--portion-archive', type=Path)
    p.add_argument('--output', type=Path)
    args = p.parse_args()
    if args.prepare_reference_review:
        if not args.directory:p.error('--directory required')
        repo=Path(__file__).resolve().parents[2]
        print(json.dumps(prepare_reference_review(repo/'Database/data/data05/mappings.pending.json',
            [repo/'Database/data/data03/sapa-pilot.json',repo/'Database/data/data03b/authored-pilot.json'],args.directory,args.portion_archive)))
    elif args.validate_reference_review:
        print(json.dumps(validate_reference_review(args.validate_reference_review)))
    elif args.acquire:
        if not args.directory: p.error('--directory required')
        print(json.dumps(acquire(args.acquire,args.directory)))
    elif args.extract:
        pairs = [(k,v) for k,v in [('FOUNDATION',args.foundation),('SR_LEGACY',args.sr_legacy)] if v]
        if not pairs or not args.output: p.error('archive and --output required')
        result=extract(pairs,args.output,args.supporting)
        print(json.dumps(validate(result)))
    elif args.dry_run:
        print(json.dumps(validate(json.loads(args.dry_run.read_text(encoding='utf-8')))))
    else:
        mode, document = ('--validate',args.java_validate) if args.java_validate else (('--apply',args.apply) if args.apply else ('--inspect-staging',args.inspect_staging))
        print(json.dumps(java_cli(mode,document,args.authorization,args.receipt,args.rollback_draft)))

if __name__ == '__main__':
    main()
