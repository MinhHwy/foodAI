"""Offline price document gate and explicit Java delegate; no crawler or DB driver."""
from pathlib import Path
import argparse
import hashlib
import json
import os
import subprocess

REPO = Path(__file__).resolve().parents[2]

def sha(path):
    return hashlib.sha256(Path(path).read_bytes()).hexdigest()

def read(path):
    return json.loads(Path(path).read_text(encoding='utf-8'))

def inspect_document(document, context, registry=None):
    doc = read(document)
    if (doc.get('task') != ('FEATURE-COMPLETION-01' if doc.get('schemaVersion') == 3 else 'DATA-08') or type(doc.get('schemaVersion')) is not int
            or doc['schemaVersion'] not in (1, 2, 3) or doc.get('approved') is not False
            or doc.get('status') != 'PENDING_OWNER_PRICE_APPROVAL'
            or doc.get('region') != 'DN_PILOT' or doc.get('catalogContextSha256') != sha(context)):
        raise ValueError('Document scope/context rejected')
    if (doc['schemaVersion'] >= 2 and doc.get('pricingContract') != ('FC01_CHAIN_V1' if doc['schemaVersion'] == 3 else 'REC04_V1')
            or doc['schemaVersion'] == 1 and 'pricingContract' in doc):
        raise ValueError('Pricing contract/version rejected')
    if doc['schemaVersion'] == 3:
        if not registry or doc.get('chainRegistrySha256') != sha(registry) or doc.get('chains') != read(registry).get('chains'):
            raise ValueError('External chain registry pin required')
    elif registry or 'chains' in doc or 'chainRegistrySha256' in doc:
        raise ValueError('Legacy catalog cannot claim a chain registry')
    targets = doc.get('targets', [])
    if not 20 <= len(targets) <= 77 or len({t['ingredientKey'] for t in targets}) != len(targets):
        raise ValueError('Target inventory rejected')
    observations = doc.get('observations', [])
    if len(observations) > 231 or len({q['id'] for q in observations}) != len(observations):
        raise ValueError('Observation identity rejected')
    return doc

def authority(document, context, receipt, trusted_pin, *, recovery=False, registry=None):
    doc = inspect_document(document, context, registry)
    if not trusted_pin or len(trusted_pin) != 64 or sha(receipt) != trusted_pin:
        raise ValueError('External Owner approval pin required')
    approval = read(receipt)
    version = doc['schemaVersion']
    points = [q for q in doc.get('observations', []) if q.get('kind') == 'POINT'] if version == 1 else [
        q for q in doc.get('observations', []) if q.get('kind') in ('POINT', 'INTERVAL_SOURCE')
        and q.get('runtimeEligibility') == 'RUNTIME_ELIGIBLE_PROPOSAL']
    if version == 1 and any(q.get('costBasis') == 'PURCHASE_MASS_ESTIMATE' or q.get('runtimeEligibility') == 'CATALOG_ONLY'
                           or q.get('costBasis') not in (None, 'EDIBLE_VERIFIED') or 'sourcePolicySha256' in q for q in points):
        raise ValueError('CATALOG_ONLY: purchase basis not represented by runtime contract')
    if not points:
        raise ValueError('NO_APPROVED_QUOTES')
    ids = [q['id'] for q in points]
    allowed = approval.get('approvedIds', [])
    if (approval.get('task') != doc['task'] or approval.get('operation') != 'FINAL_PRICE_APPROVAL'
            or type(approval.get('schemaVersion')) is not int or approval['schemaVersion'] != version
            or approval.get('approved') is not True or approval.get('region') != 'DN_PILOT'
            or approval.get('documentSha256') != sha(document) or approval.get('contextSha256') != sha(context)
            or not allowed or len(set(allowed)) != len(allowed)
            or (set(allowed) != set(ids) if version == 1 else not set(allowed) <= set(ids))):
        raise ValueError('Price approval binding rejected')
    if version >= 2:
        if approval.get('pricingContract') != ('FC01_CHAIN_V1' if version == 3 else 'REC04_V1'):
            raise ValueError('Receipt contract rejected')
        if version == 3 and approval.get('chainRegistrySha256') != sha(registry):
            raise ValueError('Receipt registry mismatch')
        # The same pure typed Java parser is authoritative for validation and apply.
        # No Python-only export path can bypass source/mass/time/permission guards.
        mode = '--validate-recovery-receipt' if recovery else '--validate-receipt'
        command = java_command(mode, document, context)
        if registry:
            command += ['--registry', str(registry)]
        result = subprocess.run(command + [str(receipt), trusted_pin],
                                check=False, timeout=120)
        if result.returncode != 0:
            raise ValueError('Typed offline validator rejected')
    return allowed

def export(document, context, receipt, pin, output, registry=None):
    document_bytes = Path(document).read_bytes()
    doc = json.loads(document_bytes)
    ids = sorted(authority(document, context, receipt, pin, registry=registry))
    if Path(document).read_bytes() != document_bytes:
        raise ValueError('Document changed during validation')
    folder = Path(output)
    folder.mkdir(parents=True, exist_ok=False)
    for start in range(0, len(ids), 20):
        value = dict(task=doc['task'], ids=ids[start:start+20], documentSha256=sha(document),
                     contextSha256=sha(context), ownerReceiptSha256=pin, operationApproved=False)
        if doc['schemaVersion'] >= 2:
            value.update(schemaVersion=doc['schemaVersion'], pricingContract=doc['pricingContract'],
                         observations=[q for q in doc['observations'] if q['id'] in value['ids']], sources=doc['sources'])
        if doc['schemaVersion'] == 3:
            value.update(chainRegistrySha256=sha(registry), chains=doc['chains'])
        with (folder / f'batch-{start//20+1}.json').open('x', encoding='utf-8') as handle:
            json.dump(value, handle, indent=2)
    return (len(ids)+19)//20

def java_command(mode, document, context):
    cp = str(REPO/'backend/target/classes') + os.pathsep + (REPO/'backend/target/local-runtime-classpath.txt').read_text(encoding='utf-8-sig').strip()
    return ['java', '--class-path', cp, str(REPO/'Database/tools/Data08PriceImport.java'), mode, str(document), str(context)]

def delegate(mode, document, context, authorization=None, output=None, live_opt_in=False, registry=None):
    doc = inspect_document(document, context, registry)
    if mode != '--validate':
        if not live_opt_in or not authorization or not output:
            raise ValueError('Explicit operation opt-in required')
        if not any(q.get('kind') == 'POINT' or doc['schemaVersion'] >= 2 and q.get('kind') == 'INTERVAL_SOURCE' for q in doc.get('observations', [])):
            raise ValueError('NO_APPROVED_QUOTES')
        auth = read(authorization)
        if auth.get('task') != doc['task'] or auth.get('approved') is not True or auth.get('operation') != mode:
            raise ValueError('Operation permit rejected')
        receipt = os.environ.get('DATA08_OWNER_RECEIPT_PATH')
        pin = os.environ.get('DATA08_OWNER_RECEIPT_SHA256')
        if not receipt:
            raise ValueError('Owner receipt required')
        authority(document, context, receipt, pin, recovery=mode == '--rollback', registry=registry)
    command = java_command(mode, document, context)
    if registry:
        command += ['--registry', str(registry)]
    if mode != '--validate':
        command += [str(authorization), str(output)]
    return subprocess.run(command, check=False, timeout=120).returncode

def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('action', choices=['validate', 'export', 'inspect-staging', 'apply', 'rollback'])
    parser.add_argument('--document', type=Path, required=True)
    parser.add_argument('--context', type=Path, required=True)
    parser.add_argument('--registry', type=Path)
    parser.add_argument('--receipt', type=Path)
    parser.add_argument('--receipt-sha256')
    parser.add_argument('--out', type=Path)
    parser.add_argument('--authorization', type=Path)
    parser.add_argument('--live-opt-in', action='store_true')
    args = parser.parse_args()
    if args.action == 'export':
        if not args.receipt or not args.out:
            parser.error('Receipt and new output directory required')
        print('DATA08 batch key lists:', export(args.document, args.context, args.receipt, args.receipt_sha256, args.out, args.registry))
        return 0
    return delegate('--'+args.action, args.document, args.context, args.authorization, args.out, args.live_opt_in, args.registry)

if __name__ == '__main__':
    try:
        raise SystemExit(main())
    except (ValueError, KeyError, TypeError, OSError, subprocess.TimeoutExpired) as error:
        print('DATA08 BLOCKED:', type(error).__name__, 'private details suppressed')
        raise SystemExit(2)
