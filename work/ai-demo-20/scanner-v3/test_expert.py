import unittest
from unittest.mock import patch

from expert import LABELS, MODEL, Expert
from PIL import Image


class TestExpert(unittest.TestCase):
    def test_labels(self):
        self.assertEqual(len(set(LABELS)), 58)
        self.assertEqual(
            [LABELS[i] for i in [17, 21, 27, 46, 48, 53, 57]],
            ["ca", "canh", "human", "pho", "rau", "thit_kho", "xoi"],
        )

    @patch("app.scanner_v31.expert.cv2.dnn.readNetFromONNX")
    @patch("pathlib.Path.read_bytes", return_value=b"untrusted")
    def test_refuse_wrong_weights(self, read, load):
        with self.assertRaises(ValueError):
            Expert()
        load.assert_not_called()

    @unittest.skipUnless(MODEL.exists(), "Optional ONNX missing")
    def test_empty(self):
        self.assertEqual(Expert().predict(Image.new("RGB", (280, 480))), [])

    def test_projection_and_filter(self):
        from unittest.mock import Mock

        model = Expert.__new__(Expert)
        model.net = Mock()
        model.net.forward.return_value = [
            [
                [0, 0, 640, 640, 0.8, 27],
                [0, 0, 640, 640, 0.05, 48],
                [0, 0, 640, 640, 0.9, 68],
                [20, 1, 30, 50, 0.7, 17],
                [160, 110, 640, 320, 0.8, 21],
            ]
        ]
        self.assertEqual(
            model.predict(Image.new("RGB", (320, 160))),
            [{"label": "canh", "box": [80, 0, 320, 80], "score": 0.8}],
        )
