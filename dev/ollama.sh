#!/bin/bash
# Runs the AI model for the tutor on this computer. No account, no key, no cost. See dev/README.md.
#   dev/ollama.sh install   downloads Ollama (1.8 GB) and the model (2.5 GB); asks first
#   dev/ollama.sh start | stop | status
#   dev/ollama.sh ask "..." one question straight to the model, without DevAssess
set -uo pipefail
cd "$(dirname "$0")/.."

VERSION=0.40.25
SHA256=48dae470e2cf4a5d42d36dcf8a9364facef4bd277bf2a7a5e7518a9991d4ef99   # from sha256sum.txt of the release
MODEL=qwen3:4b-instruct      # the same name as in ai-assistant-service
HOME_DIR=$HOME/.local/share/devassess/ollama-$VERSION
BIN=$HOME_DIR/bin/ollama
RUN=dev/.run
export OLLAMA_HOST=127.0.0.1:11434   # only this computer can reach it
export OLLAMA_NUM_PARALLEL=1 OLLAMA_MAX_LOADED_MODELS=1
export OLLAMA_FLASH_ATTENTION=1 OLLAMA_KV_CACHE_TYPE=q8_0   # a conversation needs half the graphics memory
mkdir -p "$RUN"

answers() { curl -sf -m 2 -o /dev/null "http://$OLLAMA_HOST/api/version"; }
pid_of() {   # prints the process id only if it is really our Ollama
  local pid
  pid=$(cat "$RUN/ollama.pid" 2>/dev/null) || return 1
  tr '\0' ' ' 2>/dev/null < "/proc/$pid/cmdline" | grep -qF "$BIN serve" && echo "$pid"
}
start() {
  if pid_of > /dev/null; then echo "Ollama is already running"; return 0; fi
  if [ ! -x "$BIN" ]; then echo "Ollama is not installed. Run: dev/ollama.sh install"; return 1; fi
  if answers; then echo "Another Ollama already runs on $OLLAMA_HOST, and the tutor will use that one"; return 0; fi
  nohup "$BIN" serve > "$RUN/ollama.log" 2>&1 < /dev/null &
  echo $! > "$RUN/ollama.pid"
  for _ in $(seq 60); do
    if answers; then echo "Ollama is ready on $OLLAMA_HOST"; return 0; fi
    sleep 0.5
  done
  echo "Ollama did not start. Last log lines ($RUN/ollama.log):"; tail -n 5 "$RUN/ollama.log"
  return 1
}
install() {
  local archive=$HOME_DIR/ollama.tar.zst part=$HOME_DIR/unpacking
  if ! command -v zstd > /dev/null; then echo "The program zstd is missing. Run: sudo apt install zstd"; return 1; fi
  if [ ! -x "$BIN" ]; then
    echo "Downloads: Ollama $VERSION (1.8 GB) from github.com and the model $MODEL (2.5 GB) from ollama.com."
    read -rp "Go on? [y/N] " yes; [ "$yes" = y ] || { echo "Nothing was downloaded."; return 1; }
    mkdir -p "$part" || return 1
    curl -fL -C - -o "$archive" "https://github.com/ollama/ollama/releases/download/v$VERSION/ollama-linux-amd64.tar.zst" \
      || { echo "The download stopped. Run the command again: it continues where it stopped."; return 1; }
    echo "$SHA256  $archive" | sha256sum -c --quiet || { echo "The file is damaged. Delete it and try again: $archive"; return 1; }
    tar --zstd -xf "$archive" -C "$part" && mv "$part"/* "$HOME_DIR"/ && rmdir "$part" || return 1
    : > "$archive"   # frees 1.8 GB
  fi
  start && "$BIN" pull "$MODEL" && echo "Installed. Next: dev/services.sh start tutor"
}

case "${1:-}" in
  install) install ;;
  start) start ;;
  stop)
    if ! pid=$(pid_of); then echo "Ollama is not running"; exit 0; fi
    kill "$pid"
    for _ in $(seq 40); do pid_of > /dev/null || { echo "Ollama stopped"; exit 0; }; sleep 0.5; done
    echo "Ollama (process $pid) is still running after 20 seconds"; exit 1 ;;
  status)
    if ! answers; then echo "Ollama is not running"; exit 1; fi
    echo "Ollama runs on $OLLAMA_HOST. Downloaded models:"; "$BIN" list
    echo; echo "In memory now:"; "$BIN" ps ;;
  ask) [ -n "${2:-}" ] || { echo 'Usage: dev/ollama.sh ask "What is a record in Java?"'; exit 1; }
       "$BIN" run --verbose "$MODEL" "$2" ;;
  *) echo "Usage: dev/ollama.sh install|start|stop|status|ask"; exit 1 ;;
esac
