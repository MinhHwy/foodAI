"""Small recipe CLI delegate/export. Offline is default; no HTTP, DB driver or credential fallback."""
from pathlib import Path
import argparse, hashlib, json, os, subprocess

REPO=Path(__file__).resolve().parents[2]
def sha(path):return hashlib.sha256(Path(path).read_bytes()).hexdigest()
def read(path):return json.loads(Path(path).read_text(encoding='utf-8'))
def write_new(path,value):
    with Path(path).open('x',encoding='utf-8') as f:json.dump(value,f,ensure_ascii=False,indent=2);f.write('\n')
def inspect_document(manifest,context):
    d=read(manifest);c=read(context)
    if d.get('task')!='DATA-07' or type(d.get('schemaVersion')) is not int or d['schemaVersion']!=1 or d.get('approved') is not False or d.get('status')!='PENDING_OWNER_RECIPE_APPROVAL':raise ValueError('Expected pending recipe document')
    if sha(context)!=d.get('catalogContextSha256') or len(c['ingredients'])!=77 or len(c['nutrition'])!=69:raise ValueError('Context mismatch')
    rows=d['recipes'];keys=[r['key'] for r in rows];titles=[r['title'].casefold().strip() for r in rows]
    if len(rows)!=25 or len(set(keys))!=25 or len(set(titles))!=25:raise ValueError('Recipe count/identity conflict')
    return d
def export(manifest,context,receipt,pin,out):
    doc=inspect_document(manifest,context);r=read(receipt)
    if not pin or len(pin)!=64 or sha(receipt)!=pin:raise ValueError('External Owner receipt pin required')
    if r.get('task')!='DATA-07' or r.get('operation')!='FINAL_RECIPE_APPROVAL' or r.get('approved') is not True or type(r.get('schemaVersion')) is not int or r['schemaVersion']!=1:raise ValueError('No final recipe approval')
    keys=[row['key'] for row in doc['recipes']];allowed=r.get('approvedKeys',[])
    if r.get('manifestSha256')!=sha(manifest) or r.get('catalogContextSha256')!=sha(context) or len(allowed)!=25 or set(allowed)!=set(keys):raise ValueError('Authority hash/membership conflict')
    # These are operation key lists, not substituted manifests. Java still validates full document and receipt.
    target=Path(out);target.mkdir(parents=True,exist_ok=False)
    for i in range(0,25,5):write_new(target/f'batch-{i//5+1}.json',dict(task='DATA-07',keys=keys[i:i+5],manifestSha256=sha(manifest),ownerReceiptSha256=pin,operationApproved=False))
    return 5
def delegate(mode,manifest,context,authorization=None,output=None,live_opt_in=False):
    inspect_document(manifest,context)
    if mode!='--validate':
        if not live_opt_in or not authorization or not output:raise ValueError('Explicit operation opt-in and permit required')
        auth=read(authorization)
        if auth.get('approved') is not True or auth.get('task')!='DATA-07' or auth.get('operation')!=mode:raise ValueError('Operation permit rejected')
    cp=str(REPO/'backend/target/classes')+os.pathsep+(REPO/'backend/target/local-runtime-classpath.txt').read_text(encoding='utf-8-sig').strip()
    command=['java','--class-path',cp,str(REPO/'Database/tools/Data07RecipeImport.java'),mode,str(manifest),str(context)]
    if mode!='--validate':command += [str(authorization),str(output)]
    return subprocess.run(command,check=False,timeout=120).returncode
def main():
    p=argparse.ArgumentParser();p.add_argument('action',choices=['validate','export','inspect-staging','apply','rollback']);p.add_argument('--manifest',type=Path,required=True);p.add_argument('--context',type=Path,required=True)
    p.add_argument('--receipt',type=Path);p.add_argument('--receipt-sha256');p.add_argument('--out',type=Path);p.add_argument('--authorization',type=Path);p.add_argument('--live-opt-in',action='store_true');a=p.parse_args()
    if a.action=='export':
        if not a.receipt or not a.out:p.error('Receipt and new output directory required')
        print('DATA07 batch key lists:',export(a.manifest,a.context,a.receipt,a.receipt_sha256,a.out));return 0
    return delegate('--'+a.action,a.manifest,a.context,a.authorization,a.out,a.live_opt_in)
if __name__=='__main__':
    try:raise SystemExit(main())
    except (ValueError,KeyError,OSError,subprocess.TimeoutExpired) as e:print('DATA07 BLOCKED:',type(e).__name__,'private details suppressed');raise SystemExit(2)
