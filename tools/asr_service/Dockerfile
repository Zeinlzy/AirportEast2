FROM python:3.12-slim

ENV PYTHONDONTWRITEBYTECODE=1 \
    PYTHONUNBUFFERED=1 \
    PIP_NO_CACHE_DIR=1

WORKDIR /opt/asr

COPY tools/asr_service/requirements.txt /opt/asr/requirements.txt
RUN pip install -r /opt/asr/requirements.txt

COPY tools/asr_service /opt/asr

CMD ["python", "/opt/asr/vocotype_asr_server.py"]
