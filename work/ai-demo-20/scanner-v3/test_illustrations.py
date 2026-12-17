import unittest
from unittest.mock import patch

import numpy as np
from illustrations import classify, drawing_regions, scan_drawing
from PIL import Image, ImageDraw
from prepare_labels import VOCAB


class IllustrationTests(unittest.TestCase):
    def setUp(self):
        self.img = Image.new("RGB", (420, 390), "#173235")
        draw = ImageDraw.Draw(self.img)
        for x, y in ((30, 30), (247, 29), (38, 223), (218, 219)):
            draw.ellipse((x, y, x + 118, y + 95), "#eda047", "#8e3331", width=5)
            draw.rectangle((x + 5, y + 46, x + 110, y + 52), "#2d9e33")
        draw.rectangle((400, 0, 419, 389), "white")

    def test_regions_without_border_strip(self):
        regions = drawing_regions(self.img)
        self.assertEqual(len(regions), 4)
        for (box, mask), (x, y) in zip(
            regions, [(90, 75), (300, 75), (99, 270), (280, 260)]
        ):
            self.assertTrue(box[0] < x < box[2] and box[1] < y < box[3])
            self.assertGreater(len(mask), 3)

    def test_no_automatic_switch_for_blank_or_textured_picture(self):
        self.assertFalse(drawing_regions(Image.new("RGB", (260, 240), "white")))
        noise = np.random.default_rng(1).integers(0, 255, (240, 260, 3), dtype="uint8")
        self.assertFalse(drawing_regions(Image.fromarray(noise)))
        self.assertFalse(drawing_regions(self.img.crop((13, 10, 166, 146))))

    def test_negative_and_weak_scores_abstain(self):
        keys = [s.split("|")[0] for s in VOCAB.splitlines()]
        scores = np.zeros(len(keys))
        scores[keys.index("taco")] = 0.1
        self.assertIsNone(classify(scores)[0])
        scores[keys.index("unknown")] = 0.34
        self.assertIsNone(classify(scores)[0])

    def test_wrap_family_needs_corroboration_when_sandwich_leads(self):
        keys = [s.split("|")[0] for s in VOCAB.splitlines()]
        scores = np.zeros(len(keys))
        scores[keys.index("sandwich")] = 0.310
        scores[keys.index("burrito")] = 0.306
        self.assertEqual(classify(scores)[0], "sandwich")
        scores[keys.index("wrap")] = 0.292
        label, alternatives = classify(scores)
        self.assertEqual(label, "cuon")
        self.assertIn("sandwich", alternatives)
        scores[keys.index("sandwich")] = 0.36
        self.assertEqual(classify(scores)[0], "sandwich")

    def test_low_noise_photograph_on_solid_background(self):
        a = np.asarray(self.img).copy()
        # Small variations across nearly flat areas of a plate are not ink fills.
        _, x = np.indices(a.shape[:2])
        ink = (a != a[0, 0]).any(axis=2)
        a[ink] += (x[ink] % 5).astype(np.uint8)[:, None]
        self.assertFalse(drawing_regions(Image.fromarray(a)))

    @patch("app.scanner_v31.illustrations.predict_scores", return_value=None)
    def test_missing_model_manual_review_without_wrong_food(self, predict):
        result = scan_drawing(self.img, "auto")
        self.assertEqual(len(result["foods"]), 4)
        for food in result["foods"]:
            self.assertIsNone(food["label"])
            self.assertIsNone(food["grams"])
            self.assertIsNone(food["score"])
        self.assertFalse(result["calibrated"])
        self.assertIn("CLIP", " ".join(result["warnings"]))

    def test_roi_keeps_original_coordinates(self):
        roi = [21, 14, 178, 152]
        with patch("app.scanner_v31.illustrations.predict_scores", return_value=None):
            data = scan_drawing(self.img, "drawing", roi)
        self.assertEqual(data["regions"], [roi])
        self.assertEqual(data["foods"][0]["box"], roi)
        self.assertEqual(data["runs"][0]["region"], roi)
