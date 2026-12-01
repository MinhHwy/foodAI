import importlib.util,unittest
from pathlib import Path
spec=importlib.util.spec_from_file_location('bulk',Path(__file__).resolve().parents[1]/'tools/data06_catalog.py')
bulk=importlib.util.module_from_spec(spec);spec.loader.exec_module(bulk)
class CatalogTests(unittest.TestCase):
    def test_external_pin_bound_export_and_tamper_rejection(self):
        import tempfile,json,copy
        with tempfile.TemporaryDirectory() as folder:
            root=Path(folder);key='data03b-bulk-white-rice'
            ingredient=dict(key=key,nameVi='QA ONLY',state='RAW',approved=True,aliases=['QA ONLY'])
            definition=dict(ingredientKey=key,ingredientDefinition=ingredient)
            row=dict(ingredientKey=key,fdcId='123',state='RAW',status='APPROVED',nutrients={'kcal':None},referenceDefinition=definition)
            proposal=dict(task='DATA-06',mappings=[dict(row,dataEligibility='SOURCE_ELIGIBLE_PROPOSAL')])
            definitions=dict(task='DATA-06',schemaVersion=1,definitions=[definition])
            subset=dict(task='DATA-06',approved=True,ingredients=[ingredient],nutritionSubset=dict(mappingBasis='ESTIMATED_REFERENCE',mappings=[row]))
            files={}
            for name,doc in [('proposal',proposal),('definitions',definitions),('subset',subset)]:
                files[name]=root/(name+'.json');files[name].write_text(json.dumps(doc),encoding='utf-8')
            receipt=dict(task='DATA-06',schemaVersion=1,operation='FINAL_MAPPING_APPROVAL',approved=True,approvedKeys=[key],proposalSha256=bulk.usda.sha(files['proposal']),definitionsSha256=bulk.usda.sha(files['definitions']),subsetSha256=bulk.usda.sha(files['subset']))
            decision=root/'receipt.json';decision.write_text(json.dumps(receipt),encoding='utf-8');pin=bulk.usda.sha(decision)
            result=bulk.export_approved(bulk.REPO/'Database/data/data06',decision,root/'out',pin,files['definitions'],files['subset'],files['proposal'])
            self.assertEqual(1,len(result));self.assertEqual(1,result[0]['entries'])
            with self.assertRaises(ValueError):bulk.export_approved(bulk.REPO/'Database/data/data06',decision,root/'bad','f'*64,files['definitions'],files['subset'],files['proposal'])
            subset['nutritionSubset']['mappingBasis']='EXACT_REFERENCE';files['subset'].write_text(json.dumps(subset),encoding='utf-8')
            receipt['subsetSha256']=bulk.usda.sha(files['subset']);decision.write_text(json.dumps(receipt),encoding='utf-8')
            with self.assertRaises(ValueError):bulk.export_approved(bulk.REPO/'Database/data/data06',decision,root/'exact',bulk.usda.sha(decision),files['definitions'],files['subset'],files['proposal'])
            self.assertFalse((root/'exact').exists())
    def test_150_unique_targets_and_no_approval(self):
        targets=bulk.targets_from_requirement(Path(__file__).resolve().parents[3]/'work/DATA-06/01-requirement.md')
        self.assertEqual(150,len(targets));self.assertEqual(10,len({t['group'] for t in targets}));self.assertTrue(all(not t['approved'] for t in targets))
    def test_unicode_alias_collision_and_duplicate_key(self):
        a=dict(ingredientKey='a',nameVi='A',nameEn='A',state='RAW',aliases=['  CÀ   RỐT ']);b=dict(a,ingredientKey='b',aliases=['cà rốt'])
        with self.assertRaises(ValueError):bulk.validate_targets([a,b])
        with self.assertRaises(ValueError):bulk.validate_targets([a,a])
    def test_processing_is_not_guessed_raw(self):
        targets=bulk.targets_from_requirement(Path(__file__).resolve().parents[3]/'work/DATA-06/01-requirement.md')
        self.assertEqual('UNKNOWN',next(t for t in targets if t['nameEn']=='plain water')['state'])
        self.assertEqual('COOKED',next(t for t in targets if t['nameEn']=='cooked white rice')['state'])
    def test_pattern_is_shortlist_only_not_approval(self):
        import re
        self.assertIsNotNone(re.search(bulk.pattern({'nameEn':'white button mushroom'}),'Mushrooms, white button, raw',re.I))
        self.assertIsNone(re.search(bulk.pattern({'nameEn':'rice vinegar'}),'Rice, raw',re.I))
    def test_export_refuses_unsigned_decision_before_creating_output(self):
        import tempfile,json
        with tempfile.TemporaryDirectory() as folder:
            root=Path(folder);decision=root/'decision.json';decision.write_text(json.dumps({'approved':False}),encoding='utf-8')
            with self.assertRaises(ValueError):bulk.export_approved(bulk.REPO/'Database/data/data06',decision,root/'export')
            self.assertFalse((root/'export').exists())
    def test_actual_pack_covers_every_target_exactly_once_and_keeps_conversion_null(self):
        import json
        folder=bulk.REPO/'Database/data/data06';pack=json.loads((folder/'review-pack.json').read_text(encoding='utf-8'))
        keys=[key for batch in pack['batches'] for key in batch['ingredientKeys']]
        self.assertEqual(150,len(set(keys)));self.assertEqual(150,len(keys));self.assertEqual(10,len(pack['batches']))
        self.assertTrue(all(10<=len(b['ingredientKeys'])<=20 and not b['approved'] for b in pack['batches']))
        self.assertEqual(150,sum(pack['summary'].values()));self.assertEqual(20,len(pack['yoloPriorityContext']['labels']))
        conversions=json.loads((folder/'conversions.pending.json').read_text(encoding='utf-8'))['conversions']
        self.assertEqual(2,len(conversions));self.assertTrue(all(c['gramsPerMl'] is None and c['status']=='PENDING' for c in conversions))
if __name__=='__main__':unittest.main()
