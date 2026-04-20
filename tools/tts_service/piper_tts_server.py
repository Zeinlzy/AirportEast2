#!/usr/bin/env python3
import json
import os
import traceback
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from threading import Lock

import math

import numpy as np
from piper import PiperVoice
from scipy.signal import resample_poly

MODEL_PATH = os.getenv("PIPER_MODEL", "").strip()
CONFIG_PATH = os.getenv("PIPER_CONFIG", "").strip()
HOST = os.getenv("TTS_HOST", "127.0.0.1").strip() or "127.0.0.1"
PORT = int(os.getenv("TTS_PORT", "9102"))
DEFAULT_TARGET_SR = int(os.getenv("TTS_SAMPLE_RATE", "16000"))
USE_CUDA = os.getenv("PIPER_USE_CUDA", "false").strip().lower() in {"1", "true", "yes", "on"}

_VOICE = None
_VOICE_LOCK = Lock()


def get_voice() -> PiperVoice:
    global _VOICE
    if _VOICE is not None:
        return _VOICE

    with _VOICE_LOCK:
        if _VOICE is not None:
            return _VOICE

        if not MODEL_PATH:
            raise RuntimeError("PIPER_MODEL is not set")
        if not os.path.exists(MODEL_PATH):
            raise RuntimeError(f"PIPER_MODEL not found: {MODEL_PATH}")

        kwargs = {
            "model_path": MODEL_PATH,
            "use_cuda": USE_CUDA,
        }
        if CONFIG_PATH:
            kwargs["config_path"] = CONFIG_PATH

        print(f"[TTS] loading model={MODEL_PATH}, use_cuda={USE_CUDA}", flush=True)
        _VOICE = PiperVoice.load(**kwargs)
        print("[TTS] model ready", flush=True)

    return _VOICE


def _chunk_to_pcm16_bytes(chunk) -> tuple[bytes, int]:
    raw = chunk.audio_int16_bytes
    if raw is not None:
        return raw, int(chunk.sample_rate)

    arr = chunk.audio_int16_array
    if arr is None:
        return b"", int(chunk.sample_rate)

    return arr.astype("<i2", copy=False).tobytes(), int(chunk.sample_rate)


def _resample_pcm16(raw_pcm: bytes, src_rate: int, dst_rate: int) -> bytes:
    if not raw_pcm:
        return b""
    if src_rate <= 0 or dst_rate <= 0 or src_rate == dst_rate:
        return raw_pcm

    src = np.frombuffer(raw_pcm, dtype="<i2").astype(np.float32)
    if src.size <= 1:
        return raw_pcm

    # Use polyphase resampling with anti-aliasing filter.
    # Linear interpolation (np.interp) causes spectral aliasing which
    # produces the characteristic metallic / electromagnetic sound.
    gcd = math.gcd(src_rate, dst_rate)
    up = dst_rate // gcd
    down = src_rate // gcd
    dst = resample_poly(src, up, down)

    return np.clip(dst, -32768, 32767).astype("<i2").tobytes()


def synthesize_pcm_stream(text: str, target_sr: int):
    if not text:
        return

    voice = get_voice()
    for chunk in voice.synthesize(text):
        raw, sample_rate = _chunk_to_pcm16_bytes(chunk)
        if not raw:
            continue

        out = _resample_pcm16(raw, sample_rate, target_sr)
        if out:
            yield out


def synthesize_pcm(text: str, target_sr: int) -> bytes:
    if not text:
        return b""

    chunks: list[bytes] = []
    for part in synthesize_pcm_stream(text, target_sr):
        chunks.append(part)
    return b"".join(chunks)


class TtsHandler(BaseHTTPRequestHandler):
    # Use HTTP/1.1 so clients can start consuming before the connection is closed.
    protocol_version = "HTTP/1.1"

    def _write_chunk(self, payload: bytes):
        if not payload:
            return
        # HTTP/1.1 chunked transfer coding: <hex>\r\n<data>\r\n
        header = f"{len(payload):X}\r\n".encode("ascii")
        self.wfile.write(header)
        self.wfile.write(payload)
        self.wfile.write(b"\r\n")

    def _end_chunks(self):
        # terminating chunk
        self.wfile.write(b"0\r\n\r\n")

    def do_GET(self):
        if self.path == "/health":
            model_exists = bool(MODEL_PATH) and os.path.exists(MODEL_PATH)
            return self._json(
                200,
                {
                    "ok": model_exists,
                    "model": MODEL_PATH,
                    "config": CONFIG_PATH,
                    "port": PORT,
                    "targetSampleRate": DEFAULT_TARGET_SR,
                    "useCuda": USE_CUDA,
                    "modelLoaded": _VOICE is not None,
                    "streaming": True,
                    "transferEncoding": "chunked",
                },
            )
        return self._json(404, {"error": "not_found"})

    def do_POST(self):
        if self.path != "/tts/stream":
            return self._json(404, {"error": "not_found"})

        try:
            content_len = int(self.headers.get("Content-Length", "0"))
            raw = self.rfile.read(content_len) if content_len > 0 else b"{}"

            payload = json.loads(raw.decode("utf-8") or "{}")
            text = str(payload.get("text", "")).strip()
            target_sr = int(payload.get("sampleRate") or DEFAULT_TARGET_SR)

            if not text:
                return self._bytes(200, b"")

            # Stream bytes as they are synthesized (HTTP/1.1 chunked transfer).
            self.send_response(200)
            self.send_header("Content-Type", "application/octet-stream")
            self.send_header("Cache-Control", "no-cache")
            self.send_header("Transfer-Encoding", "chunked")
            self.send_header("Connection", "close")
            self.end_headers()

            try:
                for part in synthesize_pcm_stream(text, target_sr):
                    self._write_chunk(part)
                    self.wfile.flush()
                self._end_chunks()
                self.wfile.flush()
            except (BrokenPipeError, ConnectionResetError):
                return
            finally:
                self.close_connection = True
            return
        except Exception as ex:
            traceback.print_exc()
            return self._json(500, {"error": str(ex)})

    def _json(self, status_code: int, payload: dict):
        body = json.dumps(payload, ensure_ascii=False).encode("utf-8")
        self.send_response(status_code)
        self.send_header("Content-Type", "application/json; charset=utf-8")
        self.send_header("Content-Length", str(len(body)))
        self.send_header("Connection", "close")
        self.end_headers()
        self.wfile.write(body)

    def _bytes(self, status_code: int, payload: bytes):
        self.send_response(status_code)
        self.send_header("Content-Type", "application/octet-stream")
        self.send_header("Content-Length", str(len(payload)))
        self.send_header("Connection", "close")
        self.end_headers()
        self.wfile.write(payload)

    def log_message(self, fmt, *args):
        return


if __name__ == "__main__":
    server = ThreadingHTTPServer((HOST, PORT), TtsHandler)
    print(f"[TTS] serving at http://{HOST}:{PORT}", flush=True)
    server.serve_forever()
