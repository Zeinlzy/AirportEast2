#!/usr/bin/env python3
import os
import tempfile
import threading
import wave

import numpy as np
from scipy.signal import resample_poly

from app.funasr_server import FunASRServer

TARGET_SR = 16000

_ENGINE = None
_ENGINE_LOCK = threading.Lock()
_TRANSCRIBE_LOCK = threading.Lock()


def _flag(name: str, default: bool) -> bool:
    value = os.getenv(name)
    if value is None:
        return default
    return value.strip().lower() not in ("0", "false", "no", "off")


def _float_env(name: str, default: float) -> float:
    try:
        return float(os.getenv(name, str(default)))
    except Exception:
        return default


def get_engine() -> FunASRServer:
    global _ENGINE
    if _ENGINE is not None:
        return _ENGINE

    with _ENGINE_LOCK:
        if _ENGINE is None:
            engine = FunASRServer()
            init_result = engine.initialize()
            if not init_result.get("success"):
                raise RuntimeError(f"FunASR initialization failed: {init_result}")
            _ENGINE = engine
    return _ENGINE


def pcm16le_to_int16(pcm_bytes: bytes) -> np.ndarray:
    if not pcm_bytes:
        return np.array([], dtype=np.int16)
    return np.frombuffer(pcm_bytes, dtype="<i2").copy()


def resample_int16(samples: np.ndarray, src_rate: int, dst_rate: int) -> np.ndarray:
    if src_rate == dst_rate or samples.size == 0:
        return samples.astype(np.int16, copy=False)

    if src_rate <= 0 or dst_rate <= 0:
        return np.array([], dtype=np.int16)

    divisor = np.gcd(src_rate, dst_rate)
    src = samples.astype(np.float32) / 32768.0
    out = resample_poly(src, dst_rate // divisor, src_rate // divisor)
    return np.clip(out * 32768.0, -32768, 32767).astype(np.int16)


def _write_wav(pcm_bytes: bytes, sample_rate: int) -> str:
    samples = pcm16le_to_int16(pcm_bytes)
    if sample_rate != TARGET_SR:
        samples = resample_int16(samples, sample_rate, TARGET_SR)

    fd, path = tempfile.mkstemp(prefix="vocotype_asr_", suffix=".wav")
    os.close(fd)
    with wave.open(path, "wb") as wf:
        wf.setnchannels(1)
        wf.setsampwidth(2)
        wf.setframerate(TARGET_SR)
        wf.writeframes(samples.tobytes())
    return path


def transcribe_pcm(pcm_bytes: bytes, sample_rate: int, is_final: bool) -> str:
    if not pcm_bytes:
        return ""

    engine = get_engine()
    wav_path = _write_wav(pcm_bytes, sample_rate)
    options = {
        "batch_size_s": _float_env("FUNASR_BATCH_SIZE_S", 60.0),
        "hotword": os.getenv("FUNASR_HOTWORD", ""),
        "use_vad": _flag("FUNASR_USE_VAD", False),
        "use_punc": _flag("FUNASR_USE_PUNC", True) if is_final else _flag("FUNASR_USE_PARTIAL_PUNC", False),
        "language": os.getenv("FUNASR_LANG", "zh"),
    }

    try:
        with _TRANSCRIBE_LOCK:
            result = engine.transcribe_audio(wav_path, options=options)
        if not result.get("success"):
            raise RuntimeError(result.get("error", "FunASR transcription failed"))
        return str(result.get("text", "")).strip()
    finally:
        try:
            os.remove(wav_path)
        except OSError:
            pass
