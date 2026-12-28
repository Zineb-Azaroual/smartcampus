FROM python:3.12-slim
RUN apt-get update && apt-get install -y --no-install-recommends openssh-client \
    && pip install --no-cache-dir "ansible-core==2.18.*"
