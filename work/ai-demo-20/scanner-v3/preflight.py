"""Read-only local check before the demonstration. Does not restart services."""

from hashlib import sha256
from pathlib import Path
from urllib.parse import urlsplit

from benchmark import URL, client, sample, scan
from expert import MODEL, SHA256


def check():
    here = Path(__file__).resolve().parent
    models = here.parents[2] / "foodai-ai-service" / "models"
    for path in [models / "best.pt", models / "demo-v2.pt", MODEL]:
        digest = sha256(path.read_bytes()).hexdigest()
        if path.stat().st_size < 1000000 or (path == MODEL and digest != SHA256):
            raise ValueError(f"Check weights: {path.name}")
        print(path.name, digest)
    with client() as session:
        for port in (8003, 8002):
            url = f"http://127.0.0.1:{port}/"
            try:
                response = session.get(url, timeout=8, allow_redirects=False)
                if response.status_code != 200:
                    raise ValueError(f"HTTP {response.status_code}")
                if port == 8003 and "Scanner V3" not in response.text:
                    raise ValueError("Incorrect Scanner page")
                print("Ready", url)
            except Exception as exc:
                if port == 8003:
                    raise
                print("Backup unavailable", exc)
        assert urlsplit(URL).hostname == "127.0.0.1"
        for name, labels in {
            "tray": ["canh", "rau", "ca", "thit_kho_trung"],
            "nem": ["nem_nuong"],
            "pho": ["pho_bo"],
        }.items():
            result, ms = scan(session, sample(name), refresh=True)
            actual = [r["label"] for r in result["foods"] if r["kind"] != "sauce"]
            print(
                name,
                actual,
                ms,
                "ms",
                "expert",
                result["expert"],
                "calibrated",
                result["calibrated"],
            )
            if actual != labels or not result["expert"]:
                raise RuntimeError(
                    "Check sample and local model versions before demonstrating"
                )
            if not result["calibrated"] and any(
                r["grams"] is not None for r in result["foods"]
            ):
                raise RuntimeError("Unexpected weight estimate")
    print("Ready for supervised local demo")


if __name__ == "__main__":
    check()
