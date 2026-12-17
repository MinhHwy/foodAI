"""Real FastAPI route + image/bbox conversion; download and detector are stubs."""
import unittest
from io import BytesIO
from decimal import Decimal
from unittest.mock import patch, AsyncMock, Mock
import httpx
from PIL import Image
from fastapi.testclient import TestClient
from app.main import app

class PredictHttpContractTest(unittest.TestCase):
    def test_unknown_version_cannot_label_v1_predictions(self):
        with patch.dict("os.environ", FOODAI_MODEL_VERSION="foodai-scanner-typo"), \
                patch("app.main.load_model") as legacy:
            with self.assertRaisesRegex(ValueError, "FOODAI_MODEL_VERSION"):
                with TestClient(app):
                    pass
            legacy.assert_not_called()

    def test_integrated_scanner_keeps_individual_regions_and_direct_upload_v1(self):
        url = "https://res.cloudinary.com/test.jpg"
        data = BytesIO()
        Image.new("RGB", (120, 80)).save(data, "PNG")
        model = Mock()
        model.return_value = {
            "width": 120, "height": 80, "calibrated": False,
            "foods": [
                dict(kind="food", label="ca", box=[0, 0, 60, 40], score=.91, grams=140),
                dict(kind="food", label="ca", box=[60, 0, 120, 40], score=.77),
                dict(kind="sauce", label=None, box=[1, 1, 8, 8], score=None),
                dict(kind="food", label="plate", box=[0, 0, 120, 80], score=.68),
                dict(kind="vessel", label=None, box=[0, 40, 60, 80], score=None),
                dict(kind="drawing", label="taco", box=[60, 40, 120, 80], score=None)
            ]}
        with patch.dict("os.environ", FOODAI_MODEL_VERSION="foodai-scanner-v3.1"), \
                patch("app.main.load_scanner", return_value=model) as loader, \
                patch("app.main.predict_food", return_value=[]) as direct, \
                patch("app.main.httpx.AsyncClient") as download, TestClient(app) as client:
            download.return_value.__aenter__.return_value.get = AsyncMock(
                return_value=httpx.Response(200, content=data.getvalue(), request=httpx.Request("GET", url)))
            self.assertEqual(client.post("/predict",json=dict(sessionId=1,imageUrl="http://localhost/")).status_code,400)
            download.assert_not_called()
            body = client.post("/predict",json=dict(sessionId=1,imageUrl=url)).json()
            self.assertEqual(body["modelVersion"], "foodai-scanner-v3.1")
            rows = body["predictions"]
            self.assertEqual([r["label"] for r in rows], ["ca", "ca", "chua_ro_mon", "taco"])
            self.assertEqual([r["confidence"] for r in rows], [.91,.77,0,0])
            self.assertEqual([r["bboxX"] for r in rows], [.25,.75,.25,.75])
            self.assertTrue(all(r["estimatedGrams"] is None for r in rows))
            self.assertEqual(model.call_args.args[1], "auto")
            self.assertEqual(client.post("/api/v1/recognize", files={"file": ("test.png",data.getvalue(),"image/png")}).status_code,200)
            self.assertIs(direct.call_args.kwargs["model"], model.old)
            loader.assert_called_once()
            model.assert_called_once()

    def test_scanner_health_reports_expert_availability(self):
        from pathlib import Path
        from tempfile import TemporaryDirectory
        from app.demo_v2 import CLASSES

        module = "app.scanner_v31.scanner"
        with TemporaryDirectory() as directory:
            root = Path(directory)
            (root / "models").mkdir()
            (root / "models/demo-v2.pt").touch()
            invalid = root / "fooddetector.onnx"
            invalid.write_bytes(b"invalid checksum")
            with patch.dict("os.environ", FOODAI_MODEL_VERSION="foodai-scanner-v3.1",
                            FOODAI_EXPERT="1"), \
                    patch(module + ".BASE_DIR", root), \
                    patch(module + ".load_model", return_value=Mock(names=dict(enumerate(CLASSES[:20])))), \
                    patch(module + ".load_candidate"), \
                    patch("app.scanner_v31.expert.MODEL", invalid), TestClient(app) as client:
                health = client.get("/health").json()
                self.assertTrue(health["model_loaded"])
                self.assertIs(health.get("expert_loaded"), False)

        with patch.dict("os.environ", FOODAI_MODEL_VERSION="foodai-scanner-v3.1"), \
                patch("app.main.load_scanner", return_value=Mock(expert=object())), \
                TestClient(app) as client:
            self.assertIs(client.get("/health").json().get("expert_loaded"), True)

        with patch.dict("os.environ", FOODAI_MODEL_VERSION="foodai-yolov8-v1"), \
                patch("app.main.load_model"), TestClient(app) as client:
            self.assertNotIn("expert_loaded", client.get("/health").json())

    def test_scanner_empty_or_tool_only_image(self):
        from app.demo_v2 import scanner_predictions
        self.assertEqual(scanner_predictions({"foods": [],"width":100,"height":100}), [])
        row = dict(label="spoon",kind="food",box=[0,0,10,10],score=.8)
        self.assertEqual(scanner_predictions({"foods":[row],"width":100,"height":100}),[])

    def test_demo_lifespan_and_orientation(self):
        image = Image.new("RGB", (50, 30))
        exif = image.getexif()
        exif[274] = 6
        data = BytesIO()
        image.save(data, "JPEG", exif=exif)
        url = "https://res.cloudinary.com/test.jpg"
        row = dict(label="pho_bo", confidence=.9, estimatedGrams=120,
                   bboxX=.5, bboxY=.5, bboxWidth=1, bboxHeight=1)
        with patch.dict("os.environ", FOODAI_MODEL_VERSION="foodai-yolov8-v2"), \
                patch("app.main.load_model"), patch("app.main.load_demo", return_value=(object(), {})) as loader, \
                patch("app.main.predict_demo", return_value=[row]) as detect, \
                patch("app.main.httpx.AsyncClient") as download, TestClient(app) as client:
            download.return_value.__aenter__.return_value.get = AsyncMock(
                return_value=httpx.Response(200, content=data.getvalue(), request=httpx.Request("GET", url)))
            result = client.post("/predict", json=dict(sessionId=1, imageUrl=url))
            self.assertEqual(result.json(), dict(modelVersion="foodai-yolov8-v2", predictions=[row]))
            self.assertEqual(detect.call_args.args[0].size, (30, 50))
            download.return_value.__aenter__.return_value.get = AsyncMock(
                return_value=httpx.Response(200, content=b"x" * 10485761, request=httpx.Request("GET", url)))
            self.assertEqual(client.post("/predict", json=dict(sessionId=1, imageUrl=url)).status_code, 400)
            detect.assert_called_once()
            loader.assert_called_once()

    def test_bad_download(self):
        url = "https://res.cloudinary.com/test.jpg"
        with patch("app.main.httpx.AsyncClient") as download:
            for status, body, expected in [(200, b"", 400), (200, b"x" * 10485761, 413), (302, b"", 502)]:
                download.return_value.__aenter__.return_value.get = AsyncMock(
                    return_value=httpx.Response(status, content=body, request=httpx.Request("GET", url)))
                self.assertEqual(self.client.post("/predict", json=dict(sessionId=1, imageUrl=url)).status_code, expected)

    def setUp(self):
        app.state.model = object()  # No lifespan/model loading, no inference.
        self.client = TestClient(app)

    def tearDown(self):
        self.client.close()
        del app.state.model

    def test_url_predict_edge_box_satisfies_java_decimal_contract(self):
        buffer=BytesIO();Image.new('RGB',(640,640),'white').save(buffer,format='PNG')
        image_url='https://res.cloudinary.com/test-only.png'
        response=httpx.Response(200,content=buffer.getvalue(),request=httpx.Request('GET',image_url))
        prediction={'food_name':'pho_bo','class_id':17,'confidence':.813,'bounding_box':{'x1':48.13,'y1':231.35,'x2':640,'y2':618.12}}
        with patch('app.main.predict_food',return_value=[prediction]) as detector, patch('app.main.httpx.AsyncClient') as download:
            download.return_value.__aenter__.return_value.get=AsyncMock(return_value=response)
            result=self.client.post('/predict',json={'sessionId':12,'imageUrl':image_url})
        self.assertEqual(result.status_code,200);data=result.json()
        self.assertEqual(data['modelVersion'],'foodai-yolov8-v1')
        box=data['predictions'][0];self.assertEqual(box['label'],'pho_bo');self.assertIsNone(box['estimatedGrams'])
        x,y,w,h=[Decimal(str(box[k])) for k in ['bboxX','bboxY','bboxWidth','bboxHeight']]
        self.assertLessEqual(x+w/2,1);self.assertLessEqual(y+h/2,1)
        self.assertGreaterEqual(x-w/2,0);self.assertGreaterEqual(y-h/2,0)
        detector.assert_called_once()

    def test_untrusted_url_rejected_before_download(self):
        with patch('app.main.httpx.AsyncClient') as download:
            result=self.client.post('/predict',json={'sessionId':12,'imageUrl':'http://127.0.0.1/private'})
        self.assertEqual(result.status_code,400);download.assert_not_called()
