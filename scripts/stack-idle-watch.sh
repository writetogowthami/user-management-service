#!/usr/bin/env bash
# Stops the local Docker Compose stack after IDLE_MINUTES with no application HTTP
# traffic. Requests under /actuator are ignored so Prometheus scrapes do not reset the timer.
#
# Usage (after `docker compose up -d`):
#   ./scripts/stack-idle-watch.sh
#   IDLE_MINUTES=30 ./scripts/stack-idle-watch.sh
#
# Optional: bring the stack up first, then watch:
#   ./scripts/stack-idle-watch.sh --compose-up

set -euo pipefail

COMPOSE_PROJECT_DIR="$(cd "$(dirname "$0")/.." && pwd)"
APP_CONTAINER="${APP_CONTAINER:-user-management-app}"
IDLE_MINUTES="${IDLE_MINUTES:-20}"
POLL_SEC="${POLL_SEC:-30}"
IDLE_SEC=$((IDLE_MINUTES * 60))

STATE_FILE="$(mktemp)"
FIFO="$(mktemp -u "${TMPDIR:-/tmp}/stack-idle.XXXXXX")"
mkfifo "$FIFO"
trap 'rm -f "$STATE_FILE" "$FIFO"' EXIT

log_info() { echo "[idle-watch] $*"; }

if [[ "${1:-}" == "--compose-up" ]]; then
  shift || true
  log_info "Starting stack from $COMPOSE_PROJECT_DIR"
  (cd "$COMPOSE_PROJECT_DIR" && docker compose up -d --build "$@")
fi

log_info "Watching $APP_CONTAINER — will run 'docker compose down' after ${IDLE_MINUTES}m idle (no non-/actuator HTTP traffic). Ctrl+C exits without stopping the stack."

date +%s >"$STATE_FILE"

wait_for_app() {
  local i
  for ((i = 1; i <= 90; i++)); do
    if docker container inspect -f '{{.State.Running}}' "$APP_CONTAINER" >/dev/null 2>&1 \
      && [[ "$(docker container inspect -f '{{.State.Running}}' "$APP_CONTAINER" 2>/dev/null)" == "true" ]]; then
      return 0
    fi
    sleep 2
  done
  echo "[idle-watch] ERROR: container $APP_CONTAINER not running." >&2
  exit 1
}

wait_for_app

docker logs -f "$APP_CONTAINER" 2>&1 >"$FIFO" &
DLOG_PID=$!

cleanup() {
  kill "$DLOG_PID" 2>/dev/null || true
  wait "$DLOG_PID" 2>/dev/null || true
}

trap 'cleanup; rm -f "$FIFO"; exit 0' INT TERM

exec 3<"$FIFO"
while true; do
  if IFS= read -r -t "$POLL_SEC" line <&3; then
    [[ -z "$line" ]] && continue
    if [[ "$line" =~ path=([^[:space:]]+) ]]; then
      path="${BASH_REMATCH[1]}"
      case "$path" in
        /actuator*) ;;
        *) date +%s >"$STATE_FILE" ;;
      esac
    fi
  else
    # read timed out — check idle window
    now=$(date +%s)
    last=$(cat "$STATE_FILE")
    if ((now - last >= IDLE_SEC)); then
      log_info "Idle for ${IDLE_MINUTES} minutes — stopping compose stack."
      cleanup
      exec 3<&-
      (cd "$COMPOSE_PROJECT_DIR" && docker compose down)
      exit 0
    fi
  fi
done
