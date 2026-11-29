#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
RUN_DIR="$ROOT_DIR/.run"
PID_FILE="$RUN_DIR/lanphotonas.pid"
PORT_FILE="$RUN_DIR/lanphotonas.port"
CAFFEINATE_PID_FILE="$RUN_DIR/lanphotonas.caffeinate.pid"
APP_PID=""

stop_caffeinate() {
    if [[ ! -f "$CAFFEINATE_PID_FILE" ]]; then
        return
    fi
    local caffeinate_pid
    caffeinate_pid="$(cat "$CAFFEINATE_PID_FILE" 2>/dev/null || true)"
    if [[ "$caffeinate_pid" =~ ^[0-9]+$ ]] &&
        kill -0 "$caffeinate_pid" 2>/dev/null; then
        local caffeinate_command
        caffeinate_command="$(
            ps -p "$caffeinate_pid" -o command= -ww 2>/dev/null || true
        )"
        if [[ "$caffeinate_command" == *"caffeinate"* ]] &&
            [[ "$caffeinate_command" == *"-w $APP_PID"* ]]; then
            kill -TERM "$caffeinate_pid" 2>/dev/null || true
        else
            echo "warning: caffeinate PID $caffeinate_pid does not belong to this service; leaving it running." >&2
        fi
    fi
    rm -f "$CAFFEINATE_PID_FILE"
}

if [[ ! -f "$PID_FILE" ]]; then
    echo "LanPhotoNAS is not running (PID file not found)."
    rm -f "$PORT_FILE"
    stop_caffeinate
    exit 0
fi

APP_PID="$(cat "$PID_FILE" 2>/dev/null || true)"
if ! [[ "$APP_PID" =~ ^[0-9]+$ ]]; then
    echo "warning: invalid PID file; removing it." >&2
    rm -f "$PID_FILE" "$PORT_FILE"
    stop_caffeinate
    exit 1
fi

if ! kill -0 "$APP_PID" 2>/dev/null; then
    echo "LanPhotoNAS is not running (stale PID $APP_PID)."
    rm -f "$PID_FILE" "$PORT_FILE"
    stop_caffeinate
    exit 0
fi

PROCESS_COMMAND="$(ps -p "$APP_PID" -o command= -ww 2>/dev/null || true)"
if [[ "$PROCESS_COMMAND" != *"uvicorn"* || "$PROCESS_COMMAND" != *"backend.main:app"* ]]; then
    echo "warning: PID $APP_PID does not belong to LanPhotoNAS; refusing to stop it." >&2
    rm -f "$PID_FILE" "$PORT_FILE"
    stop_caffeinate
    exit 1
fi

PORT="$(cat "$PORT_FILE" 2>/dev/null || echo unknown)"
echo "Stopping LanPhotoNAS (PID $APP_PID, port $PORT)..."
kill -TERM "$APP_PID"

for _ in $(seq 1 40); do
    if ! kill -0 "$APP_PID" 2>/dev/null; then
        stop_caffeinate
        rm -f "$PID_FILE" "$PORT_FILE"
        echo "LanPhotoNAS stopped."
        exit 0
    fi
    sleep 0.25
done

echo "warning: graceful shutdown timed out; sending SIGKILL." >&2
kill -KILL "$APP_PID" 2>/dev/null || true
sleep 0.25
stop_caffeinate
rm -f "$PID_FILE" "$PORT_FILE"
echo "LanPhotoNAS stopped."

