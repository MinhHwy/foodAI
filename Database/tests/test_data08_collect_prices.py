"""Deterministic local doubles only; no external price data or network."""
import importlib.util
from pathlib import Path
import unittest

spec = importlib.util.spec_from_file_location('collector', Path(__file__).resolve().parents[1]/'tools/data08_collect_prices.py')
c = importlib.util.module_from_spec(spec)
spec.loader.exec_module(c)


class CollectorTests(unittest.TestCase):
    def client(self, response=None):
        self.now, self.calls = 0., []
        def send(url):
            self.calls.append((self.now, url))
            if response:
                return response(url)
            text = 'User-agent: *\nDisallow: /admin/\nCrawl-delay: 5' if url.endswith('robots.txt') else '<h3>Terms</h3>'
            return 200, {'Content-Type':'text/plain'}, text.encode()
        def sleep(seconds):
            self.now += seconds
        return c.Client('https://example.invalid', send, lambda:self.now, sleep)

    def test_policy_audit_does_not_authorize_reuse(self):
        client = self.client()
        policy = client.inspect_policy(client.origin+'/terms')
        self.assertEqual('UNRESOLVED', policy['permissionStatus'])
        with self.assertRaises(c.Blocked): c.collect(client,policy,{},[client.origin+'/category'],[])
        self.assertEqual(2,len(self.calls))

    def test_crawl_delay_and_robots_path(self):
        client = self.client(); client.inspect_policy(client.origin+'/terms')
        self.assertEqual(5,self.calls[1][0])
        with self.assertRaises(c.Blocked): client.get(client.origin+'/admin/data')
        self.assertEqual(2,len(self.calls))

    def test_budget_deadline_and_origin(self):
        client=self.client(); client.inspect_policy(client.origin+'/terms')
        for url in ['http://example.invalid/x','https://evil.invalid/x','https://example.invalid/%61dmin/','https://example.invalid/x?q=1']:
            with self.assertRaises(c.Blocked): client.get(url)
        client.attempts=60
        with self.assertRaises(c.Blocked):client.get(client.origin+'/x')
        client.attempts=2;self.now=601
        with self.assertRaises(c.Blocked):client.get(client.origin+'/x')

    def test_status_failure_no_retry(self):
        for code in [401,403,429,500,304]:
            with self.subTest(code=code):
                client=self.client(lambda u:(code,{'Content-Type':'text/plain'},b'blocked'))
                with self.assertRaises(c.Blocked):client.get(client.origin+'/robots.txt',True)
                with self.assertRaises(c.Blocked):client.get(client.origin+'/robots.txt',True)
                self.assertEqual(1,len(self.calls))

    def test_invalid_robots_html_is_not_allow(self):
        client=self.client(lambda u:(200,{'Content-Type':'text/html'},b'<html>not robots</html>'))
        with self.assertRaises(c.Blocked):client.inspect_policy(client.origin+'/terms')
        self.assertIsNone(client.robots)

    def test_redirect_cannot_leave_origin(self):
        client=self.client();client.inspect_policy(client.origin+'/terms')
        client.send=lambda u:(302,{'Location':'https://evil.invalid/'},b'')
        with self.assertRaises(c.Blocked):client.get(client.origin+'/x')
        self.assertEqual(3,client.attempts)

    def test_response_limit_and_challenge(self):
        for body in [b'x'*(c.LIMIT+1),b'captcha challenge']:
            client=self.client(lambda u:(200,{'Content-Type':'text/plain'},body))
            with self.assertRaises(c.Blocked):client.get(client.origin+'/robots.txt',True)

    def test_normalize_mass_decimal_and_missing(self):
        x=c.normalize('QA (100g)','10,500 vnd')
        self.assertEqual('105000',x['vndPerKg']);self.assertFalse(x['edibleBasisVerified'])
        self.assertEqual('25000',c.normalize('QA 0,75 kg','18.750 đ')['vndPerKg'])
        for name,price in [('QA bo','5000 vnd'),('QA 1kg','0 vnd'),('QA 1L','5000 vnd'),('QA 1kg','Call'),('QA 1kg','1,50 vnd')]:
            self.assertEqual('UNKNOWN',c.normalize(name,price)['priceStatus'])

    def test_parser_keeps_only_title_link_price(self):
        p=c.Listings();p.feed('<h3><a href="/p">QA 100g</a></h3><p>private description</p><img src="/photo"><h4>5,000 vnd</h4>')
        self.assertEqual([('QA 100g','/p','5,000 vnd')],p.rows)

    def test_mapping_is_exact_reviewed_not_fuzzy(self):
        definitions=[{'ingredientKey':'qa','reviewedProductNames':['Gừng 100g']}]
        self.assertEqual('qa',c.mapping_proposals('Gừng 100g',definitions)['ingredientKey'])
        self.assertIsNone(c.mapping_proposals('Gừng xay 100g',definitions)['ingredientKey'])
        self.assertIsNone(c.mapping_proposals('Gừng 100g',definitions*2)['ingredientKey'])

    def test_collection_cache_and_policy_tamper(self):
        client=self.client();policy=client.inspect_policy(client.origin+'/terms')
        reviewed=dict(policy,permissionStatus='SOURCE_REVIEWED',reviewedBy='QA',usageBasis='TEST_ONLY',regionEvidenceUrl=client.origin+'/about',region='DN_PILOT')
        client.send=lambda u:(200,{'Content-Type':'text/html','Age':'100'},b'<h3>QA 100g</h3><h4>5,000 vnd</h4>')
        rows=c.collect(client,policy,reviewed,[client.origin+'/category'],[])
        self.assertEqual('UNKNOWN',rows[0]['priceStatus'])
        reviewed['termsSha256']='tampered'
        with self.assertRaises(c.Blocked):c.collect(client,policy,reviewed,[client.origin+'/category'],[])

    def test_collection_limit_and_no_asset_dispatch(self):
        client=self.client();policy=client.inspect_policy(client.origin+'/terms')
        reviewed=dict(policy,permissionStatus='SOURCE_REVIEWED',reviewedBy='QA',usageBasis='TEST_ONLY',regionEvidenceUrl=client.origin+'/about',region='DN_PILOT')
        with self.assertRaises(c.Blocked): c.collect(client,policy,reviewed,[client.origin+'/x']*7,[])
        client.send=lambda u:(200,{'Content-Type':'text/html','Age':'0'},b'<h3><a href="/p">QA 1kg</a></h3><h4>5,000 vnd</h4><img src="/secret">')
        rows=c.collect(client,policy,reviewed,[client.origin+'/category'],[])
        self.assertEqual(1,len(rows));self.assertEqual('ESTIMATED',rows[0]['priceStatus'])
        self.assertEqual(3,client.attempts)

    def test_definition_inventory_and_response_deadline(self):
        client=self.client();policy=client.inspect_policy(client.origin+'/terms')
        with self.assertRaises(c.Blocked):
            c.collect(client,policy,{},[client.origin+'/category'],[{'ingredientKey':'duplicate'}]*2)
        def late(url):
            self.now=601
            return 200,{'Content-Type':'text/plain'},b'late'
        client.send=late
        with self.assertRaises(c.Blocked):client.get(client.origin+'/x')
        self.assertTrue(client.stopped)


if __name__ == '__main__': unittest.main()
