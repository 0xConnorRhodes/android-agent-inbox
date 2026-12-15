#!/usr/bin/env bash
# Shared setup for agent_inbox e2e scenarios: starts the local API
# double (backend.py, in-memory, never touches any real inbox), seeds
# it via /__seed, and configures the app's on-device settings to the
# double via the debug-only SettingsTestReceiver.
#
# The double requires the seeded synthetic keys for the inbox routes
# (AI_KEY) and the dictation route (AI_DKEY), and the app is
# configured with the same values on device, so a passing scenario
# proves the app sends the key the user entered in Settings.
# Scenarios run sequentially; the port is fixed and the base URL is
# set by AI_CONFIG to http://10.0.2.2:8791 (the emulator's host
# loopback alias).
#
# Helpers: AI_SEED '<json>'  (items seed; keys are added here)
#          AI_CONFIG         (writes the app's server settings on device)
#          AI_STATE          (dumps current items)
#          AI_ITEM <id>      (one item as json, "" when absent)
#          AI_LAUNCH         (configure + cold launch, waits for the list)
set -euo pipefail

AI_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
AI_PORT=8791
AI_BASE="http://127.0.0.1:${AI_PORT}"
AI_LOG="$E2E_OUT/backend.log"
# Synthetic keys: nothing real is used anywhere in the harness. The
# app is configured with these exact values on device (AI_CONFIG) and
# the double refuses requests that do not carry them.
AI_KEY="e2e-inbox-key-4f9d2c7a1b8e"
AI_DKEY="e2e-dictation-key-9a3f77c2d5b0"
AI_BASE_URL="http://10.0.2.2:${AI_PORT}/agent/agent-inbox/"
AI_DICTATION_URL="http://10.0.2.2:${AI_PORT}/agent/dictation/transcribe"

ai_start_backend() {
    if curl -s --max-time 1 "$AI_BASE/__health" | grep -q ok; then
        echo "e2e: port $AI_PORT already serving, stale backend?" >&2
        return 1
    fi
    python3 "$AI_DIR/backend.py" >"$AI_LOG" 2>&1 &
    AI_BACKEND_PID=$!
    for _ in $(seq 1 20); do
        curl -s --max-time 1 "$AI_BASE/__health" 2>/dev/null | grep -q ok && return 0
        sleep 0.5
    done
    echo "e2e: backend did not come up; log:" >&2
    cat "$AI_LOG" >&2
    return 1
}

ai_kill_backend() {
    [ -n "${AI_BACKEND_PID:-}" ] && kill "$AI_BACKEND_PID" 2>/dev/null || true
    wait "${AI_BACKEND_PID:-}" 2>/dev/null || true
    AI_BACKEND_PID=""
}
trap ai_kill_backend EXIT

AI_SEED() {
    local payload
    payload=$(python3 - "$AI_KEY" "$AI_DKEY" "$1" <<'PY'
import json, sys
seed = json.loads(sys.argv[3])
seed["key"] = sys.argv[1]
seed["dictation_token"] = sys.argv[2]
print(json.dumps(seed))
PY
)
    local code
    code=$(curl -s -o /dev/null -w '%{http_code}' -X POST \
        "$AI_BASE/__seed" -H 'Content-Type: application/json' -d "$payload")
    [ "$code" = "200" ] || { echo "e2e: seed failed ($code)" >&2; return 1; }
}

AI_STATE() {
    curl -s "$AI_BASE/__state"
}

AI_ITEM() {
    AI_STATE | python3 -c "
import json, sys
for it in json.load(sys.stdin)['items']:
    if it['id'] == sys.argv[1]:
        print(json.dumps(it))
        break
" "$1"
}

AI_STATUS() { # <id> -> status string
    AI_ITEM "$1" | python3 -c "
import json, sys
print(json.load(sys.stdin)['status'])
"
}

AI_CONFIG() { # write the app's server settings on device (the same
              # values the double enforces), via the debug receiver
    # Explicit component: the action-filter broadcast is not delivered
    # to a stopped package here even with --include-stopped-packages,
    # and AI_LAUNCH force-stops the app before this broadcast.
    adb_e shell am broadcast \
        -n com.connor.agentinbox/.data.SettingsTestReceiver \
        -a com.connor.agentinbox.SETTINGS_TEST \
        --es base_url "$AI_BASE_URL" \
        --es api_key "$AI_KEY" \
        --es dictation_url "$AI_DICTATION_URL" \
        --es dictation_token "$AI_DKEY" >/dev/null
}

ai_seed_items() { # the standard fixture set, ids suffixed with $1 (run id)
    python3 - "$1" <<'PY'
import json, sys
run = sys.argv[1]
def it(id, **kw):
    base = dict(id=id, title="", kind="Draft", body="", link=None,
                attachment=None, source=None, status="ready",
                created_at="2026-12-01T10:00:00Z",
                updated_at="2026-12-01T10:00:00Z", replies=[])
    base.update(kw)
    return base
print(json.dumps({"items": [
    it(f"item-dana-{run}", kind="Draft",
       title=f"Draft reply to Dana about Alarm Monitoring alarms {run}",
       body="# Draft for Dana\n\nHi Dana,\n\nThe **Alarm Monitoring** alarm monitoring quote is attached.\n\nDistinctiveBodyToken" + run,
       created_at="2026-12-01T12:00:00Z", updated_at="2026-12-01T12:00:00Z"),
    it(f"item-doc-{run}", kind="Document",
       title=f"Onboarding document {run}",
       body="Document body for the onboarding packet.",
       created_at="2026-12-01T11:00:00Z", updated_at="2026-12-01T11:00:00Z"),
    it(f"item-replied-{run}", kind="Research",
       title=f"Vendor research {run}",
       body="Research body.", status="replied",
       replies=[{"text": "Earlier reply", "timestamp": "2026-12-01T09:30:00Z",
                 "comments": [{"quote": "Research body.",
                               "text": "CommentedReplyToken rewrite this section."}]}],
       created_at="2026-12-01T10:00:00Z", updated_at="2026-12-01T10:00:00Z"),
    it(f"item-actioned-{run}", kind="Draft",
       title=f"Finished draft {run}",
       body="Actioned body.",
       status="actioned",
       created_at="2026-12-01T09:00:00Z", updated_at="2026-12-01T09:00:00Z"),
    it(f"item-archived-{run}", kind="Research",
       title=f"Archived research {run}",
       body="Archived body with the needle token Needle" + run + ".",
       status="archived",
       created_at="2026-11-30T09:00:00Z", updated_at="2026-11-30T09:00:00Z"),
]}))
PY
}

AI_LAUNCH() {
    # Settings first, then cold launch: a force-stop before the
    # broadcast makes sure the app re-reads the store on next start
    # (it also reads per process, but the receiver runs in a fresh
    # process while a previously-launched activity may still hold the
    # old state).
    adb_e shell am force-stop "$PKG"
    AI_CONFIG
    e2e_launch "$PKG/.MainActivity"
    e2e_wait_text "Agent Inbox" 20
}
