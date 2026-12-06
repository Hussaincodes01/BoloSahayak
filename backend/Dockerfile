FROM python:3.12-slim

ENV PYTHONDONTWRITEBYTECODE=1 PYTHONUNBUFFERED=1 PIP_NO_CACHE_DIR=1
WORKDIR /srv
COPY requirements.txt requirements-gcp.txt ./
RUN pip install -r requirements-gcp.txt
COPY app ./app

RUN useradd --uid 10001 --no-create-home app
USER app

# Cloud Run sets $PORT. One worker per instance; Cloud Run scales by adding instances.
CMD exec uvicorn app.main:app --host 0.0.0.0 --port ${PORT:-8080} --proxy-headers --forwarded-allow-ips='*' --ws-ping-interval 20
