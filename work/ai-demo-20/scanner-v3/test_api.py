"""Run directly against the local live service; discovery remains offline by default."""

import io
import os
import unittest
from concurrent.futures import ThreadPoolExecutor

from benchmark import HEADER, URL, client, sample, scan
from PIL import Image, ImageEnhance, ImageFilter


def picture(fmt="PNG", size=(160, 100), color=120, **kwargs):
    with io.BytesIO() as output:
        Image.new("L", size, color).save(output, fmt, **kwargs)
        return output.getvalue()


@unittest.skipUnless(
    __name__ == "__main__" or os.environ.get("SCANNER_LIVE") == "1",
    "requires running Scanner V3",
)
class Live(unittest.TestCase):
    def setUp(self):
        self.s = client()
        self.addCleanup(self.s.close)

    def predict(self, data, **params):
        result, _ = scan(self.s, data, **params)
        foods = result["foods"]
        self.assertEqual(len(foods), len({f["id"] for f in foods}))
        for food in foods:
            x, y, r, b = food["box"]
            self.assertTrue(
                0 <= x < r <= result["width"] and 0 <= y < b <= result["height"]
            )
            if not result["calibrated"] or food["review"]:
                self.assertIsNone(food["grams"])
            if food["label"] is None:
                self.assertTrue(food["review"])
                self.assertEqual(food["status"], "unknown")
            self.assertNotIn(food["label"], ("plate", "spoon", "chopstick"))
            for u, v in food["mask"]:
                self.assertTrue(
                    0 <= u <= result["width"] and 0 <= v <= result["height"]
                )
        return result

    def reject(self, data, status, headers=HEADER, **params):
        response = self.s.post(
            URL,
            data=data,
            headers=headers,
            params=params,
            timeout=30,
            allow_redirects=False,
        )
        self.assertIn(response.status_code, status)

    def test_nem(self):
        self.assertEqual(
            [f["label"] for f in self.predict(sample("nem"))["foods"]], ["nem_nuong"]
        )

    def test_pho(self):
        self.assertEqual(
            [f["label"] for f in self.predict(sample("pho"))["foods"]], ["pho_bo"]
        )

    def test_tray(self):
        for mode in ("auto", "tray"):
            with self.subTest(mode=mode):
                result = self.predict(sample("tray"), mode=mode)
                mains = [f for f in result["foods"] if f["kind"] != "sauce"]
                print(
                    mode,
                    [(f["label"], f["box"], f["status"]) for f in mains],
                    flush=True,
                )
                self.assertEqual(len(mains), 4)
                ids = set()
                for cx, cy in [(270, 67), (170, 170), (370, 170), (290, 300)]:
                    matches = [
                        f
                        for f in mains
                        if f["box"][0] < cx < f["box"][2]
                        and f["box"][1] < cy < f["box"][3]
                    ]
                    self.assertEqual(len(matches), 1)
                    ids.add(matches[0]["id"])
                self.assertEqual(len(ids), 4)
                self.assertEqual(matches[0]["label"], "thit_kho_trung")
                self.assertTrue(
                    any(
                        p["name"] == "V2 · 640" and not p["region"]
                        for p in result["runs"]
                    )
                )
                if result["expert"]:
                    self.assertEqual(
                        [f["label"] for f in mains],
                        ["canh", "rau", "ca", "thit_kho_trung"],
                    )

    def test_family(self):
        result = self.predict(sample("family"))
        print("family", [(f["label"], f["box"]) for f in result["foods"]], flush=True)
        self.assertGreaterEqual(sum(f["kind"] != "sauce" for f in result["foods"]), 2)

    def test_roi(self):
        data = sample("tray")
        top = self.predict(data, mode="single", roi="200,10,361,136")
        if top["expert"]:
            self.assertEqual(top["foods"][0]["label"], "canh")
        region = "196,226,383,372"
        result = self.predict(data, mode="single", roi=region)
        self.assertEqual((result["width"], result["height"]), (516, 387))
        self.assertTrue(result["foods"])
        for f in result["foods"]:
            x, y, r, b = f["box"]
            self.assertTrue(196 <= x < r <= 383 and 226 <= y < b <= 372)
        self.assertEqual(
            self.predict(data, mode="single", roi=region, refresh=False)["foods"],
            result["foods"],
        )

    def test_bad_roi(self):
        for roi in (
            "x",
            "1,2,3",
            "-10,1,300,300",
            "100,100,10,10",
            "1,1,2,2",
            "0,0,1000,1000",
        ):
            with self.subTest(roi=roi):
                self.reject(sample("tray"), [400, 422], mode="single", roi=roi)

    def test_input(self):
        for data in (
            b"",
            b"fake jpg",
            picture(size=(47, 200)),
            sample("nem")[:200],
            picture("BMP"),
        ):
            with self.subTest(length=len(data)):
                self.reject(data, [400])
        self.reject(picture(), [422], mode="unknown")
        self.reject(picture(), [403], headers={})
        self.reject(picture(), [400], headers=dict(HEADER, Host="example.org"))
        self.reject(b"a" * (10 * 1024 * 1024 + 1), [413])

    def test_blank(self):
        for fmt, color in (("JPEG", 0), ("PNG", 255), ("WEBP", 128)):
            with self.subTest(fmt=fmt):
                result = self.predict(picture(fmt, color=color))
                self.assertEqual(result["foods"], [])
                self.assertTrue(result["warnings"])

    def test_exif(self):
        exif = Image.Exif()
        exif[274] = 6
        result = self.predict(picture("JPEG", exif=exif))
        self.assertEqual((result["width"], result["height"]), (100, 160))

    def test_degraded(self):
        with Image.open(io.BytesIO(sample("nem"))) as raw:
            for variant in (
                ImageEnhance.Brightness(raw).enhance(0.15),
                raw.filter(ImageFilter.GaussianBlur(8)),
            ):
                with self.subTest(variant=variant), io.BytesIO() as data:
                    variant.save(data, "PNG")
                    result = self.predict(data.getvalue())
                    self.assertTrue(result["warnings"])
                    self.assertTrue(
                        all(f["review"] and f["grams"] is None for f in result["foods"])
                    )

    def test_isolation(self):
        cases = [
            ("nem", "auto"),
            ("pho", "single"),
            ("tray", "auto"),
            ("tray", "single"),
        ]
        reference = {c: self.predict(sample(c[0]), mode=c[1])["foods"] for c in cases}

        def post(job):
            c, refresh = job
            with client() as s:
                return scan(s, sample(c[0]), mode=c[1], refresh=refresh)[0]["foods"]

        with ThreadPoolExecutor(max_workers=4) as pool:
            jobs = [(c, refresh) for refresh in (True, False) for c in cases]
            for (c, _), foods in zip(jobs, pool.map(post, jobs)):
                self.assertEqual(foods, reference[c])


if __name__ == "__main__":
    unittest.main(verbosity=2)
