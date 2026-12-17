"""FC01 offline wrapper tests, not source permissions or DB acceptance."""
import json
import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch
import test_data08_prices as baseline
prices = baseline.prices


class ChainPriceTests(unittest.TestCase):
    def fixture(self, root):
        d, c, r, folder = baseline.PriceTests().typed_fixture(root)
        registry = folder / 'registry.json'
        registry.write_text(json.dumps(dict(schemaVersion=1, registryVersion='QA_ONLY', checkedAt='2026-01-01T00:00:00Z', chains=[])))
        doc = prices.read(d)
        doc.update(task='FEATURE-COMPLETION-01', schemaVersion=3, pricingContract='FC01_CHAIN_V1', chains=[], chainRegistrySha256=prices.sha(registry))
        d.write_text(json.dumps(doc))
        receipt = prices.read(r)
        receipt.update(task=doc['task'], schemaVersion=3, pricingContract=doc['pricingContract'], documentSha256=prices.sha(d), chainRegistrySha256=prices.sha(registry))
        r.write_text(json.dumps(receipt))
        return d, c, r, registry

    def test_registry_is_external_and_exactly_pinned(self):
        with tempfile.TemporaryDirectory() as root:
            d, c, r, registry = self.fixture(root)
            with self.assertRaises(ValueError): prices.inspect_document(d, c)
            self.assertEqual(3, prices.inspect_document(d, c, registry)['schemaVersion'])
            registry.write_text(registry.read_text() + ' ')
            with self.assertRaises(ValueError): prices.inspect_document(d, c, registry)

    def test_v3_always_delegates_to_typed_java_validator(self):
        with tempfile.TemporaryDirectory() as root:
            d, c, r, registry = self.fixture(root)
            with patch.object(prices, 'java_command', return_value=['OFFLINE-JAVA']), patch.object(prices.subprocess, 'run') as run:
                run.return_value.returncode = 0
                prices.authority(d, c, r, prices.sha(r), registry=registry)
                self.assertIn('--registry', run.call_args.args[0])
                run.return_value.returncode = 2
                with self.assertRaises(ValueError): prices.authority(d, c, r, prices.sha(r), registry=registry)

    def test_no_operation_without_separate_opt_in(self):
        with tempfile.TemporaryDirectory() as root:
            d, c, r, registry = self.fixture(root)
            with patch.object(prices.subprocess, 'run') as run:
                with self.assertRaises(ValueError): prices.delegate('--apply', d, c, registry=registry)
                run.assert_not_called()


if __name__ == '__main__': unittest.main()
