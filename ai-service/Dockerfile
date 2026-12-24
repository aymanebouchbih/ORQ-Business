FROM python:3.12-alpine AS build
WORKDIR /build
COPY requirements.txt .
RUN --mount=type=cache,target=/root/.cache/pip pip install --prefix=/install -r requirements.txt
FROM python:3.12-alpine
WORKDIR /app
ENV PYTHONDONTWRITEBYTECODE=1
COPY --from=build /install /usr/local
COPY main.py test_main.py ./
RUN python -m unittest -q
USER 10001
CMD ["uvicorn","main:app","--host","0.0.0.0","--port","8000","--no-access-log"]
