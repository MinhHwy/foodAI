import unittest

from layout import find_plates, is_tray
from PIL import Image, ImageDraw
from scanner import match_region, vessel_card


class LayoutTests(unittest.TestCase):
    def test_no_texture(self):
        self.assertEqual(find_plates(Image.new("RGB", (300, 200))), [])
        self.assertEqual(find_plates(Image.new("RGB", (10000, 1))), [])

    def test_four_disks(self):
        im = Image.new("RGB", (480, 400), "gray")
        d = ImageDraw.Draw(im)
        for x in [120, 350]:
            for y in [100, 300]:
                d.ellipse(
                    (x - 82, y - 82, x + 82, y + 82),
                    outline="white",
                    fill="green",
                    width=6,
                )
        plates = find_plates(im)
        self.assertEqual(len(plates), 4)
        self.assertTrue(is_tray(plates))

    def test_weak_rims_not_enough(self):
        self.assertFalse(is_tray([([0, 0, 40, 40], 0.71)] * 4))

    def test_weak_or_missing_preserved(self):
        box = [0, 0, 60, 60]
        weak = {"box": box, "label": "pho_bo", "score": 0.45, "mask": []}
        for rows in ([], [weak]):
            card = vessel_card(box, rows, [])
            self.assertIsNone(card["label"])
            self.assertEqual(card["status"], "unknown")
            self.assertEqual(card["box"], box)
            self.assertIsNone(card["grams"])

    def test_coarse_and_specific(self):
        box = [0, 0, 50, 50]
        strong = {"box": box, "label": "thit_kho_trung", "score": 0.86, "mask": []}
        coarse = {"box": box, "label": "thit_kho", "score": 0.94}
        self.assertEqual(
            vessel_card(box, [strong], [coarse])["label"], "thit_kho_trung"
        )
        self.assertEqual(vessel_card(box, [], [coarse])["label"], "thit_kho")
        self.assertEqual(match_region(box, [dict(coarse, box=[0, 0, 150, 150])]), [])
