# The sandbox image of the stack "java-spring-maven" (design 03 §6).
# Sandboxes have no internet, so every library that a challenge may use is already inside.
FROM maven:3.9-eclipse-temurin-25

# The candidate's user. Locally it gets your own user id, so that the node agent, which runs as
# you, and the container can both use the workspace files (ADR-024).
ARG RUNNER_UID=10001
RUN apt-get update \
 && apt-get install -y --no-install-recommends git tmux zstd \
 && rm -rf /var/lib/apt/lists/* \
 && userdel -r ubuntu 2>/dev/null; \
    groupadd -g "$RUNNER_UID" runner && useradd -m -u "$RUNNER_UID" -g runner -s /bin/bash runner

# Building and testing a small project downloads everything that later builds need.
COPY warmup /tmp/warmup
RUN cd /tmp/warmup \
 && mvn -B -ntp -q -Dmaven.repo.local=/opt/m2/repository package dependency:go-offline \
 && rm -rf /tmp/warmup /root/.m2 && chmod -R a+rX /opt/m2

# Read libraries from /opt/m2 (read-only) and write only to the home folder
ENV MAVEN_ARGS="-o -Dmaven.repo.local=/home/runner/.m2/repository -Dmaven.repo.local.tail=/opt/m2/repository" \
    MAVEN_CONFIG=""
ENTRYPOINT []
USER runner
WORKDIR /workspace
CMD ["sleep", "infinity"]
