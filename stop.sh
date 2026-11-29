#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
RUN_DIR="$ROOT_DIR/.run"
PID_FILE="$RUN_DIR/lanphotonas.pid"
PORT_FILE="$RUN_DIR/lanphotonas.port"
CAFFEINATE_PID_FILE="$RUN_DIR/lanphotonas.caffeinate.pid"
UVICORN_PATTERN="-m uvicorn backend.main:app"

PIDS=()

add_pid() {
    local candidate="$1"
    [[ "$candidate" =~ ^[0-9]+$ ]] || return
    for existing in ${PIDS[@]:-}; do
        [[ "$existing" == "$candidate" ]] && return
    done
    PIDS+=("$candidate")
}

is_project_pid() {
    local candidate="$1"
    [[ "$candidate" =~ ^[0-9]+$ ]] || return 1
    kill -0 "$candidate" 2>/dev/null || return 1

    local process_command
    process_command="$(ps -p "$candidate" -o command= -ww 2>/dev/null || true)"
    [[ "$process_command" == *"$UVICORN_PATTERN"* ]] || return 1

    local process_cwd=""
    if command -v lsof >/dev/null 2>&1; then
        local cwd_output
        cwd_output="$(lsof -a -p "$candidate" -d cwd -Fn 2>/dev/null || true)"
        process_cwd="$(sed -n 's/^n//p' <<<"$cwd_output")"
        process_cwd="${process_cwd%%$'\n'*}"
    fi
    if [[ -n "$process_cwd" ]]; then
        [[ "$process_cwd" == "$ROOT_DIR" ]]
        return
    fi

    # Fallback for hosts where process cwd inspection is unavailable.
    [[ "$process_command" == *"$ROOT_DIR/"* ]]
}

discover_project_pids() {
    if [[ -f "$PID_FILE" ]]; then
        local recorded
        recorded="$(cat "$PID_FILE" 2>/dev/null || true)"
        if is_project_pid "$recorded"; then
            add_pid "$recorded"
        fi
    fi

    # Recover from a lost .run PID file. The command and cwd checks prevent
    # stopping unrelated Uvicorn/FastAPI projects.
    while IFS= read -r candidate; do
        if is_project_pid "$candidate"; then
            add_pid "$candidate"
        fi
    done < <(
        ps -axo pid=,command= 2>/dev/null |
            awk -v pattern="$UVICORN_PATTERN" '
                index($0, "python") && index($0, pattern) { print $1 }
            ' |
            sort -u
    )
}

find_caffeinate_for() {
    local target_pid="$1"
    ps -axo pid=,command= 2>/dev/null |
        awk -v target="-w $target_pid" '
            index($0, "caffeinate") && index($0, target) { print $1 }
        '
}

stop_caffeinate_for() {
    local app_pid="$1"
    local caffeinate_pid=""
    local candidates=""

    if [[ -f "$CAFFEINATE_PID_FILE" ]]; then
        candidates="$(cat "$CAFFEINATE_PID_FILE" 2>/dev/null || true)"
    fi
    candidates="$candidates
$(find_caffeinate_for "$app_pid")"

    while IFS= read -r candidate; do
        [[ "$candidate" =~ ^[0-9]+$ ]] || continue
        kill -0 "$candidate" 2>/dev/null || continue
        local command
        command="$(ps -p "$candidate" -o command= -ww 2>/dev/null || true)"
        if [[ "$command" == *"caffeinate"* ]] &&
            [[ "$command" == *"-w $app_pid"* ]]; then
            caffeinate_pid="$candidate"
            break
        fi
    done <<<"$candidates"

    if [[ -n "$caffeinate_pid" ]]; then
        kill -TERM "$caffeinate_pid" 2>/dev/null || true
    fi
}

cleanup_runtime_files() {
    rm -f "$PID_FILE" "$PORT_FILE" "$CAFFEINATE_PID_FILE"
}

mkdir -p "$RUN_DIR"
discover_project_pids

if [[ ${#PIDS[@]} -eq 0 ]]; then
    echo "LanPhotoNAS is not running (no project Uvicorn process found)."
    cleanup_runtime_files
    exit 0
fi

RECORDED_PORT="$(cat "$PORT_FILE" 2>/dev/null || true)"
if [[ -z "$RECORDED_PORT" ]]; then
    for candidate in "${PIDS[@]}"; do
        command="$(ps -p "$candidate" -o command= -ww 2>/dev/null || true)"
        RECORDED_PORT="$(sed -n 's/.*--port \([0-9][0-9]*\).*/\1/p' <<<"$command")"
        RECORDED_PORT="${RECORDED_PORT%%$'\n'*}"
        [[ -n "$RECORDED_PORT" ]] && break
    done
fi
RECORDED_PORT="${RECORDED_PORT:-unknown}"

echo "Stopping LanPhotoNAS (PID ${PIDS[*]}, port $RECORDED_PORT)..."
if [[ ! -f "$PID_FILE" ]]; then
    echo "Recovered LanPhotoNAS process without a PID file."
fi

for candidate in "${PIDS[@]}"; do
    stop_caffeinate_for "$candidate"
    kill -TERM "$candidate" 2>/dev/null || true
done

for _ in $(seq 1 40); do
    alive=false
    for candidate in "${PIDS[@]}"; do
        if kill -0 "$candidate" 2>/dev/null; then
            alive=true
            break
        fi
    done
    if [[ "$alive" == false ]]; then
        cleanup_runtime_files
        echo "LanPhotoNAS stopped."
        exit 0
    fi
    sleep 0.25
done

echo "warning: graceful shutdown timed out; sending SIGKILL." >&2
for candidate in "${PIDS[@]}"; do
    kill -KILL "$candidate" 2>/dev/null || true
done
sleep 0.25
cleanup_runtime_files
echo "LanPhotoNAS stopped."
