"""Portable offline document/export guards. Synthetic context is never catalog or staging data."""
import unittest,json,tempfile,copy,importlib.util
from pathlib import Path
from unittest.mock import patch
spec=importlib.util.spec_from_file_location('recipes',Path(__file__).resolve().parents[1]/'tools/data07_recipes.py');recipes=importlib.util.module_from_spec(spec);spec.loader.exec_module(recipes)
MANIFEST=recipes.REPO/'Database/data/data07/authored-recipes.pending.json'
class RecipeTests(unittest.TestCase):
    def fixture(self,folder):
        root=Path(folder);context=root/'context.json';recipes.write_new(context,dict(ingredients=[{} for _ in range(77)],nutrition=[{} for _ in range(69)]))
        doc=recipes.read(MANIFEST);doc['catalogContextSha256']=recipes.sha(context);manifest=root/'manifest.json';recipes.write_new(manifest,doc)
        receipt=root/'receipt.json';r=dict(task='DATA-07',schemaVersion=1,operation='FINAL_RECIPE_APPROVAL',approved=True,reviewedBy='SYNTHETIC_QA_ONLY',reviewedAt='2026-01-01T00:00:00Z',manifestSha256=recipes.sha(manifest),catalogContextSha256=recipes.sha(context),approvedKeys=[x['key'] for x in doc['recipes']]);recipes.write_new(receipt,r)
        return manifest,context,receipt,root
    def test_25_unique_drafts_10_5_5_5_keep_no_final_data_approval(self):
        from collections import Counter
        d=recipes.read(MANIFEST);self.assertEqual(25,len(d['recipes']));self.assertFalse(d['approved']);self.assertEqual(25,len({r['key'] for r in d['recipes']}));self.assertEqual({'MAIN':10,'SOUP':5,'SIDE':5,'BREAKFAST':5},dict(Counter(r['category'] for r in d['recipes'])))
        self.assertTrue(all(r['servings']=='2' and r['verificationStatus']=='STRUCTURE_REVIEWED_NOT_KITCHEN_TESTED' for r in d['recipes']))
        self.assertTrue(all(float(l['quantity'])>0 and l['unit']=='G' for r in d['recipes'] for l in r['lines']))
    def test_reference_coverage_and_missing_data_are_not_manufactured(self):
        d=recipes.read(MANIFEST);keys={l['ingredientKey'] for r in d['recipes'] for l in r['lines']};self.assertEqual(47,len(keys));self.assertEqual(37,sum(k.startswith('data03b-bulk-') for k in keys));self.assertNotIn('nutritionValues',d);self.assertNotIn('prices',d);self.assertNotIn('conversions',d)
        self.assertTrue({'data03-water','data03b-salt','data03b-tofu','data03b-sugar','data03b-cooking-oil'}<=keys)
    def test_export_requires_external_approved_receipt_and_preserves_partition(self):
        with tempfile.TemporaryDirectory() as folder:
            m,c,r,root=self.fixture(folder);self.assertEqual(5,recipes.export(m,c,r,recipes.sha(r),root/'out'))
            batches=[recipes.read(p) for p in sorted((root/'out').glob('batch-*.json'))];keys=[k for b in batches for k in b['keys']];self.assertEqual(25,len(set(keys)));self.assertEqual(25,len(keys));self.assertTrue(all(not b['operationApproved'] for b in batches))
    def test_bad_pin_or_false_approval_cannot_emit_output(self):
        with tempfile.TemporaryDirectory() as folder:
            m,c,r,root=self.fixture(folder)
            for pin in [None,'f'*64]:
                with self.assertRaises(ValueError):recipes.export(m,c,r,pin,root/'bad')
            d=recipes.read(r);d['approved']=False;r.write_text(json.dumps(d))
            with self.assertRaises(ValueError):recipes.export(m,c,r,recipes.sha(r),root/'bad')
            self.assertFalse((root/'bad').exists())
    def test_tampering_duplicate_and_incomplete_keys_rejected(self):
        for fault in ['context','manifest','keys','duplicates']:
            with self.subTest(fault=fault),tempfile.TemporaryDirectory() as folder:
                m,c,r,root=self.fixture(folder)
                if fault=='context':c.write_text('{}')
                elif fault=='manifest':d=recipes.read(m);d['recipes'][0]['title']='tampered';m.write_text(json.dumps(d))
                elif fault=='keys':d=recipes.read(r);d['approvedKeys'].pop();r.write_text(json.dumps(d))
                else:d=recipes.read(m);d['recipes'][1]=copy.deepcopy(d['recipes'][0]);m.write_text(json.dumps(d))
                with self.assertRaises((ValueError,KeyError)):recipes.export(m,c,r,recipes.sha(r),root/'bad')
                self.assertFalse((root/'bad').exists())
    def test_no_live_default_or_false_permit_and_no_subprocess_before_guard(self):
        with tempfile.TemporaryDirectory() as folder:
            m,c,r,root=self.fixture(folder);auth=root/'auth.json';recipes.write_new(auth,dict(task='DATA-07',approved=False,operation='--apply'))
            with patch.object(recipes.subprocess,'run') as run:
                with self.assertRaises(ValueError):recipes.delegate('--apply',m,c,auth,root/'result',False)
                with self.assertRaises(ValueError):recipes.delegate('--apply',m,c,auth,root/'result',True)
                run.assert_not_called()
    def test_output_collision_never_overwrites_prior_evidence(self):
        with tempfile.TemporaryDirectory() as folder:
            m,c,r,root=self.fixture(folder);out=root/'out';out.mkdir();marker=out/'old.txt';marker.write_text('keep')
            with self.assertRaises(FileExistsError):recipes.export(m,c,r,recipes.sha(r),out)
            self.assertEqual('keep',marker.read_text())
if __name__=='__main__':unittest.main()
