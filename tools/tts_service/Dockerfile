FROM python:3.11-slim

ENV PYTHONDONTWRITEBYTECODE=1 \
    PYTHONUNBUFFERED=1 \
    PIP_NO_CACHE_DIR=1 \
    LD_LIBRARY_PATH=/usr/local/lib/python3.11/site-packages/nvidia/cublas/lib:/usr/local/lib/python3.11/site-packages/nvidia/cudnn/lib:/usr/local/lib/python3.11/site-packages/nvidia/cuda_runtime/lib:/usr/local/lib/python3.11/site-packages/nvidia/cuda_nvrtc/lib:/usr/local/lib/python3.11/site-packages/nvidia/cufft/lib:/usr/local/lib/python3.11/site-packages/nvidia/curand/lib:${LD_LIBRARY_PATH}

RUN apt-get -o Acquire::Retries=5 update \
    && apt-get install -y --fix-missing --no-install-recommends espeak-ng \
    && rm -rf /var/lib/apt/lists/*

WORKDIR /opt/tts

COPY tools/tts_service/requirements.txt /opt/tts/requirements.txt
RUN pip install -r /opt/tts/requirements.txt \
    && pip uninstall -y onnxruntime \
    && pip install --no-cache-dir "onnxruntime-gpu>=1.20,<2" \
    && pip install --no-cache-dir nvidia-cublas-cu12 nvidia-cudnn-cu12 nvidia-cuda-runtime-cu12 nvidia-cuda-nvrtc-cu12 nvidia-cufft-cu12 nvidia-curand-cu12

COPY tools/tts_service /opt/tts

CMD ["python", "/opt/tts/piper_tts_server.py"]
