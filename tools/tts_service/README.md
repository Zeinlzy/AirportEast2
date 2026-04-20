# Local TTS Service (Piper)

This service exposes:
- `POST /tts/stream`
- `GET /health`

It is compatible with the Java backend `HttpOrMockTtsClient`.

`POST /tts/stream` uses HTTP/1.1 `Transfer-Encoding: chunked` and returns raw PCM16LE bytes as they are synthesized,
so the backend/frontend can play audio while synthesis is still running.

## 1. Prerequisites
Use `ai_voice_env` (or another env) with:
- `piper-tts`
- `numpy`

## 2. Required model file
Set `PIPER_MODEL` to your local `.onnx` voice model path.

Example:

```powershell
$env:PIPER_MODEL="D:\models\piper\zh_CN-huayan-medium.onnx"
$env:TTS_PORT="9102"
python piper_tts_server.py
```

Optional:

```powershell
$env:PIPER_CONFIG="D:\models\piper\zh_CN-huayan-medium.onnx.json"
$env:PIPER_USE_CUDA="true"
$env:TTS_SAMPLE_RATE="16000"
```

## 3. Point Java backend

```powershell
$env:TTS_SERVICE_URL="http://127.0.0.1:9102"
```

Then restart Spring Boot.

## 4. Verify

```powershell
Invoke-RestMethod -Method Get -Uri "http://127.0.0.1:9102/health"
```
