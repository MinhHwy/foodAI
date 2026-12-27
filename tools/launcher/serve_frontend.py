"""Serve the project on 5500 and configure this launch's loopback Spring port."""
import os
from http.server import SimpleHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from urllib.parse import urlsplit

FRONTEND = Path(__file__).resolve().parents[2] / "frontend"
BACKEND_PORT = int(os.environ.get("SERVER_PORT", "8080"))
if BACKEND_PORT not in (8080, 8081):
    raise ValueError("Unexpected local backend port")


class Frontend(SimpleHTTPRequestHandler):
    def __init__(self, *args, **kwargs):
        super().__init__(*args, directory=str(FRONTEND), **kwargs)

    def do_GET(self):
        if urlsplit(self.path).path != "/js/config/api-config.js":
            return super().do_GET()
        prefix = f'window.FOODAI_API_BASE_URL="http://127.0.0.1:{BACKEND_PORT}";\n'
        body = prefix.encode() + (FRONTEND / "js/config/api-config.js").read_bytes()
        self.send_response(200)
        self.send_header("Content-Type", "text/javascript")
        self.send_header("Cache-Control", "no-store")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)


if __name__ == "__main__":
    ThreadingHTTPServer(("127.0.0.1", 5500), Frontend).serve_forever()
