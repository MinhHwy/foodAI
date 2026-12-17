import unittest

from bread import refine_bread
from PIL import Image, ImageDraw


def item(label, score=0.55, box=(0, 0, 96, 96)):
    return {
        "label": label,
        "score": score,
        "source": "V2 · 416",
        "box": list(box),
        "mask": [],
        "grams": 100,
        "alternatives": [],
    }


def passes(*items):
    return [{"name": "V2 · 416", "items": items}]


class BreadTests(unittest.TestCase):
    def setUp(self):
        self.plain = Image.new("RGB", (96, 96), (223, 164, 99))
        self.filled = self.plain.copy()
        ImageDraw.Draw(self.filled).rectangle((12, 32, 83, 54), fill=(45, 131, 42))
        self.generic = item("banh_mi")

    def test_specific_in_original_image_coordinates(self):
        candidate = item("banh_mi_thit", 0.63)
        source = passes(candidate)
        out = refine_bread(self.filled, self.generic, source)
        self.assertEqual(out["label"], "banh_mi_thit")
        self.assertEqual(out["score"], candidate["score"])
        self.assertEqual(out["box"], self.generic["box"])
        self.assertTrue(out["review"])
        self.assertIsNone(out["grams"])
        self.assertIn("banh_mi", out["alternatives"])
        self.assertEqual(self.generic["label"], "banh_mi")
        self.assertEqual(candidate["grams"], 100)

    def test_only_appearance_cannot_imply_meat(self):
        self.assertEqual(
            refine_bread(self.filled, self.generic, passes(self.generic))["label"],
            "banh_mi",
        )
        self.assertEqual(
            refine_bread(self.plain, self.generic, passes(self.generic))["label"],
            "banh_mi",
        )

    def test_plain_requires_model_and_visual_evidence(self):
        source = passes(item("banh_mi_khong", 0.42))
        self.assertEqual(
            refine_bread(self.plain, self.generic, source)["label"], "banh_mi_khong"
        )
        self.assertEqual(
            refine_bread(self.filled, self.generic, source)["label"], "banh_mi"
        )

    def test_keep_nonbread_and_other_regions(self):
        source = passes(item("banh_mi_thit", 0.88))
        other = item("com_ga")
        self.assertIs(refine_bread(self.filled, other, source), other)
        distant = passes(item("banh_mi_thit", 0.95, (100, 0, 180, 96)))
        self.assertEqual(
            refine_bread(self.filled, self.generic, distant)["label"], "banh_mi"
        )

    def test_recover_only_weak_conflict_with_matching_expert_and_v2(self):
        weak = item("goi_cuon", 0.39)
        runs = passes(item("banh_mi_khong", 0.34), item("banh_mi", 0.33))
        self.assertIs(refine_bread(self.plain, weak, runs), weak)
        runs.append({"name": "FoodDetector", "items": [item("banh_mi", 0.96)]})
        result = refine_bread(self.plain, weak, runs)
        self.assertEqual(result["label"], "banh_mi_khong")
        self.assertIn("goi_cuon", result["alternatives"])
        self.assertTrue(result["review"])
        self.assertIs(refine_bread(self.filled, weak, runs), weak)
        strong = item("goi_cuon", 0.78)
        self.assertIs(refine_bread(self.plain, strong, runs), strong)
        runs[-1]["items"][0]["box"] = [120, 120, 180, 180]
        self.assertIs(refine_bread(self.plain, weak, runs), weak)

    def test_mixed_evidence_needs_confirmation(self):
        source = passes(item("banh_mi_thit", 0.65), item("banh_mi_khong", 0.62))
        self.assertEqual(
            refine_bread(self.filled, self.generic, source)["label"], "banh_mi"
        )
