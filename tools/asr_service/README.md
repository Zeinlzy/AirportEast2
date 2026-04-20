# Local ASR Service (VocoType / FunASR)

This folder provides 2 modes:
- HTTP (legacy): `POST /asr/partial`, `POST /asr/final`, `GET /health`
- WebSocket-compatible streaming: `WS /asr/ws`

The Java backend can keep using the existing ASR protocol while the service uses the VocoType FunASR ONNX engine.

## 1. Prepare Python env
Use a Python 3.12 env where the requirements are installed.

```powershell
pip install -r requirements.txt
```

## 2. Run HTTP service (legacy)

```powershell
cd H:\java\idea\project\AirportEast2\tools\asr_service
python vocotype_asr_server.py
```

Optional environment variables:

```powershell
$env:FUNASR_DEVICE="cpu"       # cpu / cuda:0 if your runtime supports it
$env:FUNASR_LANG="zh"
$env:FUNASR_USE_VAD="false"
$env:FUNASR_USE_PUNC="true"
$env:ASR_PORT="9001"
python vocotype_asr_server.py
```

## 3. Run WebSocket service

Start server:

```powershell
cd H:\java\idea\project\AirportEast2\tools\asr_service
$env:ASR_WS_PORT="9002"
$env:FUNASR_DEVICE="cpu"
python vocotype_asr_ws_server.py
```

Health/ready check: connect to `ws://127.0.0.1:9002/asr/ws` and wait for a `{"type":"ready"...}` message.

The first startup may download the VocoType/FunASR models into the ModelScope cache.

## 4. Configure Java backend

```powershell
$env:ASR_SERVICE_URL="http://127.0.0.1:9001"          # legacy HTTP (optional)
$env:ASR_STREAM_URL="ws://127.0.0.1:9002/asr/ws"      # streaming ASR
```

Then restart Spring Boot app.

## 5. Verify

HTTP:

```powershell
Invoke-RestMethod -Method Get -Uri "http://127.0.0.1:9001/health"
```
