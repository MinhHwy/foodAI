import json
import tempfile
import unittest
from pathlib import Path
from types import SimpleNamespace
from unittest.mock import Mock, patch

import numpy as np
import torch
from PIL import Image

from app import demo_v2 as demo
from tools.calibrate import calibrate


def rectangle(x, y, w, h):
    mask = np.zeros((100, 100), dtype=bool)
    mask[y:y+h, x:x+w] = True
    return mask


class DemoTest(unittest.TestCase):
    def test_scanner_checks_conflicts_per_region_with_one_expert_pass(self):
        from app.scanner_v31.scanner import Scanner

        boxes = [[0, 0, 45, 45], [55, 0, 100, 45]]
        detections = [SimpleNamespace(cls=np.array(0), conf=np.array(.81),
                                      xyxy=np.array([box])) for box in boxes]
        scanner = Scanner.__new__(Scanner)
        scanner.config = None
        scanner.old, scanner.new, scanner.expert = Mock(), Mock(), Mock()
        for model, label in [(scanner.old, "pho_bo"), (scanner.new, "bun_bo")]:
            model.names = [label]
            model.predict.return_value = [SimpleNamespace(boxes=detections, masks=None)]
        image = Image.fromarray(np.random.default_rng(1).integers(0, 256, (50, 100, 3), dtype=np.uint8))
        with patch("app.scanner_v31.scanner.scan_drawing", return_value=None), \
                patch("app.scanner_v31.scanner.auto_regions", return_value=False):
            for count in (2, 1, 0):
                scanner.expert.predict.reset_mock()
                scanner.expert.predict.return_value = [
                    dict(label="pho", box=box, score=.97) for box in boxes[:count]]
                items = scanner(image, "auto")["foods"]
                self.assertEqual([row["label"] for row in items], ["pho_bo"]*count + ["bun_bo"]*(2-count))
                self.assertEqual([row["box"] for row in items], boxes)
                self.assertTrue(all(row["review"] and row["grams"] is None for row in items))
                scanner.expert.predict.assert_called_once()
            # An expert that only knows one side of a conflict cannot arbitrate it.
            scanner.old.names, scanner.new.names = ["banh_khot"], ["banh_can"]
            scanner.expert.predict.reset_mock()
            scanner.expert.predict.return_value = [
                dict(label="banh_khot", box=box, score=.99) for box in boxes]
            items = scanner(image, "auto")["foods"]
            self.assertEqual([row["label"] for row in items], ["banh_can", "banh_can"])
            scanner.expert.predict.assert_not_called()

    def test_auto_tray_keeps_strong_local_label_outside_expert_vocabulary(self):
        from app.scanner_v31.scanner import Scanner

        boxes = [[0, 0, 45, 45], [55, 0, 100, 45]]
        image = Image.fromarray(np.random.default_rng(2).integers(0, 256, (50, 100, 3), dtype=np.uint8))
        scanner = Scanner.__new__(Scanner)
        scanner.config = None
        scanner.old, scanner.new, scanner.expert = Mock(), Mock(), Mock()
        scanner.old.predict.return_value = [SimpleNamespace(boxes=[], masks=None)]
        scanner.new.names = ["banh_can", "banh_cuon"]
        scanner.new.predict.side_effect = [
            [SimpleNamespace(boxes=[], masks=None)],
            [SimpleNamespace(boxes=[SimpleNamespace(cls=np.array(0), conf=np.array(.95),
                                                    xyxy=np.array([[0, 0, 45, 45]]))], masks=None)],
            [SimpleNamespace(boxes=[SimpleNamespace(cls=np.array(1), conf=np.array(.90),
                                                    xyxy=np.array([[0, 0, 45, 45]]))], masks=None)],
        ]
        scanner.expert.predict.return_value = [
            dict(label="banh_khot", box=box, score=.70) for box in boxes
        ]
        with patch("app.scanner_v31.scanner.scan_drawing", return_value=None), \
                patch("app.scanner_v31.scanner.find_containers", return_value=[(box, .95) for box in boxes]):
            result = scanner(image, "auto")

        self.assertTrue(result["tray"])
        self.assertEqual(result["regions"], boxes)
        self.assertEqual([row["box"] for row in result["foods"]], boxes)
        self.assertEqual([row["label"] for row in result["foods"]], ["banh_can", "banh_khot"])
        self.assertAlmostEqual(result["foods"][0]["score"], .95)
        self.assertEqual(result["foods"][0]["alternatives"], ["banh_khot"])
        self.assertTrue(all(row["review"] and row["grams"] is None for row in result["foods"]))
        scanner.expert.predict.assert_called_once_with(image)

    def test_scanner_uses_service_package_and_local_model_directory(self):
        from app.model_loader import BASE_DIR
        from app.scanner_v31 import expert, prepare_labels

        models = BASE_DIR / "models" / "scanner-v31"
        self.assertEqual(expert.MODEL, models / "fooddetector.onnx")
        self.assertEqual(prepare_labels.root, models / "clip31")
        with patch("app.scanner_v31.scanner.Scanner") as scanner, \
                patch.dict("os.environ", FOODAI_EXPERT="1"):
            self.assertIs(demo.load_scanner(), scanner.return_value)
            scanner.assert_called_once_with(expert=True)

    def setUp(self):
        self.config = dict(version=demo.VERSION, cm=dict(plate=20, chopstick=20, spoon=10),
                           confidence=.3, iou=.5, spread=.15, breadConfidence=.8,
                           plateRatio=.8, stickRatio=.1, spoonRatio=.4,
                           foods={"pho_bo": dict(minArea=20, maxArea=100, gPerCm2=2)})
        self.plate = rectangle(5, 5, 40, 40)
        self.food = rectangle(10, 10, 10, 10)

    def predict(self, *objects):
        boxes = []
        for label, mask, score in objects:
            y, x = np.nonzero(mask)
            boxes.append(SimpleNamespace(cls=np.array(demo.CLASSES.index(label)), conf=np.array(score),
                         xyxy=np.array([[x.min(), y.min(), x.max()+1, y.max()+1]])))
        model = Mock()
        model.predict.return_value = [SimpleNamespace(boxes=boxes,
            masks=SimpleNamespace(data=torch.tensor(np.array([o[1] for o in objects]))))]
        return demo.predict_demo(Image.new("RGB", (100, 100)), model, self.config)

    def test_preview_without_calibration(self):
        self.config = None
        rows = self.predict(("plate", self.plate, .95), ("pho_bo", self.food, .9))
        self.assertEqual([row["label"] for row in rows], ["pho_bo"])
        self.assertIsNone(rows[0]["estimatedGrams"])
        with tempfile.TemporaryDirectory() as directory:
            with self.assertRaises(FileNotFoundError):
                demo.load_demo(directory)

    def test_reference_geometry(self):
        tools = [("plate", self.plate), ("chopstick", rectangle(5, 5, 40, 2)),
                 ("spoon", rectangle(5, 5, 20, 5))]
        for tool in tools:
            self.assertAlmostEqual(demo.pixels_per_cm([tool], self.config), 2)
        for bad in ([], tools + [("plate", rectangle(5, 5, 60, 60))],
                    [("plate", rectangle(0, 0, 40, 40))], [("plate", rectangle(5, 5, 40, 20))]):
            self.assertIsNone(demo.pixels_per_cm(bad, self.config))
        for factor in (1, 2):
            mask = self.food.repeat(factor, 0).repeat(factor, 1)
            self.assertEqual(demo.grams("pho_bo", mask, factor*2, self.config), 50)
        for scale in (None, 0, float("nan"), 100):
            self.assertIsNone(demo.grams("pho_bo", self.food, scale, self.config))
        self.config["foods"]["pho_bo"]["gPerCm2"] = 1e8
        self.assertIsNone(demo.grams("pho_bo", self.food, 2, self.config))

    def test_food_instances(self):
        plate = ("plate", self.plate, .95)
        self.assertEqual(self.predict(plate), [])
        self.assertEqual(self.predict(), [])
        food = ("pho_bo", self.food, .9)
        other = rectangle(50, 50, 20, 20)
        rows = self.predict(plate, food, ("pho_bo", other, .8))
        self.assertEqual([row["estimatedGrams"] for row in rows], [50, 200])
        self.assertIsNone(self.predict(food)[0]["estimatedGrams"])
        for n in (50, 51):
            self.assertEqual(len(self.predict(*([food]*n))), 50)

    def test_bread(self):
        meat = ("banh_mi_thit", self.food, .94)
        rows = self.predict(meat, ("banh_mi", self.food, .8),
                            ("banh_mi_khong", rectangle(20, 10, 10, 10), .89))
        self.assertEqual([r["label"] for r in rows], ["banh_mi_thit", "banh_mi_khong"])
        self.assertEqual(self.predict(("banh_mi_thit", self.food, .6))[0]["label"], "banh_mi")
        self.assertEqual(self.predict(meat, ("banh_mi_khong", self.food, .91))[0]["label"], "banh_mi")

    def test_calibration_and_model_checks(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            weights = root / "demo-v2.pt"
            weights.write_bytes(b"fixture")
            for name, mask in [("tool", self.plate), ("food", self.food)]:
                Image.fromarray(mask).save(root / (name + ".png"))
            samples = [dict(scene=str(i), split="calibration", objects=[
                dict(label="plate", mask="tool.png"),
                dict(label="pho_bo", mask="food.png", grams=g)]) for i,g in enumerate([48,50,52])]
            manifest = dict(settings=self.config, samples=samples)
            config = calibrate(manifest, root, weights)
            self.assertEqual(config, calibrate(manifest, root, weights))
            self.assertEqual(config["foods"]["pho_bo"]["gPerCm2"], 2)
            samples.append(dict(scene="0", split="test"))
            with self.assertRaises(ValueError):
                calibrate(manifest, root, weights)
            (root / "demo-v2.json").write_text(json.dumps(config))
            with patch("app.demo_v2.YOLO") as loader:
                loader.return_value.task = "segment"
                loader.return_value.names = dict(enumerate(demo.CLASSES))
                self.assertEqual(demo.load_demo(root)[1], config)
                loader.return_value.names[0] = "bad"
                with self.assertRaises(ValueError):
                    demo.load_demo(root)
            weights.write_bytes(b"changed")
            with self.assertRaisesRegex(ValueError, "checksum"):
                demo.load_demo(root)
