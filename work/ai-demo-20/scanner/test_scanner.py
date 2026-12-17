import io
import unittest
from concurrent.futures import ThreadPoolExecutor

from fastapi.testclient import TestClient
from PIL import Image
from scanner import create_app, decode, merge, project


def row(label, box, score=0.83):
    return {"label": label, "box": box, "score": score, "mask": [], "grams": None}


class ScannerTests(unittest.TestCase):
    def test_tray_does_not_swallow_two_portions(self):
        scene = row("pho_bo", [0, 0, 100, 100])
        parts = [row("pho_bo", [0, 0, 45, 100]), row("pho_bo", [55, 0, 100, 100])]
        result = merge([], [scene], [], parts, tray_area=10000)
        self.assertEqual([o["box"] for o in result], [o["box"] for o in parts])

    def test_preserve_bread_if_filling_is_weak(self):
        box = [0, 0, 80, 100]
        result = merge(
            [row("banh_mi", box, 0.95)], [row("banh_mi_thit", box, 0.52)], [], []
        )
        self.assertEqual([o["label"] for o in result], ["banh_mi"])
        self.assertTrue(result[0]["review"])

    def test_weak_repeated_predictions_are_not_independent_votes(self):
        p = [10, 0, 200, 110]
        a = row("pho_bo", p, 0.94)
        b = row("bun_bo", p, 0.53)
        result = merge([a], [b], [b], [row("bun_bo", p, 0.68)])[0]
        self.assertTrue(result["review"])
        self.assertEqual(result["label"], "pho_bo")
        self.assertIn("bun_bo", result["alternatives"])
        self.assertFalse(result["mask"])
        self.assertTrue(merge([], [b], [b], [])[0]["review"])

    def test_disagreement_requires_corroboration(self):
        a = row("nem_nuong", [210, 130, 790, 500], 0.91)
        b = row("banh_xeo", [0, 0, 800, 460], 0.53)
        c = row("nem_nuong", [220, 155, 780, 450], 0.72)
        self.assertTrue(merge([a], [b], [], [])[0]["review"])
        picked = merge([a], [b], [c], [c])
        self.assertEqual([r["label"] for r in picked], ["nem_nuong"])
        self.assertEqual(picked[0]["box"], c["box"])
        self.assertIn("banh_xeo", picked[0]["alternatives"])

    def test_separate_servings_and_skip_tools(self):
        a = row("pho_bo", [0, 0, 80, 80])
        b = row("pho_bo", [96, 0, 170, 80])
        self.assertEqual(len(merge([a, b], [a, b], [a, b], [b])), 2)
        self.assertEqual(merge([], [row("spoon", [0, 0, 30, 90])], [], []), [])
        self.assertEqual(merge([], [row("banh_can", [0, 0, 30, 90], 0.35)], [], []), [])

    def test_clashing_bread(self):
        p = [0, 0, 100, 100]
        r = merge(
            [row("banh_mi", p)], [row("banh_mi_thit", p)], [row("banh_mi_khong", p)], []
        )
        self.assertEqual(r[0]["label"], "banh_mi")
        self.assertTrue(r[0]["review"])

    def test_projection_and_invalid_image(self):
        self.assertEqual(project([1, 2, 20, 30], (10, 20), (25, 60)), [11, 22, 25, 50])
        with self.assertRaises(ValueError):
            decode(b"not an image")

    def test_http_cache_and_isolation(self):
        buf = io.BytesIO()
        Image.new("RGB", (128, 128), "red").save(buf, "PNG")
        calls = []

        def predict(image, mode):
            calls.append(mode)
            return {"foods": [], "tools": [], "runs": []}

        with TestClient(create_app(predict)) as client:

            def post(mode):
                return client.post(
                    "/scan?mode=" + mode,
                    content=buf.getvalue(),
                    headers={"X-FoodAI": "scanner"},
                )

            self.assertEqual(client.post("/scan", content=b"a").status_code, 403)
            self.assertEqual(
                client.post(
                    "/scan", content=b"bad", headers={"X-FoodAI": "scanner"}
                ).status_code,
                400,
            )
            self.assertEqual(post("invalid").status_code, 422)
            self.assertEqual(
                client.post(
                    "/scan",
                    content=bytes(10 * 1024 * 1024 + 1),
                    headers={"X-FoodAI": "scanner"},
                ).status_code,
                413,
            )
            with ThreadPoolExecutor(4) as pool:
                rows = list(pool.map(post, ["auto"] * 4))
            self.assertEqual(sum(r.json()["cached"] for r in rows), 3)
            self.assertFalse(post("tray").json()["cached"])
            self.assertEqual(calls, ["auto", "tray"])
