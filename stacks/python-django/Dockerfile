# The sandbox image of the stack "python-django" (design 03 §6).
# Sandboxes have no internet, so every library that a challenge may use is already inside.
FROM python:3.14-slim

# The candidate's user. Locally it gets your own user id, so that the node agent, which runs as
# you, and the container can both use the workspace files (ADR-024).
ARG RUNNER_UID=10001
RUN apt-get update \
 && apt-get install -y --no-install-recommends git tmux zstd procps \
 && rm -rf /var/lib/apt/lists/* \
 && groupadd -g "$RUNNER_UID" runner && useradd -m -u "$RUNNER_UID" -g runner -s /bin/bash runner

COPY requirements.txt /tmp/requirements.txt
RUN pip install --no-cache-dir --root-user-action=ignore -r /tmp/requirements.txt

# No __pycache__ folders between the candidate's files. During grading the project is read-only.
ENV PYTHONDONTWRITEBYTECODE=1 PYTHONUNBUFFERED=1 LANG=C.UTF-8
USER runner
WORKDIR /workspace
CMD ["sleep", "infinity"]
