"""Real FastAPI route + image/bbox conversion; download and detector are stubs."""
import unittest
from io import BytesIO
from decimal import Decimal
from unittest.mock import patch, AsyncMock
import httpx
from PIL import Image
from fastapi.testclient import TestClient
from app.main import app

class PredictHttpContractTest(unittest.TestCase):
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
