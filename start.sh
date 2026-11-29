#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
RUN_DIR="$ROOT_DIR/.run"
PID_FILE="$RUN_DIR/lanphotonas.pid"
PORT_FILE="$RUN_DIR/lanphotonas.port"
LOG_FILE="$RUN_DIR/lanphotonas.log"
CAFFEINATE_PID_FILE="$RUN_DIR/lanphotonas.caffeinate.pid"

usage() {
    cat <<'EOF'
Usage:
  ./start.sh [PORT] [-k|--keep-awake]
  ./start.sh --port PORT [-k|--keep-awake]
  LANPHOTO_PORT=8000 ./start.sh

Examples:
  ./start.sh 8000
  ./start.sh --port 9000
  ./start.sh 8000 -k
  ./start.sh -k --port 9000
EOF
}

PORT="${LANPHOTO_PORT:-8000}"
PORT_SET=false
KEEP_AWAKE=false
while [[ $# -gt 0 ]]; do
    case "$1" in
        -h|--help)
            usage
            exit 0
            ;;
        -p|--port)
            if [[ $# -lt 2 ]]; then
                echo "error: $1 requires a port number" >&2
                usage >&2
                exit 2
            fi
            PORT="$2"
            PORT_SET=true
            shift 2
            ;;
        -k|--keep-awake)
            KEEP_AWAKE=true
            shift
            ;;
        *)
            if [[ "$PORT_SET" == true ]]; then
                echo "error: only one port may be specified" >&2
                usage >&2
                exit 2
            fi
            PORT="$1"
            PORT_SET=true
            shift
            ;;
    esac
done

if ! [[ "$PORT" =~ ^[0-9]+$ ]] || (( PORT < 1 || PORT > 65535 )); then
    echo "error: port must be an integer between 1 and 65535" >&2
    exit 2
fi

mkdir -p "$RUN_DIR"

if [[ -f "$PID_FILE" ]]; then
    existing_pid="$(cat "$PID_FILE" 2>/dev/null || true)"
    if [[ "$existing_pid" =~ ^[0-9]+$ ]] && kill -0 "$existing_pid" 2>/dev/null; then
        current_port="$(cat "$PORT_FILE" 2>/dev/null || echo unknown)"
        echo "LanPhotoNAS is already running (PID $existing_pid, port $current_port)."
        echo "Run ./stop.sh before starting another instance."
        exit 1
    fi
    rm -f "$PID_FILE" "$PORT_FILE" "$CAFFEINATE_PID_FILE"
fi

if [[ "$KEEP_AWAKE" == true ]] && ! command -v caffeinate >/dev/null 2>&1; then
    echo "error: -k requires the macOS caffeinate command." >&2
    exit 1
fi

if command -v lsof >/dev/null 2>&1 &&
    lsof -nP -iTCP:"$PORT" -sTCP:LISTEN >/dev/null 2>&1; then
    port_pid="$(lsof -tiTCP:"$PORT" -sTCP:LISTEN 2>/dev/null || true)"
    port_pid="${port_pid%%$'\n'*}"
    port_command="$(ps -p "$port_pid" -o command= -ww 2>/dev/null || true)"
    port_cwd=""
    if command -v lsof >/dev/null 2>&1; then
        cwd_output="$(lsof -a -p "$port_pid" -d cwd -Fn 2>/dev/null || true)"
        port_cwd="$(sed -n 's/^n//p' <<<"$cwd_output")"
        port_cwd="${port_cwd%%$'\n'*}"
    fi
    if [[ "$port_command" == *"-m uvicorn backend.main:app"* ]] &&
        [[ "$port_cwd" == "$ROOT_DIR" ]]; then
        printf '%s\n' "$port_pid" >"$PID_FILE"
        printf '%s\n' "$PORT" >"$PORT_FILE"
        caffeinate_pid="$(
            ps -axo pid=,command= 2>/dev/null |
                awk -v target="-w $port_pid" '
                    index($0, "caffeinate") && index($0, target) { print $1 }
                ' |
                sed -n '1p'
        )"
        if [[ "$caffeinate_pid" =~ ^[0-9]+$ ]]; then
            printf '%s\n' "$caffeinate_pid" >"$CAFFEINATE_PID_FILE"
        fi
        echo "LanPhotoNAS is already running (PID $port_pid, port $PORT)."
        echo "Recovered missing runtime PID files; run ./stop.sh to stop it."
        exit 1
    fi
    echo "error: port $PORT is already in use." >&2
    exit 1
fi

python_is_supported() {
    local candidate="$1"
    [[ -x "$candidate" ]] || return 1
    "$candidate" -c 'import sys; raise SystemExit(0 if sys.version_info >= (3, 11) else 1)' \
        >/dev/null 2>&1
}

PYTHON_BIN=""
if [[ -n "${LANPHOTO_PYTHON:-}" ]]; then
    if ! python_is_supported "$LANPHOTO_PYTHON"; then
        echo "error: LANPHOTO_PYTHON must point to Python 3.11 or newer." >&2
        exit 1
    fi
    PYTHON_BIN="$LANPHOTO_PYTHON"
else
    candidates=(
        "$ROOT_DIR/.venv/bin/python"
        "python3.13"
        "python3.12"
        "python3.11"
        "python3"
    )
    for candidate in "${candidates[@]}"; do
        if [[ "$candidate" == */* ]]; then
            resolved="$candidate"
        else
            resolved="$(command -v "$candidate" 2>/dev/null || true)"
        fi
        if [[ -n "$resolved" ]] && python_is_supported "$resolved"; then
            PYTHON_BIN="$resolved"
            break
        fi
    done
fi

if [[ -z "$PYTHON_BIN" ]]; then
    echo "error: Python 3.11+ was not found." >&2
    echo "Create .venv with Python 3.11+, or set LANPHOTO_PYTHON=/path/to/python3.11." >&2
    exit 1
fi

if [[ "$PYTHON_BIN" == */* ]]; then
    PYTHON_BIN="$(cd "$(dirname "$PYTHON_BIN")" && pwd)/$(basename "$PYTHON_BIN")"
else
    PYTHON_BIN="$(command -v "$PYTHON_BIN")"
fi

if ! "$PYTHON_BIN" -c 'import uvicorn, fastapi, psutil' >/dev/null 2>&1; then
    echo "error: FastAPI/Uvicorn dependencies are missing for $PYTHON_BIN." >&2
    echo "Install them with: $PYTHON_BIN -m pip install -r backend/requirements.txt" >&2
    exit 1
fi

cd "$ROOT_DIR"
printf 'Starting LanPhotoNAS on port %s...\n' "$PORT"
printf 'Python: %s\n' "$("$PYTHON_BIN" --version 2>&1)"

export LANPHOTO_DATA_DIR="${LANPHOTO_DATA_DIR:-$ROOT_DIR/data}"
export LANPHOTO_PORT="$PORT"
: >"$LOG_FILE"
APP_PID="$("$PYTHON_BIN" -c '
import os
import subprocess
import sys

log = open(sys.argv[1], "ab", buffering=0)
process = subprocess.Popen(
    sys.argv[2:],
    stdin=subprocess.DEVNULL,
    stdout=log,
    stderr=subprocess.STDOUT,
    cwd=os.getcwd(),
    start_new_session=True,
    close_fds=True,
)
print(process.pid)
' "$LOG_FILE" "$PYTHON_BIN" -m uvicorn backend.main:app \
    --host 0.0.0.0 \
    --port "$PORT")"

printf '%s\n' "$APP_PID" >"$PID_FILE"
printf '%s\n' "$PORT" >"$PORT_FILE"

CAFFEINATE_PID=""
if [[ "$KEEP_AWAKE" == true ]]; then
    CAFFEINATE_PID="$("$PYTHON_BIN" -c '
import subprocess
import sys

process = subprocess.Popen(
    ["caffeinate", "-ims", "-w", sys.argv[1]],
    stdin=subprocess.DEVNULL,
    stdout=subprocess.DEVNULL,
    stderr=subprocess.DEVNULL,
    start_new_session=True,
    close_fds=True,
)
print(process.pid)
' "$APP_PID")"
    printf '%s\n' "$CAFFEINATE_PID" >"$CAFFEINATE_PID_FILE"
    sleep 0.2
    if ! kill -0 "$CAFFEINATE_PID" 2>/dev/null; then
        echo "error: caffeinate failed to start." >&2
        kill -TERM "$APP_PID" 2>/dev/null || true
        rm -f "$PID_FILE" "$PORT_FILE" "$CAFFEINATE_PID_FILE"
        exit 1
    fi
fi

for _ in $(seq 1 60); do
    if ! kill -0 "$APP_PID" 2>/dev/null; then
        echo "error: LanPhotoNAS exited during startup." >&2
        tail -n 30 "$LOG_FILE" >&2 || true
        if [[ -n "$CAFFEINATE_PID" ]]; then
            kill -TERM "$CAFFEINATE_PID" 2>/dev/null || true
        fi
        rm -f "$PID_FILE" "$PORT_FILE" "$CAFFEINATE_PID_FILE"
        exit 1
    fi
    health_ok=false
    if command -v curl >/dev/null 2>&1; then
        if curl -fsS --max-time 2 "http://127.0.0.1:$PORT/api/health" >/dev/null 2>&1; then
            health_ok=true
        fi
    elif "$PYTHON_BIN" -c '
import sys
import urllib.request
urllib.request.urlopen(
    f"http://127.0.0.1:{sys.argv[1]}/api/health",
    timeout=1,
)
' "$PORT" >/dev/null 2>&1; then
        health_ok=true
    fi
    if [[ "$health_ok" == true ]]; then
        echo "LanPhotoNAS started successfully."
        echo "Management UI: http://127.0.0.1:$PORT/"
        echo "API docs:       http://127.0.0.1:$PORT/docs"
        echo "PID:            $APP_PID"
        if [[ -n "$CAFFEINATE_PID" ]]; then
            echo "Keep awake:     enabled (caffeinate PID $CAFFEINATE_PID)"
        fi
        echo "Log:            $LOG_FILE"

        if [[ "${LANPHOTO_SUPERVISOR:-0}" == "1" ]]; then
            echo "Supervisor:     enabled (PID $$)"

            cleanup_supervised_service() {
                trap - TERM INT
                if kill -0 "$APP_PID" 2>/dev/null; then
                    kill -TERM "$APP_PID" 2>/dev/null || true
                fi
                if [[ -n "$CAFFEINATE_PID" ]] &&
                    kill -0 "$CAFFEINATE_PID" 2>/dev/null; then
                    kill -TERM "$CAFFEINATE_PID" 2>/dev/null || true
                fi
                for _ in $(seq 1 40); do
                    if ! kill -0 "$APP_PID" 2>/dev/null; then
                        break
                    fi
                    sleep 0.25
                done
                if kill -0 "$APP_PID" 2>/dev/null; then
                    kill -KILL "$APP_PID" 2>/dev/null || true
                fi
                rm -f "$PID_FILE" "$PORT_FILE" "$CAFFEINATE_PID_FILE"
                exit 143
            }

            trap cleanup_supervised_service TERM INT
            while kill -0 "$APP_PID" 2>/dev/null; do
                sleep 2
            done
            trap - TERM INT
            if [[ -n "$CAFFEINATE_PID" ]] &&
                kill -0 "$CAFFEINATE_PID" 2>/dev/null; then
                kill -TERM "$CAFFEINATE_PID" 2>/dev/null || true
            fi
            rm -f "$PID_FILE" "$PORT_FILE" "$CAFFEINATE_PID_FILE"
            exit 1
        fi

        exit 0
    fi
    sleep 0.25
done

echo "error: health check timed out." >&2
tail -n 30 "$LOG_FILE" >&2 || true
kill -TERM "$APP_PID" 2>/dev/null || true
if [[ -n "$CAFFEINATE_PID" ]]; then
    kill -TERM "$CAFFEINATE_PID" 2>/dev/null || true
fi
rm -f "$PID_FILE" "$PORT_FILE" "$CAFFEINATE_PID_FILE"
exit 1

