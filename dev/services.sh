#!/bin/bash
# Starts and stops the DevAssess services on this computer. See dev/README.md.
#   dev/services.sh start [service]    all services, or one
#   dev/services.sh stop  [service]
#   dev/services.sh status
#   dev/services.sh start contests     rankings and notifications; needed only for contests
#   dev/services.sh start review       recordings of timed sessions and contests, for reviews
#   dev/services.sh start tutor        the AI tutor; it also needs dev/ollama.sh start
#   dev/services.sh start second-node  a second computer for sandboxes, simulated on this one
#   dev/services.sh secrets            adds missing random passwords to dev/.env (start does it too)
# With PROFILE=local in front, it runs without Eureka and the Config Server.
set -uo pipefail
cd "$(dirname "$0")/.."

PROFILE=${PROFILE:-dev}
RUN=dev/.run                         # process ids, logs and the running JARs, ignored by Git
declare -A PORT=([discovery-server]=8761 [config-server]=8888 [identity-service]=9000 [challenge-service]=8081 [assessment-service]=8082 [workspace-service]=8083 [submission-service]=8084 [sandbox-node-agent]=7070 [grader-worker]=8092 [stream-gateway]=8090 [preview-proxy]=8091 [edge-gateway]=8080 [second-node]=7072 [leaderboard-service]=8085 [notification-service]=8088 [activity-service]=8086 [ai-assistant-service]=8087)
declare -A HEALTH=([discovery-server]=8761 [config-server]=8888 [identity-service]=9001 [challenge-service]=8081 [assessment-service]=8082 [workspace-service]=8083 [submission-service]=8084 [sandbox-node-agent]=7071 [grader-worker]=8092 [stream-gateway]=9190 [preview-proxy]=9191 [edge-gateway]=9080 [second-node]=7073 [leaderboard-service]=8085 [notification-service]=8088 [activity-service]=8086 [ai-assistant-service]=8087)
BASE=(discovery-server config-server)
APPS=(identity-service challenge-service assessment-service workspace-service submission-service sandbox-node-agent grader-worker stream-gateway preview-proxy edge-gateway)
OPTIONAL=(second-node leaderboard-service notification-service activity-service ai-assistant-service)   # they start only when asked for
declare -A GROUP=([contests]="leaderboard-service notification-service" [review]="activity-service" [tutor]="ai-assistant-service")
ORDER=("${BASE[@]}" "${APPS[@]}")
[ "$PROFILE" = local ] && ORDER=("${APPS[@]}")
mkdir -p "$RUN"

jar_of() {
  case "$1" in
    second-node) echo "daemons/sandbox-node-agent/target/sandbox-node-agent.jar" ;;
    sandbox-node-agent|grader-worker) echo "daemons/$1/target/$1.jar" ;;
    *) echo "services/$1/target/$1.jar" ;;
  esac
}
pid_of() {   # prints the process id only if it is really this service
  local pid
  pid=$(cat "$RUN/$1.pid" 2>/dev/null) || return 1
  tr '\0' ' ' 2>/dev/null < "/proc/$pid/cmdline" | grep -q "/$1\.jar " && echo "$pid"
}
healthy() { curl -sf -m 2 -o /dev/null "http://localhost:${HEALTH[$1]}/actuator/health"; }

# Passwords that only our own programs use. A value that exists is never changed.
add_secrets() {
  local name
  [ -f dev/.env ] || { echo "dev/.env is missing. See dev/README.md"; return 1; }
  [ -z "$(tail -c1 dev/.env)" ] || echo >> dev/.env
  for name in GATEWAY_CLIENT_SECRET ASSESSMENT_CLIENT_SECRET SUBMISSION_CLIENT_SECRET CHALLENGE_CLI_SECRET AI_ASSISTANT_CLIENT_SECRET AGENT_SECRET; do
    if ! grep -q "^$name=" dev/.env; then
      echo "$name=$(openssl rand -hex 24)" >> dev/.env && echo "Added $name to dev/.env"
    fi
  done
}
case "${1:-}" in start|secrets) add_secrets || exit 1 ;; esac

# identity-service signs tokens with this key. It stays the same, so a restart signs nobody out.
KEY=dev/.secrets/jwt-signing-key.pem
if [ "${1:-}" = start ] && [ ! -f "$KEY" ]; then
  mkdir -p -m 700 dev/.secrets
  (umask 077; openssl genpkey -quiet -algorithm RSA -pkeyopt rsa_keygen_bits:3072 -out "$KEY") || exit 1
fi

launch() {
  local jar; jar=$(jar_of "$1")
  if pid_of "$1" > /dev/null; then echo "$1 is already running"; return 0; fi
  if [ ! -f "$jar" ]; then echo "$jar is missing. Build first: ./mvnw verify"; return 1; fi
  if ss -ltnH "sport = :${PORT[$1]}" | grep -q .; then echo "Port ${PORT[$1]} is already in use"; return 1; fi
  cp "$jar" "$RUN/$1.jar" || return 1   # a build can then replace the original while the service runs
  local args=()
  if [ "$1" = second-node ]; then
    args=(--server.port=7072 --management.server.port=7073 --devassess.agent.node-id=second
          --devassess.agent.url=http://127.0.0.1:7072 --devassess.agent.data-dir=./dev/.run/second-node)
  fi
  nohup java -Xmx256m -jar "$RUN/$1.jar" --spring.profiles.active="$PROFILE" "${args[@]}" > "$RUN/$1.log" 2>&1 < /dev/null &
  echo $! > "$RUN/$1.pid"
}
wait_until_healthy() {
  for _ in $(seq 360); do   # 3 minutes: ten services at once need more than one on a busy laptop
    if healthy "$1"; then echo "$1 is ready on port ${PORT[$1]}"; return 0; fi
    # Not pid_of: for a moment after the start, the process is still called bash and not java.
    if ! kill -0 "$(cat "$RUN/$1.pid" 2>/dev/null)" 2>/dev/null; then break; fi
    sleep 0.5
  done
  echo "$1 did not start. Last log lines ($RUN/$1.log):"; tail -n 5 "$RUN/$1.log" | cut -c1-600
  return 1
}
start_group() {   # starts them together, then waits for each
  local s failed=0
  for s in "$@"; do launch "$s" || failed=1; done
  [ $failed = 0 ] || return 1
  for s in "$@"; do wait_until_healthy "$s" || failed=1; done
  return $failed
}
stop_one() {
  local pid
  if ! pid=$(pid_of "$1"); then echo "$1 is not running"; return 0; fi
  kill "$pid"                        # a polite stop: it finishes open requests and leaves Eureka
  for _ in $(seq 80); do pid_of "$1" > /dev/null || { echo "$1 stopped"; return 0; }; sleep 0.5; done
  echo "$1 (process $pid) is still running after 40 seconds"; return 1
}

if [ -n "${2:-}" ] && [ -z "${GROUP[$2]:-}${PORT[$2]:-}" ]; then
  echo "Unknown service '$2'. Choose one of: ${BASE[*]} ${APPS[*]} ${OPTIONAL[*]} ${!GROUP[*]}"; exit 1
fi
case "${1:-}" in
  start)
    if [ -n "${2:-}" ]; then start_group ${GROUP[$2]:-$2}
    elif [ "$PROFILE" = local ]; then start_group "${ORDER[@]}"
    else start_group "${BASE[@]}" && start_group "${APPS[@]}"
    fi ;;
  stop)
    failed=0
    if [ -n "${2:-}" ]; then for s in ${GROUP[$2]:-$2}; do stop_one "$s" || failed=1; done; exit $failed
    else for s in "${OPTIONAL[@]}"; do if pid_of "$s" > /dev/null; then stop_one "$s" || failed=1; fi; done
          for ((i = ${#ORDER[@]} - 1; i >= 0; i--)); do stop_one "${ORDER[i]}" || failed=1; done; exit $failed
    fi ;;
  status)
    for s in "${OPTIONAL[@]}"; do if pid_of "$s" > /dev/null; then ORDER+=("$s"); fi; done
    for s in "${ORDER[@]}"; do
      if ! pid_of "$s" > /dev/null; then state=stopped; elif healthy "$s"; then state=healthy; else state="running, not healthy"; fi
      printf '%-21s %-5s %s\n' "$s" "${PORT[$s]}" "$state"
    done ;;
  secrets) ;;
  *) echo "Usage: dev/services.sh start|stop|status [service], or secrets"; exit 1 ;;
esac
