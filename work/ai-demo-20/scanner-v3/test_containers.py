import json
import unittest
from pathlib import Path

from benchmark_trays import measure
from containers import find_containers
from PIL import Image
from scanner import auto_regions, decode


class Containers(unittest.TestCase):
    def test_blank_and_panorama(self):
        for size in [(400, 300), (1440, 48), (48, 48)]:
            self.assertFalse(find_containers(Image.new("RGB", size, "white")))

    def test_auto_does_not_split_strong_or_agreed_foods(self):
        a = {"score": 0.9, "label": "pho_bo"}
        b = {"score": 0.52, "label": "bun_bo"}
        self.assertFalse(auto_regions([a], [b]))
        self.assertFalse(auto_regions([b], [a]))
        self.assertFalse(auto_regions([b], [b]))
        self.assertTrue(auto_regions([], [b]))
        self.assertTrue(auto_regions([], []))

    def test_location_requires_one_to_one(self):
        result = {
            "width": 100,
            "height": 100,
            "foods": [{"kind": "food", "box": [0, 0, 100, 100]}],
        }
        self.assertFalse(measure([[0.2, 0.2], [0.8, 0.8]], result)[0])
        result["foods"].append({"kind": "food", "box": [0, 0, 50, 50]})
        self.assertFalse(measure([[0.2, 0.2], [0.8, 0.8]], result)[0])

    def test_geometry(self):
        here = Path(__file__).parent
        samples = here.parent / "scratch" / "trays"
        if not samples.is_dir():
            self.skipTest("Local Wikimedia set unavailable")
        count = 0
        for name, ct in json.loads((here / "trays.json").read_text()).items():
            img = decode((samples / name).read_bytes())
            regions = find_containers(img)
            self.assertEqual(regions, find_containers(img))
            count += measure(
                ct,
                {
                    "width": img.width,
                    "height": img.height,
                    "foods": [{"kind": "vessel", "box": b} for b, _ in regions],
                },
            )[0]
        self.assertGreaterEqual(count, 9)
