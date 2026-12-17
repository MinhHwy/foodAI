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

    def test_predict_multipart_valid_image_returns_200_and_normalized_bbox(self):
        buffer=BytesIO();Image.new('RGB',(640,640),'white').save(buffer,format='JPEG')
        prediction={'food_name':'banh_mi','class_id':4,'confidence':0.91,'bounding_box':{'x1':100,'y1':120,'x2':500,'y2':520}}
        with patch('app.main.predict_food',return_value=[prediction]) as detector:
            result=self.client.post('/predict-multipart',files={'file':('banh_mi.jpg',buffer.getvalue(),'image/jpeg')})
        self.assertEqual(result.status_code,200)
        data=result.json()
        self.assertEqual(data['modelVersion'],'foodai-yolov8-v1')
        self.assertEqual(len(data['predictions']),1)
        box=data['predictions'][0]
        self.assertEqual(box['label'],'banh_mi')
        self.assertIsNone(box['estimatedGrams'])
        x,y,w,h=[Decimal(str(box[k])) for k in ['bboxX','bboxY','bboxWidth','bboxHeight']]
        self.assertLessEqual(x+w/2,1);self.assertLessEqual(y+h/2,1)
        self.assertGreaterEqual(x-w/2,0);self.assertGreaterEqual(y-h/2,0)
        detector.assert_called_once()

    def test_predict_multipart_rejects_invalid_mime_400_and_oversized_413(self):
        bad=self.client.post('/predict-multipart',files={'file':('note.txt',b'hello','text/plain')})
        self.assertEqual(bad.status_code,400)
        oversized=self.client.post('/predict-multipart',files={'file':('big.jpg',b'\x00'*(10*1024*1024+1),'image/jpeg')})
        self.assertEqual(oversized.status_code,413)

    def test_predict_and_multipart_require_api_key_when_configured_401(self):
        buffer=BytesIO();Image.new('RGB',(32,32),'white').save(buffer,format='PNG')
        with patch.dict('os.environ',{'FOODAI_AI_API_KEY':'secret-test-key'}):
            r1=self.client.post('/predict-multipart',files={'file':('a.png',buffer.getvalue(),'image/png')})
            self.assertEqual(r1.status_code,401)
            r2=self.client.post('/predict-multipart',headers={'X-API-Key':'wrong'},files={'file':('a.png',buffer.getvalue(),'image/png')})
            self.assertEqual(r2.status_code,401)
            with patch('app.main.predict_food',return_value=[]):
                r3=self.client.post('/predict-multipart',headers={'X-API-Key':'secret-test-key'},files={'file':('a.png',buffer.getvalue(),'image/png')})
            self.assertEqual(r3.status_code,200)

    def test_health_reports_model_loaded_and_20_classes(self):
        class FakeModel:
            task='segment'
            names={i:f'cls_{i}' for i in range(20)}
        app.state.model=FakeModel()
        app.state.model_path='/app/models/foodai-yolov8-seg-v1.pt'
        res=self.client.get('/health')
        self.assertEqual(res.status_code,200)
        body=res.json()
        self.assertTrue(body['model_loaded'])
        self.assertEqual(body['class_count'],20)
        self.assertEqual(body['model_task'],'segment')
