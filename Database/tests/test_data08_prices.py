"""Offline structural wrapper tests; fixtures are not merchant data or database inputs."""
from pathlib import Path
import copy
import importlib.util
import json
import tempfile
import unittest
from unittest.mock import patch

spec = importlib.util.spec_from_file_location('prices', Path(__file__).resolve().parents[1]/'tools/data08_prices.py')
prices = importlib.util.module_from_spec(spec)
spec.loader.exec_module(prices)
CATALOG = prices.REPO/'Database/data/data08/price-catalog.pending.json'

class PriceTests(unittest.TestCase):
    def test_rh1_recovery_validation_is_explicit_and_export_stays_runtime_only(self):
        with tempfile.TemporaryDirectory() as root:
            d,c,r,folder=self.typed_fixture(root)
            with patch.object(prices,'java_command',return_value=['OFFLINE-JAVA-SEAM']) as command,patch.object(prices.subprocess,'run') as run:
                run.return_value.returncode=0
                prices.authority(d,c,r,prices.sha(r),recovery=True)
                self.assertEqual('--validate-recovery-receipt',command.call_args.args[0])
                prices.export(d,c,r,prices.sha(r),folder/'out')
                self.assertEqual('--validate-receipt',command.call_args.args[0])

    def test_rh1_only_rollback_delegate_uses_recovery_receipt_gate(self):
        with tempfile.TemporaryDirectory() as root:
            d,c,r,folder=self.typed_fixture(root)
            with patch.dict(prices.os.environ,{'DATA08_OWNER_RECEIPT_PATH':str(r),'DATA08_OWNER_RECEIPT_SHA256':prices.sha(r)}):
                for mode in ['--rollback','--apply','--inspect-staging']:
                    auth=folder/'permit.json';auth.write_text(json.dumps(dict(task='DATA-08',approved=True,operation=mode)))
                    with patch.object(prices,'authority',return_value=['qa-observation']) as authority,patch.object(prices,'java_command',return_value=['OFFLINE-JAVA-SEAM']),patch.object(prices.subprocess,'run') as run:
                        run.return_value.returncode=0
                        self.assertEqual(0,prices.delegate(mode,d,c,auth,folder/'out',True))
                        self.assertEqual(mode=='--rollback',authority.call_args.kwargs['recovery'])
    def typed_fixture(self, root):
        d,c,r,folder=self.fixture(root)
        doc=prices.read(d);doc.update(schemaVersion=2,pricingContract='REC04_V1',sources=[{'id':'SYNTHETIC'}])
        doc['observations'][0].update(runtimeEligibility='RUNTIME_ELIGIBLE_PROPOSAL',costBasis='PURCHASE_MASS_ESTIMATE',
                                     amount='10000',upper=None,validUntil=None,conditions='REGULAR_RETAIL')
        doc['observations'].append(dict(id='held',kind='POINT',runtimeEligibility='CATALOG_ONLY',reason='SOURCE_UNRESOLVED'))
        d.write_text(json.dumps(doc));approval=prices.read(r);approval.update(schemaVersion=2,pricingContract='REC04_V1',documentSha256=prices.sha(d))
        r.write_text(json.dumps(approval));return d,c,r,folder

    def test_v2_export_calls_pure_java_authority_and_retains_exact_typed_payload(self):
        # Wrapper seam double only; Java parser semantics are tested in Java, not waived here.
        with tempfile.TemporaryDirectory() as root:
            d,c,r,folder=self.typed_fixture(root)
            with patch.object(prices,'java_command',return_value=['OFFLINE-JAVA-SEAM']), patch.object(prices.subprocess,'run') as run:
                run.return_value.returncode=0
                self.assertEqual(1,prices.export(d,c,r,prices.sha(r),folder/'out'))
                self.assertEqual(['OFFLINE-JAVA-SEAM',str(r),prices.sha(r)],run.call_args.args[0])
                batch=prices.read(folder/'out/batch-1.json')
                self.assertEqual(2,batch['schemaVersion']);self.assertFalse(batch['operationApproved'])
                self.assertEqual([prices.read(d)['observations'][0]],batch['observations'])
                self.assertEqual(prices.read(d)['sources'],batch['sources'])

    def test_v2_java_validation_failure_cannot_create_export(self):
        with tempfile.TemporaryDirectory() as root:
            d,c,r,folder=self.typed_fixture(root)
            with patch.object(prices,'java_command',return_value=['OFFLINE-JAVA-SEAM']), patch.object(prices.subprocess,'run') as run:
                run.return_value.returncode=2
                with self.assertRaisesRegex(ValueError,'validator rejected'):prices.export(d,c,r,prices.sha(r),folder/'out')
                self.assertFalse((folder/'out').exists())

    def test_v2_receipt_version_contract_and_selected_catalog_only_rejected_before_delegate(self):
        for fault in ['v1receipt','contract','held','empty','duplicate','docversion']:
            with self.subTest(fault=fault),tempfile.TemporaryDirectory() as root:
                d,c,r,folder=self.typed_fixture(root);approval=prices.read(r)
                if fault=='v1receipt':approval['schemaVersion']=1
                elif fault=='contract':approval['pricingContract']='UNKNOWN'
                elif fault=='held':approval['approvedIds']=['held']
                elif fault=='empty':approval['approvedIds']=[]
                elif fault=='duplicate':approval['approvedIds']*=2
                else:
                    doc=prices.read(d);doc['schemaVersion']=True;d.write_text(json.dumps(doc));approval['documentSha256']=prices.sha(d)
                r.write_text(json.dumps(approval))
                with patch.object(prices.subprocess,'run') as run:
                    with self.assertRaises(ValueError):prices.export(d,c,r,prices.sha(r),folder/'out')
                    run.assert_not_called()

    def test_v2_explicit_source_interval_is_not_lost_as_no_points(self):
        with tempfile.TemporaryDirectory() as root:
            d,c,r,folder=self.typed_fixture(root);doc=prices.read(d);doc['observations'][0]['kind']='INTERVAL_SOURCE'
            d.write_text(json.dumps(doc));approval=prices.read(r);approval['documentSha256']=prices.sha(d);r.write_text(json.dumps(approval))
            with patch.object(prices,'java_command',return_value=['OFFLINE-JAVA-SEAM']),patch.object(prices.subprocess,'run') as run:
                run.return_value.returncode=0
                self.assertEqual(['qa-observation'],prices.authority(d,c,r,prices.sha(r)))

    def test_purchase_basis_cannot_export_using_legacy_receipt(self):
        with tempfile.TemporaryDirectory() as root:
            d,c,r,folder=self.fixture(root)
            doc=prices.read(d);doc['observations'][0]['costBasis']='PURCHASE_MASS_ESTIMATE'
            d.write_text(json.dumps(doc));approval=prices.read(r);approval['documentSha256']=prices.sha(d);r.write_text(json.dumps(approval))
            with self.assertRaisesRegex(ValueError,'CATALOG_ONLY'):prices.export(d,c,r,prices.sha(r),folder/'out')
            self.assertFalse((folder/'out').exists())
    def fixture(self, root, point=True):
        root = Path(root)
        context = root/'context.json'
        context.write_text(json.dumps({'ingredients': [{}]*77, 'nutrition': [{}]*69}))
        doc = prices.read(CATALOG)
        doc['catalogContextSha256'] = prices.sha(context)
        doc['observations'] = [dict(id='qa-observation', ingredientKey=doc['targets'][0]['ingredientKey'], kind='POINT')] if point else []
        document = root/'document.json'
        document.write_text(json.dumps(doc))
        receipt = root/'receipt.json'
        receipt.write_text(json.dumps(dict(task='DATA-08', schemaVersion=1, operation='FINAL_PRICE_APPROVAL', approved=True,
            region='DN_PILOT', documentSha256=prices.sha(document), contextSha256=prices.sha(context),
            approvedIds=['qa-observation'] if point else [])))
        return document, context, receipt, root

    def test_real_inventory_has_20_unknown_targets_six_priority_and_no_quotes(self):
        doc = prices.read(CATALOG)
        self.assertEqual(20, len(doc['targets']))
        self.assertEqual(6, sum(t['priority'] == 'P0' for t in doc['targets']))
        self.assertTrue(all(t['priceStatus'] == 'UNKNOWN' for t in doc['targets']))
        self.assertEqual([], doc['observations'])
        self.assertFalse(doc['approved'])
        self.assertNotIn('nutritionValues', doc)
        self.assertNotIn('conversions', doc)

    def test_export_bound_key_lists_are_not_operation_authorization(self):
        with tempfile.TemporaryDirectory() as root:
            d, c, r, folder = self.fixture(root)
            self.assertEqual(1, prices.export(d, c, r, prices.sha(r), folder/'out'))
            batch = prices.read(folder/'out/batch-1.json')
            self.assertEqual(['qa-observation'], batch['ids'])
            self.assertFalse(batch['operationApproved'])

    def test_empty_apply_stops_before_subprocess_or_credential_read(self):
        with tempfile.TemporaryDirectory() as root:
            d, c, r, folder = self.fixture(root, False)
            auth = folder/'permit.json'
            auth.write_text(json.dumps(dict(task='DATA-08', approved=True, operation='--apply')))
            with patch.object(prices.subprocess, 'run') as run:
                with self.assertRaisesRegex(ValueError, 'NO_APPROVED_QUOTES'):
                    prices.delegate('--apply', d, c, auth, folder/'out', True)
                run.assert_not_called()
            with self.assertRaisesRegex(ValueError, 'NO_APPROVED_QUOTES'):
                prices.export(d, c, r, prices.sha(r), folder/'out')
            self.assertFalse((folder/'out').exists())

    def test_false_or_missing_explicit_opt_in_never_spawns_java(self):
        with tempfile.TemporaryDirectory() as root:
            d, c, r, folder = self.fixture(root)
            auth = folder/'permit.json'
            auth.write_text(json.dumps(dict(task='DATA-08', approved=False, operation='--apply')))
            with patch.object(prices.subprocess, 'run') as run:
                for opt_in in [False, True]:
                    with self.assertRaises(ValueError):
                        prices.delegate('--apply', d, c, auth, folder/'out', opt_in)
                run.assert_not_called()

    def test_authority_pin_membership_schema_and_context_tampering_rejected(self):
        for fault in ['pin', 'false', 'schema', 'keys', 'context', 'document', 'region']:
            with self.subTest(fault=fault), tempfile.TemporaryDirectory() as root:
                d, c, r, folder = self.fixture(root)
                approval = prices.read(r)
                if fault == 'pin':
                    pin = 'f'*64
                else:
                    if fault == 'false': approval['approved'] = False
                    elif fault == 'schema': approval['schemaVersion'] = True
                    elif fault == 'keys': approval['approvedIds'] = ['outside']
                    elif fault == 'region': approval['region'] = 'HCM'
                    elif fault == 'context': c.write_text('{}')
                    elif fault == 'document': value = prices.read(d); value['observations'][0]['id'] = 'changed'; d.write_text(json.dumps(value))
                    r.write_text(json.dumps(approval))
                    pin = prices.sha(r)
                with self.assertRaises(ValueError): prices.export(d, c, r, pin, folder/'out')
                self.assertFalse((folder/'out').exists())

    def test_duplicate_target_observation_and_output_collision_rejected(self):
        for fault in ['target', 'observation', 'output']:
            with self.subTest(fault=fault), tempfile.TemporaryDirectory() as root:
                d, c, r, folder = self.fixture(root)
                value = prices.read(d)
                if fault == 'target': value['targets'][1] = copy.deepcopy(value['targets'][0])
                elif fault == 'observation': value['observations'].append(copy.deepcopy(value['observations'][0]))
                else: (folder/'out').mkdir(); (folder/'out/keep.txt').write_text('keep')
                d.write_text(json.dumps(value))
                if fault != 'output':
                    with self.assertRaises(ValueError): prices.inspect_document(d, c)
                else:
                    with self.assertRaises(FileExistsError): prices.export(d, c, r, prices.sha(r), folder/'out')
                    self.assertEqual('keep', (folder/'out/keep.txt').read_text())

if __name__ == '__main__':
    unittest.main()
