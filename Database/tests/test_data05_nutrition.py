"""Synthetic files ONLY; never invoke network or a real database."""
import importlib.util
import json
import tempfile
import unittest
import zipfile
from pathlib import Path
from unittest.mock import patch

spec = importlib.util.spec_from_file_location('data05', Path(__file__).resolve().parents[1] / 'tools/data05_nutrition.py')
m = importlib.util.module_from_spec(spec)
spec.loader.exec_module(m)

class NutritionToolTests(unittest.TestCase):
    def reference_inputs(self):
        root=Path(__file__).resolve().parents[1]
        return root/'data/data05/mappings.pending.json', [root/'data/data03/sapa-pilot.json',root/'data/data03b/authored-pilot.json']

    def test_reference_preparation_preserves_sources_and_never_approves_or_dispatches(self):
        mapping,recipes=self.reference_inputs()
        before=[p.read_bytes() for p in [mapping,*recipes]]
        with tempfile.TemporaryDirectory() as d, patch.object(m.urllib.request,'urlopen',side_effect=AssertionError('network')), patch.object(m.subprocess,'run',side_effect=AssertionError('delegate')):
            result=m.prepare_reference_review(mapping,recipes,Path(d))
            self.assertEqual((10,5,2,0,False),(result['definitions'],result['recipes'],result['conversions'],result['approved'],result['databaseAccess']))
            defs,changes,conv=[json.loads((Path(d)/name).read_text(encoding='utf-8')) for name in m.REFERENCE_FILES]
            self.assertEqual(m.REFERENCE_SELECTIONS.keys(),{x['ingredientKey'] for x in defs['definitions']})
            self.assertEqual(m.content_sha(defs),changes['definitionsSha256'])
            self.assertEqual(m.content_sha(defs),conv['definitionsSha256'])
            for x in defs['definitions']:
                self.assertEqual('PENDING',x['status']);self.assertEqual('PENDING',x['sourceReview']['status'])
                self.assertEqual(m.content_sha(x['sourceRecord']),x['sourceRecordSha256'])
                if x['stateReview']['originalState']=='UNKNOWN':self.assertIsNone(x['stateReview']['proposedState'])
            for r in changes['recipes']:
                self.assertNotEqual(r['originalKey'],r['proposedVersionKey'])
                self.assertEqual(r['original']['steps'],r['proposed']['steps'])
                self.assertEqual(r['original']['servings'],r['proposed']['servings'])
                self.assertFalse(r['eligibleForStagingApply'])
                for x in r['changes']:
                    self.assertEqual(x['before']['quantity'],x['after']['quantity']);self.assertEqual(x['before']['unit'],x['after']['unit'])
                    if x['before']['unit'] in ('ML','L'):self.assertIsNone(x['gramProposal'])
            for c in conv['conversions']:self.assertIsNone(c['gramsPerMl']);self.assertIsNone(c['source'])
        self.assertEqual(before,[p.read_bytes() for p in [mapping,*recipes]])

    def test_reference_generation_prechecks_every_output_collision(self):
        mapping,recipes=self.reference_inputs()
        for name in m.REFERENCE_FILES:
            with self.subTest(name=name),tempfile.TemporaryDirectory() as d:
                target=Path(d)/name;target.write_bytes(b'EXISTING_EVIDENCE')
                with self.assertRaises(FileExistsError):m.prepare_reference_review(mapping,recipes,Path(d))
                self.assertEqual([name],[p.name for p in Path(d).iterdir()])
                self.assertEqual(b'EXISTING_EVIDENCE',target.read_bytes())

    def test_reference_selection_missing_duplicate_or_preapproved_rejects_before_output(self):
        mapping,recipes=self.reference_inputs()
        for fault in ('missing','duplicate','approved'):
            with self.subTest(fault=fault),tempfile.TemporaryDirectory() as d:
                doc=json.loads(mapping.read_text(encoding='utf-8'))
                selected=next(x for x in doc['mappings'] if x['ingredientKey']=='data03-water' and x['fdcId']=='174158')
                if fault=='missing':doc['mappings'].remove(selected)
                elif fault=='duplicate':doc['mappings'].append(selected.copy())
                else:selected['status']='APPROVED'
                p=Path(d)/'input.json';p.write_text(json.dumps(doc),encoding='utf-8');out=Path(d)/'output'
                with self.assertRaises(ValueError):m.prepare_reference_review(p,recipes,out)
                self.assertFalse(out.exists())

    def test_reference_invalid_recipe_quantity_yield_steps_or_duplicate_line_has_no_output(self):
        mapping,recipes=self.reference_inputs()
        for fault in ('negative','precision','yield','steps','duplicate'):
            with self.subTest(fault=fault),tempfile.TemporaryDirectory() as d:
                doc=json.loads(recipes[0].read_text(encoding='utf-8-sig'));r=doc['recipes'][0]
                if fault=='negative':r['lines'][0]['quantity']='-1'
                elif fault=='precision':r['lines'][0]['quantity']='1.0000001'
                elif fault=='yield':r['servings']='0.00001'
                elif fault=='steps':r['steps']=[]
                else:r['lines'].append(r['lines'][0].copy())
                p=Path(d)/'recipe.json';p.write_text(json.dumps(doc),encoding='utf-8');out=Path(d)/'output'
                with self.assertRaises(ValueError):m.prepare_reference_review(mapping,[p],out)
                self.assertFalse(out.exists())

    def test_reference_recipe_binding_drift_rejected_without_java_or_database(self):
        mapping,recipes=self.reference_inputs()
        with tempfile.TemporaryDirectory() as d,patch.object(m.subprocess,'run',side_effect=AssertionError('delegate')):
            m.prepare_reference_review(mapping,recipes,Path(d))
            p=Path(d)/m.REFERENCE_FILES[1];doc=json.loads(p.read_text(encoding='utf-8'))
            doc['sourceFiles'][0]['sha256']='0'*64;p.write_text(json.dumps(doc),encoding='utf-8')
            with self.assertRaisesRegex(ValueError,'Recipe baseline drift'):m.validate_reference_review(d)

    def test_reference_recomputed_self_hash_cannot_replace_independent_source_or_recipe(self):
        mapping,recipes=self.reference_inputs()
        for fault in ('source','recipe','missing_binding'):
            with self.subTest(fault=fault),tempfile.TemporaryDirectory() as d,patch.object(m.subprocess,'run',side_effect=AssertionError('delegate')):
                m.prepare_reference_review(mapping,recipes,Path(d))
                index=0 if fault=='source' else 1;p=Path(d)/m.REFERENCE_FILES[index];doc=json.loads(p.read_text(encoding='utf-8'))
                if fault=='source':
                    x=doc['definitions'][0];x['sourceRecord']['description']='SYNTHETIC_REPLACEMENT';x['sourceRecordSha256']=m.content_sha(x['sourceRecord'])
                elif fault=='recipe':
                    x=doc['recipes'][0];x['original']['title']='SYNTHETIC_REPLACEMENT';x['originalSha256']=m.content_sha(x['original'])
                else:doc['sourceFiles']=[]
                p.write_text(json.dumps(doc),encoding='utf-8')
                with self.assertRaisesRegex(ValueError,'baseline drift|incomplete'):m.validate_reference_review(d)

    def test_rh1_duplicate_csv_identifiers_rejected_before_overwrite_in_both_orders(self):
        for table in ('food','nutrient'):
            for conflicting in (False,True):
                for reverse in (False,True):
                    with self.subTest(table=table,conflicting=conflicting,reverse=reverse), tempfile.TemporaryDirectory() as d:
                        p=Path(d)/'qa-only.zip'
                        foods=['123,foundation_food,"Carrots, raw",2026-01-01']
                        units=['1003,G']
                        if table=='food':
                            foods.append('123,foundation_food,"Unrelated synthetic food",2026-01-01' if conflicting else foods[0])
                        else:units.append('1003,MG' if conflicting else units[0])
                        if reverse:foods.reverse();units.reverse()
                        with zipfile.ZipFile(p,'w') as z:
                            z.writestr('food.csv','fdc_id,data_type,description,publication_date\n'+'\n'.join(foods)+'\n')
                            z.writestr('nutrient.csv','id,unit_name\n2048,KCAL\n1004,G\n1005,G\n'+'\n'.join(units)+'\n')
                            z.writestr('food_nutrient.csv','id,fdc_id,nutrient_id,amount\n1,123,2048,22\n2,123,1003,1\n')
                        m.write_new(str(p)+'.receipt.json',dict(type='FOUNDATION',release='2026-10',downloadUrl=m.SOURCES['FOUNDATION'][2],sha256=m.sha(p),downloadedAt='2026-11-26T00:00:00Z'))
                        with self.assertRaisesRegex(ValueError,'Duplicate .* CSV identifier'):
                            m.extract([('FOUNDATION',p)],Path(d)/'out.json')
                        self.assertFalse((Path(d)/'out.json').exists())

    def test_null_real_zero_and_qualifier(self):
        self.assertIsNone(m.scalar(''))
        self.assertIsNone(m.scalar('0', '0.01'))
        self.assertEqual('0', m.scalar('0'))
        self.assertEqual('12.5', m.scalar('12.5'))

    def test_bad_amounts(self):
        for v in ['NaN','Infinity','-1','1000000000000','1.0000001','abc']:
            with self.subTest(v=v), self.assertRaises(ValueError): m.scalar(v)

    def test_zip_traversal_absolute_backslash_drive_symlink(self):
        for name in ['../food.csv','/food.csv','C:/food.csv','dir\\food.csv']:
            with self.subTest(name=name), tempfile.TemporaryDirectory() as d:
                p=Path(d)/'a.zip'
                with zipfile.ZipFile(p,'w') as z: z.writestr(name,'QA')
                if '\\' in name:
                    # Windows zip writer normalizes slashes; inject original unsafe spelling
                    # into both headers, without changing entry length or data CRC.
                    p.write_bytes(p.read_bytes().replace(name.replace('\\','/').encode(),name.encode()))
                with self.assertRaises(ValueError): m.inspect_zip(p)
        with tempfile.TemporaryDirectory() as d:
            p=Path(d)/'a.zip'
            with zipfile.ZipFile(p,'w') as z:
                info=zipfile.ZipInfo('link');info.external_attr=0o120777<<16;z.writestr(info,'target')
            with self.assertRaises(ValueError): m.inspect_zip(p)

    def test_duplicates_member_limit(self):
        with tempfile.TemporaryDirectory() as d:
            p=Path(d)/'a.zip'
            with zipfile.ZipFile(p,'w') as z:
                z.writestr('Food.csv','a');z.writestr('food.csv','b')
            with self.assertRaises(ValueError): m.inspect_zip(p)
            with zipfile.ZipFile(p,'w') as z:
                for i in range(201): z.writestr(str(i),'')
            with self.assertRaises(ValueError): m.inspect_zip(p)

    def test_schema_encoding_and_missing_csv(self):
        with tempfile.TemporaryDirectory() as d:
            p=Path(d)/'a.zip'
            for payload in [b'wrong\na\n', b'id\n\xff\n', b'id,id\n1,1\n', b'id\n1,2\n']:
                with zipfile.ZipFile(p,'w') as z: z.writestr('food.csv',payload)
                with self.assertRaises((ValueError,UnicodeDecodeError)): list(m.rows(p,'food.csv',['id']))
            with self.assertRaises(ValueError): list(m.rows(p,'missing.csv',['id']))

    def test_offline_default_does_not_touch_network_or_credentials(self):
        doc={'task':'DATA-05','mappings':[]}
        with patch.object(m.urllib.request,'urlopen',side_effect=AssertionError('network')), patch.dict('os.environ',{},clear=True):
            self.assertEqual({'mode':'OFFLINE_DRY_RUN','mappings':0,'approved':0,'databaseAccess':False},m.validate(doc))

    def test_no_overwrite(self):
        with tempfile.TemporaryDirectory() as d:
            p=Path(d)/'result.json';m.write_new(p,{'a':1})
            with self.assertRaises(FileExistsError): m.write_new(p,{'a':2})
            self.assertEqual({'a':1},json.loads(p.read_text()))

    def test_source_receipt_hash_rejection(self):
        with tempfile.TemporaryDirectory() as d:
            p=Path(d)/'a.zip'
            with zipfile.ZipFile(p,'w') as z:z.writestr('food.csv','fdc_id,data_type,description\n')
            Path(str(p)+'.receipt.json').write_text(json.dumps({'sha256':'0'*64}))
            with self.assertRaises(ValueError):m.extract([('FOUNDATION',p)],Path(d)/'out.json')

    def test_authored_test_fixture_never_approved_by_search(self):
        self.assertEqual(13,len(m.PATTERNS))
        self.assertEqual(6,len(m.UNKNOWN))
        with self.assertRaises(ValueError):m.validate({'task':'OTHER','mappings':[]})

    def test_apply_missing_false_or_hash_mismatched_auth_never_launches_java(self):
        with tempfile.TemporaryDirectory() as d, patch.object(m.subprocess,'run',side_effect=AssertionError('delegate')):
            doc=Path(d)/'doc.json';doc.write_text('{}');auth=Path(d)/'auth.json'
            with self.assertRaises(ValueError):m.java_cli('--apply',doc)
            for obj in [{'approved':False},{'approved':True,'task':'DATA-05','operation':'--apply','subsetSha256':'0'*64}]:
                auth.write_text(json.dumps(obj))
                with self.assertRaises(ValueError):m.java_cli('--apply',doc,auth,Path(d)/'receipt',Path(d)/'rollback')

    def test_extract_only_candidates_preserves_raw_and_selects_one_energy(self):
        with tempfile.TemporaryDirectory() as d:
            p=Path(d)/'qa-only.zip'
            with zipfile.ZipFile(p,'w') as z:
                z.writestr('food.csv','fdc_id,data_type,description,publication_date\n123,foundation_food,"Carrots, raw",2026-01-01\n124,foundation_food,Unrelated synthetic food,2026-01-01\n')
                z.writestr('nutrient.csv','id,unit_name\n1003,G\n1004,G\n1005,G\n2047,KCAL\n2048,KCAL\n')
                z.writestr('food_nutrient.csv','id,fdc_id,nutrient_id,amount,footnote\n1,123,2047,99,\n2,123,2048,22,\n3,123,1003,0,\n4,123,1004,,\n5,124,2048,999,\n')
            # Synthetic receipt solely for offline extractor testing, never public catalog data.
            m.write_new(str(p)+'.receipt.json',dict(type='FOUNDATION',release='2026-10',releaseLabel='October 2026',downloadUrl=m.SOURCES['FOUNDATION'][2],sha256=m.sha(p),downloadedAt='2026-11-26T00:00:00Z',license='CC0-1.0'))
            result=m.extract([('FOUNDATION',p)],Path(d)/'out.json');self.assertEqual(1,len(result['mappings']))
            candidate=result['mappings'][0]
            self.assertEqual('PENDING',candidate['status']);self.assertEqual('ATWATER_SPECIFIC',candidate['energyMethod'])
            self.assertEqual('22',candidate['nutrients']['kcal']);self.assertIsNone(candidate['nutrients']['protein']);self.assertIsNone(candidate['nutrients']['fat'])
            self.assertIn('QUALIFIER_REVIEW:1003',candidate['issues']);self.assertEqual('0',candidate['rawNutrients'][2]['amount'])

if __name__ == '__main__':unittest.main()
