#!/usr/bin/env bash
# Shared setup for agent_inbox e2e scenarios: starts the local API
# double (backend.py, in-memory, never touches the production inbox)
# and seeds it via /__seed.
#
# The double requires the REAL configured keys the app bakes in at build
# time (service/apiKey for the inbox routes, service/dictationToken for
# the stubbed transcription route), so a passing scenario proves the
# app sends the correct keys. Scenarios run sequentially; the port
# is fixed because the e2e build bakes http://10.0.2.2:8791 in.
#
# Helpers: AI_SEED '<json>'  (items seed; keys are added here)
#          AI_STATE          (dumps current items)
#          AI_ITEM <id>      (one item as json, "" when absent)
#          AI_LAUNCH         (cold launch, waits for the list)
set -euo pipefail

AI_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
AI_PORT=8791
AI_BASE="http://127.0.0.1:${AI_PORT}"
AI_LOG="$E2E_OUT/backend.log"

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
    local key dkey payload
    key=$(secret read --extract '["service"]["apiKey"]' \
        "$AI_DIR/../../../service-secrets.yaml" | tr -d '\n')
    dkey=$(secret read --extract '["service"]["dictationToken"]' \
        "$AI_DIR/../../../service-secrets.yaml" | tr -d '\n')
    payload=$(python3 - "$key" "$dkey" "$1" <<'PY'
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
    e2e_launch "$PKG/.MainActivity"
    e2e_wait_text "Agent Inbox" 20
}
