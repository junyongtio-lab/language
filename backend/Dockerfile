FROM python:3.12-slim
ENV PYTHONDONTWRITEBYTECODE=1 PYTHONUNBUFFERED=1
WORKDIR /app
COPY requirements.txt ./
RUN pip install --no-cache-dir -r requirements.txt && pip check
COPY server.py languages.json ./
RUN chmod 0444 server.py languages.json
ENV HOST=0.0.0.0 PORT=8080
USER 10001:10001
EXPOSE 8080
CMD ["python", "server.py"]
