# TTS Image Build And Delivery

This project expects the TTS service image to be available as:

```bash
airporteast2-tts:delivery
```

If the target server does not already have that image, use one of the following methods.

## 1. Build on the target server

From the project root:

```bash
docker compose build piper-tts
docker compose up -d piper-tts
```

The compose service uses:

- `tools/tts_service/Dockerfile`
- `tools/tts_service/requirements.txt`
- `tools/tts_service/piper_tts_server.py`

The Docker image installs `onnxruntime-gpu`, so the target machine must have Docker GPU support available before starting `piper-tts`.

## 2. Export from an existing machine and import on the target server

On the source machine:

```bash
docker save airporteast2-tts:delivery -o airporteast2-tts-delivery.tar
```

Copy the tar file to the target server, then run:

```bash
docker load -i airporteast2-tts-delivery.tar
docker compose up -d piper-tts
```

## 3. Verify

```bash
docker compose ps piper-tts
curl http://127.0.0.1:9102/health
```

Expected health response fields include:

- `"ok": true`
- `"modelLoaded": true`
- `"streaming": true`

## Notes

- The TTS model files are mounted from `./models/piper` into the container as `/models`.
- The default model file is `zh_CN-huayan-medium.onnx`.
- The server now respects `TTS_HOST`; in Docker Compose it is set to `0.0.0.0`.
