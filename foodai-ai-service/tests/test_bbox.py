import unittest
import random
from decimal import Decimal
from app.bbox import normalized_bbox

class BboxContractTest(unittest.TestCase):
    def check(self, box, w=640, h=640):
        result = normalized_bbox(box, w, h)
        x,y,width,height = [Decimal(str(result[k])) for k in ("bboxX","bboxY","bboxWidth","bboxHeight")]
        self.assertGreater(width,0); self.assertGreater(height,0)
        self.assertGreaterEqual(x-width/2,0); self.assertGreaterEqual(y-height/2,0)
        self.assertLessEqual(x+width/2,1); self.assertLessEqual(y+height/2,1)
        for value in (x,y,width,height): self.assertEqual(value,value.quantize(Decimal('.000001')))
        return result

    def test_edges_and_odd_tick_width(self):
        for b in [dict(x1=48.13,y1=231.35,x2=640,y2=618.12),dict(x1=0,y1=0,x2=640,y2=640),dict(x1=0,y1=0,x2=.00001,y2=.00001),dict(x1=639.99999,y1=639.99999,x2=640,y2=640)]:self.check(b)

    def test_random_boxes(self):
        rng=random.Random(42)
        for _ in range(3000):
            a,b=sorted(rng.sample(range(64001),2));c,d=sorted(rng.sample(range(64001),2))
            self.check(dict(x1=a/100,y1=c/100,x2=b/100,y2=d/100))

    def test_reject_invalid(self):
        for b in [dict(x1=-1,y1=0,x2=2,y2=3),dict(x1=0,y1=0,x2=0,y2=3),dict(x1=float('nan'),y1=0,x2=2,y2=3)]:
            with self.assertRaises(ValueError):normalized_bbox(b,640,640)
