#!/usr/bin/env bash
# agent_inbox reply-note: an item revised with agent note shows,
# in order, Connor's latest reply, agent note card, and the new
# body on the detail screen; the list row previews the note; the
# History section shows each past revision's note above its body;
# an item without a note renders exactly as before (no note card).
# Posture shots folded + unfolded with status bar legibility.
# Local double only.
. "$(dirname "${BASH_SOURCE[0]}")/../lib.sh"
. "$(dirname "${BASH_SOURCE[0]}")/env.sh"

PKG="${E2E_PKG:?}"
RUN_ID=$(date +%s)

fail() { echo "e2e: FAIL - $*" >&2; exit 1; }

y_top() { e2e_node_bounds_substring "$1" | awk '{print $2}'; }

seed() {
    python3 - "$RUN_ID" <<'PY'
import json, sys
run = sys.argv[1]
def it(id, **kw):
    base = dict(id=id, title="", kind="Draft", body="", link=None,
                attachment=None, source=None, status="ready",
                created_at="2026-12-01T10:00:00Z",
                updated_at="2026-12-01T10:00:00Z", replies=[])
    base.update(kw)
    return base
noted_body = "RevisedBodyToken" + run + " the shortened new version of the draft."
noted_note = "AgentNoteToken" + run + " I shortened the draft and cut the second item."
print(json.dumps({"items": [
    it(f"item-noted-{run}", kind="Draft",
       title=f"Release notes draft {run}",
       body=noted_body, note=noted_note, status="ready",
       replies=[{"text": "Please shorten it. ReplyToken" + run,
                 "timestamp": "2026-12-05T07:00:00Z"}],
       revised_at="2026-12-05T08:00:00Z",
       revision_history=[
           {"body": "PastBodyToken" + run + " the earlier longer version.",
            "note": "PastNoteToken" + run + " filed the first pass.",
            "revised_at": "2026-12-04T09:00:00Z"}],
       created_at="2026-12-05T08:00:00Z", updated_at="2026-12-05T08:00:00Z"),
    it(f"item-plain-{run}", kind="Draft",
       title=f"Plain draft {run}",
       body="PlainBodyToken" + run + " untouched text.",
       created_at="2026-12-05T07:00:00Z", updated_at="2026-12-05T07:00:00Z"),
]}))
PY
}

ai_start_backend
adb_e shell am force-stop "$PKG"
AI_SEED "$(seed)"
AI_LAUNCH
e2e_wait_text "Ready (2)" 15

# --- list: the noted item previews agent note ----------------------
e2e_assert_text "AgentNoteToken$RUN_ID"
echo "e2e: list previews the note on the noted item"

# --- detail: latest reply, then agent note, then the new body ------
e2e_tap_text "Release notes draft $RUN_ID"
e2e_wait_text "Agent reply" 15
e2e_assert_text "Your latest reply"
e2e_assert_text "ReplyToken$RUN_ID"
e2e_assert_text "AgentNoteToken$RUN_ID"
e2e_assert_text "RevisedBodyToken$RUN_ID"
ry=$(y_top "ReplyToken$RUN_ID"); ny=$(y_top "AgentNoteToken$RUN_ID"); by=$(y_top "RevisedBodyToken$RUN_ID")
[ -n "$ry" ] && [ -n "$ny" ] && [ -n "$by" ] || fail "order check missing a node (ry=$ry ny=$ny by=$by)"
[ "$ry" -lt "$ny" ] || fail "latest reply is not above agent note ($ry !< $ny)"
[ "$ny" -lt "$by" ] || fail "agent note is not above the body ($ny !< $by)"
echo "e2e: detail order is reply ($ry) < note ($ny) < body ($by)"
e2e_screenshot 01-detail-noted
e2e_assert_status_bar_legible "$E2E_OUT/01-detail-noted.png" detail

# --- history: folded by default; tap the row to expand ----------------
e2e_scroll_to_text "History · 1 versions" || fail "History section not found"
e2e_tap_text "History · 1 versions"
e2e_wait_text "PastNoteToken$RUN_ID" 15
e2e_assert_text "PastNoteToken$RUN_ID"
e2e_assert_text "PastBodyToken$RUN_ID"
py=$(y_top "PastNoteToken$RUN_ID"); pby=$(y_top "PastBodyToken$RUN_ID")
[ -n "$py" ] && [ -n "$pby" ] || fail "history order check missing a node"
[ "$py" -lt "$pby" ] || fail "history note is not above its body ($py !< $pby)"
echo "e2e: history shows the past note above the past body"
e2e_screenshot 02-history
e2e_assert_status_bar_legible "$E2E_OUT/02-history.png" history

# --- back to the list, open the plain item: no note card --------------
adb_e shell input keyevent 4
e2e_wait_text "Ready (2)" 15
e2e_tap_text "Plain draft $RUN_ID"
e2e_wait_text "PlainBodyToken$RUN_ID" 15
if e2e_text_on_screen "Agent reply"; then
    fail "plain item shows a agent note card"
fi
echo "e2e: plain item renders without a note card"
e2e_screenshot 03-detail-plain
e2e_assert_status_bar_legible "$E2E_OUT/03-detail-plain.png" plain

# --- postures on the noted item ---------------------------------------
adb_e shell input keyevent 4
e2e_wait_text "Ready (2)" 15
_e2e_posture_reset
e2e_tap_text "Release notes draft $RUN_ID"
e2e_scroll_to_text "Agent reply" || fail "note card not reachable folded"
e2e_assert_text "AgentNoteToken$RUN_ID"
e2e_screenshot 04-detail-folded
e2e_assert_status_bar_legible "$E2E_OUT/04-detail-folded.png" folded
# Back to the list before unfolding: a relaunch intent is delivered
# to the running instance, so from the detail screen the list (and
# its "Ready (2)" header) never comes back on its own.
adb_e shell input keyevent 4
e2e_wait_text "Ready (2)" 15
_e2e_unfold
e2e_launch "$PKG/.MainActivity"
e2e_wait_text "Ready (2)" 20
e2e_tap_text "Release notes draft $RUN_ID"
e2e_scroll_to_text "Agent reply" || fail "note card not reachable unfolded"
e2e_assert_text "AgentNoteToken$RUN_ID"
e2e_screenshot 05-detail-unfolded
e2e_assert_status_bar_legible "$E2E_OUT/05-detail-unfolded.png" unfolded
_e2e_posture_reset

echo "e2e: PASS, reply-note (list preview, detail order, history, plain item, postures)"
