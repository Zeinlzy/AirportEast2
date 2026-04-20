#!/usr/bin/env python3
import json
import os
import traceback
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

from vocotype_engine import TARGET_SR, get_engine, transcribe_pcm

HOST = os.getenv("ASR_HOST", "127.0.0.1")
PORT = int(os.getenv("ASR_PORT", "9001"))


class AsrHandler(BaseHTTPRequestHandler):

    def do_GET(self):
        if self.path == "/health":
            return self._json(200, {
                "ok": True,
                "engine": "vocotype-funasr",
                "targetSampleRate": TARGET_SR,
                "modelLoaded": True,
            })
        return self._json(404, {"error": "not_found"})

    def do_POST(self):
        if self.path not in ("/asr/partial", "/asr/final"):
            return self._json(404, {"error": "not_found"})

        try:
            content_len = int(self.headers.get("Content-Length", "0"))
            raw = self.rfile.read(content_len) if content_len > 0 else b""
            sample_rate = int(self.headers.get("X-Sample-Rate", str(TARGET_SR)))

            text = transcribe_pcm(raw, sample_rate, self.path == "/asr/final")
            return self._json(200, {"text": text})
        except Exception as ex:
            traceback.print_exc()
            return self._json(500, {"error": str(ex), "text": ""})

    def _json(self, status_code: int, payload: dict):
        body = json.dumps(payload, ensure_ascii=False).encode("utf-8")
        self.send_response(status_code)
        self.send_header("Content-Type", "application/json; charset=utf-8")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def log_message(self, fmt, *args):
        return


if __name__ == "__main__":
    get_engine()
    server = ThreadingHTTPServer((HOST, PORT), AsrHandler)
    print(f"[ASR] serving VocoType/FunASR at http://{HOST}:{PORT}", flush=True)
    server.serve_forever()

