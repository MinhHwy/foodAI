"""Offline DATA06 preparation. No network, DB, approvals or in-place DATA05 edits."""
import argparse,copy,importlib.util,json,re,unicodedata
from pathlib import Path

HERE=Path(__file__).resolve().parent;REPO=HERE.parents[1]
spec=importlib.util.spec_from_file_location('data05',HERE/'data05_nutrition.py')
usda=importlib.util.module_from_spec(spec);spec.loader.exec_module(usda)
def normalized(value):return ' '.join(unicodedata.normalize('NFKC',value).casefold().split())
def validate_targets(targets):
    keys=set();aliases={}
    for target in targets:
        key=target['ingredientKey']
        if key in keys:raise ValueError('Duplicate ingredient key')
        keys.add(key)
        if not target['nameVi'] or not target['nameEn'] or target['state'] not in ('RAW','COOKED','UNKNOWN'):raise ValueError('Incomplete definition')
        for alias in target['aliases']:
            token=normalized(alias)
            if not token:raise ValueError('Blank alias')
            if token in aliases and aliases[token]!=key:raise ValueError('Ambiguous alias: '+token)
            aliases[token]=key
    return aliases
def targets_from_requirement(path):
    source=path.read_text(encoding='utf-8');targets=[]
    reuse={'white button mushroom':'data03b-button-mushroom','carrot':'data03b-carrot','cucumber with peel':'data03b-cucumber','scallion':'data03b-scallion','red tomato':'data03b-tomato','pumpkin':'data03b-pumpkin','Hmong mustard greens':'data03-hmong-mustard-greens','plain water':'data03-water','soybean oil':'data03b-cooking-oil','table salt':'data03b-salt','granulated sugar':'data03b-sugar','tofu regular calcium sulfate':'data03b-tofu','rice vinegar':'data03b-rice-vinegar'}
    processed={'white rice','brown rice','glutinous rice','rice noodles','rice noodles flat','rice paper','white bread','oats','wheat flour','rice flour','tapioca starch','canna starch noodles','dry soybean','dry mung bean','dry black bean','adzuki bean','white bean','chickpea','lentil','tofu regular calcium sulfate','table salt','granulated sugar'}
    for line in source.splitlines():
        if not re.match(r'\| [A-J] ',line):continue
        _,group,items,_=line.split('|')
        for item in items.strip().rstrip('.').split('; '):
            vi,en=item.strip().split('—');slug=re.sub('[^a-z]+','-',en.lower()).strip('-')
            state='COOKED' if en.startswith('cooked ') else 'UNKNOWN' if en in processed or group.strip().startswith('J ') else 'RAW'
            key=reuse.get(en,'data03b-bulk-'+slug)
            targets.append(dict(ingredientKey=key,nameVi=vi,nameEn=en,aliases=[vi,en],group=group.strip(),state=state,
                ediblePortion='Review edible tissue, peel/skin/bone/seed inclusion against exact source record',
                priority=1 if en in reuse else 2,priorityEvidence='Existing recipe ingredient/reference review' if en in reuse else 'Owner-approved Vietnamese staple target list; dish recipe equivalence not inferred',
                status='PENDING',approved=False))
    if len(targets)!=150:raise ValueError('Expected 150 target definitions')
    validate_targets(targets);return targets
def pattern(target):
    # Shortlist only: unordered word boundary matching, never an equivalence approval.
    words=[w for w in re.findall('[a-z]+',target['nameEn'].lower()) if w not in ('with','without','whole','regular','dry','cooked','raw')]
    return ''.join(r'(?=.*\b'+re.escape(w)+r's?\b)' for w in words)+'.*'
def enrich_review(pack,targets,document):
    for row in pack['inventory']:
        target=next(t for t in targets if t['ingredientKey']==row['ingredientKey'])
        row['target']=target
        candidates=[c for c in document['mappings'] if c['ingredientKey']==row['ingredientKey']]
        candidates.sort(key=lambda c:(bool(c['issues']),c['state']!=target['state'],c['dataType']!='FOUNDATION',len(c['description']),int(c['fdcId'])))
        fields=['fdcId','description','dataType','release','state','basisGrams','energyMethod','nutrients','nutrientUnits','issues','sourceUrl','archiveSha256','retrievedAt','publicationDate']
        row['shortlist']=[{k:c[k] for k in fields} for c in candidates[:3]]
        row['shortlistIsApproval']=False
    pack['carryOverPending']=[dict(ingredientKey=k,status='PENDING',reason='DATA05 decision/state/conversion not resolved by name search') for k in ['data03-water','data03b-cooking-oil','data03b-salt','data03b-sugar','data03b-tofu','data03-hmong-mustard-greens','data03b-pumpkin','data03b-rice-vinegar']]
    return pack
def build(directory,archives,support,requirement):
    directory.mkdir(parents=True,exist_ok=False)
    targets=targets_from_requirement(requirement)
    usda.PATTERNS={t['ingredientKey']:pattern(t) for t in targets}
    usda.UNKNOWN={t['ingredientKey'] for t in targets if t['state']=='UNKNOWN'}
    document=usda.extract(archives,directory/'mappings.pending.json',support)
    inventory=[]
    for target in targets:
        candidates=[c for c in document['mappings'] if c['ingredientKey']==target['ingredientKey']]
        clean=[c for c in candidates if not c['issues'] and c['state']==target['state'] and c['state']!='UNKNOWN']
        status='EVIDENCE_CANDIDATE' if clean else 'NEEDS_CONFIRMATION' if candidates else 'UNMATCHED'
        inventory.append(dict(ingredientKey=target['ingredientKey'],status=status,candidateCount=len(candidates),cleanStateCandidates=len(clean),approved=False,
            reason='Candidate requires identity/species/edible-part review; similarity is not approval'))
    ordered=sorted(targets,key=lambda t:(t['priority'],t['ingredientKey']))
    batches=[dict(batchId='DATA06-%02d'%(i//15+1),ingredientKeys=[t['ingredientKey'] for t in ordered[i:i+15]],approved=False) for i in range(0,150,15)]
    summary={status:sum(i['status']==status for i in inventory) for status in ['EVIDENCE_CANDIDATE','NEEDS_CONFIRMATION','UNMATCHED']}
    pack=dict(task='DATA-06',approved=False,totalTargets=150,summary=summary,batches=batches,inventory=inventory,
        sources=document['sources'],mappingSha256=usda.sha(directory/'mappings.pending.json'),approvedMappings=0,
        protectedPilotSubsetSha256='6aa0d405e902d98918f317a9b9a1ae17fb56deb427c733300dbd38671d9d1e41',
        limitation='No equivalence approval, catalog inventory SELECT or DB import performed. Eight carry-over mappings remain subject to Owner review.')
    catalog=REPO/'Database/catalog/catalog-input.pending.json'
    pack['yoloPriorityContext']=dict(sourcePath='Database/catalog/catalog-input.pending.json',sha256=usda.sha(catalog),labels=[r['label'] for r in json.loads(catalog.read_text(encoding='utf-8-sig'))],
        limitation='Labels inform research priority, not verified recipes or ingredient quantities. Existing recipe ingredients are tier1; rice/flour/protein staples tier2.')
    enrich_review(pack,targets,document)
    usda.write_new(directory/'targets.json',dict(task='DATA-06',targets=targets))
    usda.write_new(directory/'review-pack.json',pack)
    previous=json.loads((REPO/'Database/data/data05/conversions.pending.json').read_text(encoding='utf-8'))
    previous.update(task='DATA-06',status='PENDING',sourceArtifactSha256=usda.sha(REPO/'Database/data/data05/conversions.pending.json'))
    usda.write_new(directory/'conversions.pending.json',previous)
    return pack
def export_approved(directory,decisions,output,receipt_pin=None,definitions=None,approved_subset=None,proposal=None):
    """Pure export after one consolidated Owner decision; Java strict validation still required."""
    # Trust pin is an explicit Owner-controlled invocation input, not read from the payload.
    if not receipt_pin or not re.fullmatch('[0-9a-f]{64}',receipt_pin) or usda.sha(decisions)!=receipt_pin:
        raise ValueError('Externally supplied Owner receipt pin required')
    if not all([definitions,approved_subset,proposal]):raise ValueError('Bound approval artifacts required')
    receipt=json.loads(decisions.read_text(encoding='utf-8'))
    if receipt.get('task')!='DATA-06' or type(receipt.get('schemaVersion')) is not int or receipt.get('schemaVersion')!=1 or receipt.get('operation')!='FINAL_MAPPING_APPROVAL' or receipt.get('approved') is not True:
        raise ValueError('Invalid final approval receipt')
    for field,path in [('definitionsSha256',definitions),('subsetSha256',approved_subset),('proposalSha256',proposal)]:
        if receipt.get(field)!=usda.sha(path):raise ValueError('Approval artifact tampered')
    full=json.loads(approved_subset.read_text(encoding='utf-8'));defs=json.loads(definitions.read_text(encoding='utf-8'));proposed=json.loads(proposal.read_text(encoding='utf-8'))
    if full.get('task')!='DATA-06' or full.get('approved') is not True or full.get('nutritionSubset',{}).get('mappingBasis')!='ESTIMATED_REFERENCE':raise ValueError('No EXACT_REFERENCE fallback')
    allowed=receipt.get('approvedKeys',[])
    rows=full['nutritionSubset']['mappings'];ingredients=full['ingredients']
    if not allowed or len(allowed)!=len(set(allowed)):raise ValueError('Duplicate/empty authority')
    for actual in [[r['ingredientKey'] for r in rows],[i['key'] for i in ingredients],[d['ingredientKey'] for d in defs['definitions']]]:
        if len(actual)!=len(set(actual)) or set(actual)!=set(allowed):raise ValueError('Subset membership mismatch')
    eligible={r['ingredientKey'] for r in proposed['mappings'] if r['dataEligibility']=='SOURCE_ELIGIBLE_PROPOSAL'}
    if not set(allowed)<=eligible or len({r['fdcId'] for r in rows})!=len(rows):raise ValueError('HOLD/outside subset or duplicate FDC')
    if any(r.get('status')!='APPROVED' for r in rows):raise ValueError('Unapproved row')
    proposed_rows={r['ingredientKey']:r for r in proposed['mappings']}
    definitions_by_key={d['ingredientKey']:d for d in defs['definitions']};ingredients_by_key={i['key']:i for i in ingredients}
    for row in rows:
        key=row['ingredientKey'];definition=definitions_by_key[key]
        if row.get('referenceDefinition')!=definition or definition.get('ingredientDefinition')!=ingredients_by_key[key]:raise ValueError('Definition/alias tampering')
        for field in ['ingredientKey','fdcId','dataType','release','sourceUrl','archiveSha256','energyMethod','basisGrams','state','nutrientUnits','nutrients','rawNutrients','retrievedAt','publicationDate']:
            if row.get(field)!=proposed_rows[key].get(field):raise ValueError('Proposal source/state tampering')
    pack=json.loads((directory/'review-pack.json').read_text(encoding='utf-8'))
    keys=[k for b in pack['batches'] for k in b['ingredientKeys']]
    if len(keys)!=len(set(keys)) or not set(allowed)<=set(keys):raise ValueError('Invalid batch partition')
    target_map={t['ingredientKey']:t for t in json.loads((directory/'targets.json').read_text(encoding='utf-8'))['targets']}
    validate_targets([dict(ingredientKey=i['key'],nameVi=i['nameVi'],nameEn=target_map[i['key']]['nameEn'],aliases=i['aliases'],state=i['state']) for i in ingredients])
    documents=[]
    for batch in pack['batches']:
        selected=[r for r in rows if r['ingredientKey'] in batch['ingredientKeys']]
        if not selected:continue
        doc=copy.deepcopy(full);doc['nutritionSubset']['mappings']=selected;doc['ingredients']=[i for i in ingredients if i['key'] in batch['ingredientKeys']];doc['batchId']=batch['batchId']
        documents.append((batch['batchId'],doc))
    output.mkdir(parents=True,exist_ok=False);exports=[]
    for batch_id,doc in documents:
        file=output/(batch_id+'.json');usda.write_new(file,doc);exports.append(dict(path=file.name,sha256=usda.sha(file),entries=len(doc['ingredients'])))
    usda.write_new(output/'export-manifest.json',dict(task='DATA-06',batches=exports,approvalReceiptSha256=receipt_pin,databaseAccess=False,requiresJavaValidation=True))
    return exports

def main():
    parser=argparse.ArgumentParser();parser.add_argument('--archives',type=Path);parser.add_argument('--output',type=Path,required=True)
    parser.add_argument('--approved-decisions',type=Path);parser.add_argument('--catalog',type=Path)
    parser.add_argument('--receipt-sha256');parser.add_argument('--definitions',type=Path);parser.add_argument('--approved-subset',type=Path);parser.add_argument('--proposal',type=Path)
    args=parser.parse_args()
    if args.approved_decisions:
        if not args.catalog:parser.error('--catalog required')
        print(json.dumps(export_approved(args.catalog,args.approved_decisions,args.output,args.receipt_sha256,args.definitions,args.approved_subset,args.proposal)));return
    if not args.archives:parser.error('--archives required')
    a=args.archives
    archives=[(k,a/Path(usda.SOURCES[k][2]).name) for k in ['FOUNDATION','SR_LEGACY']]
    pack=build(args.output,archives,a/Path(usda.SOURCES['SUPPORTING'][2]).name,REPO.parent/'work/DATA-06/01-requirement.md')
    print(json.dumps(dict(targets=150,batches=len(pack['batches']),summary=pack['summary'],approved=0,databaseAccess=False)))
if __name__=='__main__':main()
