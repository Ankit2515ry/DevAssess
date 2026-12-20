# The sandbox image of the stack "node-express" (design 03 §6).
# Sandboxes have no internet, so every library that a challenge may use is already inside.
FROM node:26-slim

# The candidate's user. Locally it gets your own user id, so that the node agent, which runs as
# you, and the container can both use the workspace files (ADR-024).
ARG RUNNER_UID=10001
RUN apt-get update \
 && apt-get install -y --no-install-recommends git tmux zstd procps \
 && rm -rf /var/lib/apt/lists/* \
 && userdel -r node \
 && groupadd -g "$RUNNER_UID" runner && useradd -m -u "$RUNNER_UID" -g runner -s /bin/bash runner

# Node looks for libraries in /workspace/node_modules, then in /node_modules. So the candidate's
# folder stays free of them.
COPY package.json package-lock.json /tmp/libraries/
RUN cd /tmp/libraries && npm ci --no-audit --no-fund && mv node_modules /node_modules \
 && rm -rf /tmp/libraries /root/.npm

ENV PATH=/node_modules/.bin:$PATH NPM_CONFIG_UPDATE_NOTIFIER=false LANG=C.UTF-8
ENTRYPOINT []
USER runner
WORKDIR /workspace
CMD ["sleep", "infinity"]
