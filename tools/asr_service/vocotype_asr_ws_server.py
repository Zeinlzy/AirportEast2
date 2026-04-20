#!/usr/bin/env python3
import asyncio
import json
import os
import time
import traceback
from dataclasses import dataclass

import websockets

from vocotype_engine import TARGET_SR, get_engine, transcribe_pcm

PORT = int(os.getenv("ASR_WS_PORT", "9002"))
HOST = os.getenv("ASR_WS_HOST", "127.0.0.1")
PATH = os.getenv("ASR_WS_PATH", "/asr/ws")

PARTIAL_INTERVAL_MS = int(os.getenv("ASR_PARTIAL_INTERVAL_MS", "550"))
WINDOW_SEC = float(os.getenv("ASR_PARTIAL_WINDOW_SEC", "10"))
MAX_BUFFER_SEC = float(os.getenv("ASR_MAX_BUFFER_SEC", "30"))
MIN_PARTIAL_AUDIO_MS = int(os.getenv("ASR_MIN_PARTIAL_AUDIO_MS", "650"))
PARTIAL_TIMEOUT_SEC = float(os.getenv("ASR_PARTIAL_TIMEOUT_SEC", "15"))
FINAL_TIMEOUT_SEC = float(os.getenv("ASR_FINAL_TIMEOUT_SEC", "30"))


@dataclass
class ConnState:
    input_sr: int = TARGET_SR
    pcm: bytearray = None
    last_partial_at: float = 0.0
    last_partial_text: str = ""
    partial_in_flight: bool = False

    def __post_init__(self):
        if self.pcm is None:
            self.pcm = bytearray()

    def reset(self):
        self.pcm = bytearray()
        self.last_partial_at = 0.0
        self.last_partial_text = ""
        self.partial_in_flight = False


def _trim_buffer(pcm: bytearray, input_sr: int):
    if input_sr <= 0:
        return

    max_bytes = int(MAX_BUFFER_SEC * input_sr * 2)
    if max_bytes > 0 and len(pcm) > max_bytes:
        del pcm[: len(pcm) - max_bytes]


def _tail_bytes(pcm: bytearray, input_sr: int, window_sec: float) -> bytes:
    if input_sr <= 0 or window_sec <= 0:
        return bytes(pcm)
    n_bytes = int(window_sec * input_sr * 2)
    if n_bytes <= 0 or n_bytes >= len(pcm):
        return bytes(pcm)
    return bytes(pcm[-n_bytes:])


async def _do_partial(ws, state: ConnState):
    if state.partial_in_flight:
        return
    state.partial_in_flight = True

    try:
        tail = _tail_bytes(state.pcm, state.input_sr, WINDOW_SEC)
        text = await asyncio.wait_for(
            asyncio.to_thread(transcribe_pcm, tail, state.input_sr, False),
            timeout=PARTIAL_TIMEOUT_SEC,
        )
        if text and text != state.last_partial_text:
            state.last_partial_text = text
            await ws.send(json.dumps({"type": "partial", "text": text}, ensure_ascii=False))
    except Exception:
        traceback.print_exc()
    finally:
        state.partial_in_flight = False


async def handler(ws):
    state = ConnState()

    await ws.send(
        json.dumps(
            {
                "type": "ready",
                "ok": True,
                "engine": "vocotype-funasr",
                "targetSampleRate": TARGET_SR,
                "partialIntervalMs": PARTIAL_INTERVAL_MS,
            },
            ensure_ascii=False,
        )
    )

    async for msg in ws:
        if isinstance(msg, (bytes, bytearray)):
            state.pcm.extend(msg)
            _trim_buffer(state.pcm, state.input_sr)

            now = time.monotonic() * 1000.0
            if now - state.last_partial_at < PARTIAL_INTERVAL_MS:
                continue

            min_bytes = int((MIN_PARTIAL_AUDIO_MS / 1000.0) * state.input_sr * 2)
            if len(state.pcm) < min_bytes:
                continue

            state.last_partial_at = now
            asyncio.create_task(_do_partial(ws, state))
            continue

        try:
            payload = json.loads(msg or "{}")
        except Exception:
            continue

        mtype = str(payload.get("type", "")).strip().lower()
        if mtype == "config":
            try:
                state.input_sr = int(payload.get("sampleRate") or TARGET_SR)
            except Exception:
                state.input_sr = TARGET_SR
            continue

        if mtype == "reset":
            state.reset()
            await ws.send(json.dumps({"type": "reset.ack"}, ensure_ascii=False))
            continue

        if mtype == "finalize":
            turn_id = payload.get("turnId")
            try:
                text = await asyncio.wait_for(
                    asyncio.to_thread(transcribe_pcm, bytes(state.pcm), state.input_sr, True),
                    timeout=FINAL_TIMEOUT_SEC,
                )
                await ws.send(
                    json.dumps({"type": "final", "turnId": turn_id, "text": text}, ensure_ascii=False)
                )
            except Exception as ex:
                traceback.print_exc()
                await ws.send(
                    json.dumps(
                        {"type": "error", "turnId": turn_id, "error": str(ex), "text": ""},
                        ensure_ascii=False,
                    )
                )
            finally:
                state.reset()
            continue

        if mtype == "ping":
            await ws.send(json.dumps({"type": "pong"}, ensure_ascii=False))


async def main():
    get_engine()
    print(f"[ASR-WS] serving VocoType/FunASR at ws://{HOST}:{PORT}{PATH}", flush=True)

    async def _router(ws):
        await handler(ws)

    async with websockets.serve(_router, HOST, PORT, max_size=64 * 1024 * 1024):
        await asyncio.Future()


if __name__ == "__main__":
    asyncio.run(main())
