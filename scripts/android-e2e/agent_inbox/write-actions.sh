#!/usr/bin/env bash
# agent_inbox write-actions: typed reply moves the Dana item to
# Replied, voice reply: long press cancels (nothing sent), a normal
# stop submits the stubbed transcript directly as the reply, mark
# actioned, unaction (back to Replied, it has
# replies), swipe an Actioned item to archive it, Archive all from
# the Actioned header, and search finds an archived item. Every
# transition is verified against the backend double's state, not
# just the UI. Runs against the local double only.
. "$(dirname "${BASH_SOURCE[0]}")/../lib.sh"
. "$(dirname "${BASH_SOURCE[0]}")/env.sh"

PKG="${E2E_PKG:?}"
RUN_ID=$(date +%s)
DANA="item-dana-$RUN_ID"
ACTIONED="item-actioned-$RUN_ID"

fail() { echo "e2e: FAIL - $*" >&2; exit 1; }
assert_status() { # id expected
    local got
    got=$(AI_STATUS "$1")
    [ "$got" = "$2" ] || fail "item $1 status is '$got', expected '$2'"
}

type_into() { # field-text-to-tap typed-text
    e2e_tap_text "$1"
    sleep 1
    adb_e shell input text "$2"
    sleep 1
}

ai_start_backend
adb_e shell am force-stop "$PKG"
# NOTE: RECORD_AUDIO is deliberately NOT pre-granted. The voice
# section below drives the fresh-install permission flow (deny, then
# grant) exactly as a first real use hits it.
adb_e shell pm grant "$PKG" android.permission.POST_NOTIFICATIONS 2>/dev/null || true
AI_SEED "$(ai_seed_items "$RUN_ID")"
AI_LAUNCH
e2e_wait_text "Ready (2)" 15

# --- typed reply moves item to Replied --------------------------------
e2e_tap_text "Draft reply to Dana about Alarm Monitoring alarms $RUN_ID"
e2e_wait_text "Send reply" 15
type_into "Reply" "TypedReply$RUN_ID"
e2e_tap_text "Send reply"
sleep 2
assert_status "$DANA" "replied"
AI_ITEM "$DANA" | grep -q "TypedReply$RUN_ID" || fail "typed reply not stored on the item"
echo "e2e: typed reply stored, item replied"

# --- voice reply: fresh-install permission flow, cancel, direct send --
# Fixed behaviour (2026-12-01, the Notes voice overlay behaviour):
# permission is checked BEFORE recording and recording starts only
# from the grant callback; a denied or failed recording uploads
# nothing (the old build started in the same tap as the permission
# request, swallowed the failure, and uploaded a 1-byte placeholder
# that Groq rejected with invalid_media_file). Transcribe hits on
# the stub are counted in the backend log as the upload proof.
transcribe_hits() { grep -c 'POST /agent/dictation/transcribe' "$AI_LOG" 2>/dev/null || true; }
tap_dont_allow() { e2e_tap_text "Don't allow" 2>/dev/null || e2e_tap_text "Don’t allow"; }
REPLIES_BEFORE=$(AI_ITEM "$DANA" | grep -o '"text"' | wc -l)
[ "$(transcribe_hits)" = "0" ] || fail "transcribe stub hit before any voice flow"
# 1) Deny: tap shows the system dialog, recording must NOT have
#    started behind it, denial shows the error, nothing uploads.
e2e_tap_desc "Agent voice"
e2e_wait_text "While using the app" 15
if e2e_text_on_screen "Recording, tap Agent voice to stop"; then
    fail "recording started before the permission grant"
fi
tap_dont_allow
e2e_wait_text "Microphone permission denied, recording not started" 15
[ "$(transcribe_hits)" = "0" ] || fail "denied recording uploaded audio"
[ "$(AI_ITEM "$DANA" | grep -o '"text"' | wc -l)" = "$REPLIES_BEFORE" ] || fail "denied recording changed the item"
echo "e2e: permission denied, error shown, nothing uploaded"
# 2) Grant: recording starts only after the grant callback fires.
e2e_tap_desc "Agent voice"
e2e_wait_text "While using the app" 15
if e2e_text_on_screen "Recording, tap Agent voice to stop"; then
    fail "recording started before the permission grant (grant run)"
fi
e2e_tap_text "While using the app"
e2e_wait_text "Recording, tap Agent voice to stop, long press to cancel" 15
echo "e2e: recording started only after the grant"
# 3) Long press cancels: audio discarded, nothing sent.
read -r VX1 VY1 VX2 VY2 <<< "$(e2e_node_bounds "Stop Agent voice")"
VCX=$(( (VX1 + VX2) / 2 )); VCY=$(( (VY1 + VY2) / 2 ))
adb_e shell input swipe "$VCX" "$VCY" "$VCX" "$VCY" 1200
sleep 2
e2e_wait_gone "Recording, tap Agent voice to stop" 10
[ "$(transcribe_hits)" = "0" ] || fail "long-press cancel uploaded audio"
[ "$(AI_ITEM "$DANA" | grep -o '"text"' | wc -l)" = "$REPLIES_BEFORE" ] || fail "long-press cancel sent a reply"
echo "e2e: long-press cancel discarded the recording"
# 4) Success: permission now granted, tap starts at once; a normal
#    stop transcribes through the stub and submits the transcript
#    directly as the reply. Exactly one upload.
e2e_tap_desc "Agent voice"
e2e_wait_text "Recording, tap Agent voice to stop, long press to cancel" 15
sleep 2
e2e_tap_desc "Stop Agent voice"
e2e_wait_text "Stubbed voice reply transcript" 20
sleep 1
assert_status "$DANA" "replied"
AI_ITEM "$DANA" | grep -q "Stubbed voice reply transcript" || fail "voice transcript reply not stored"
[ "$(transcribe_hits)" = "1" ] || fail "expected exactly one transcribe upload, got $(transcribe_hits)"
echo "e2e: voice reply submitted directly and stored"

# --- mark actioned, then unaction --------------------------------------
e2e_wait_text "Mark actioned" 15
e2e_tap_text "Mark actioned"
sleep 2
assert_status "$DANA" "actioned"
e2e_wait_text "Unaction" 15
e2e_tap_text "Unaction"
sleep 2
# The item has replies, so unaction returns it to Replied (real store rule).
assert_status "$DANA" "replied"
echo "e2e: actioned then unactioned back to replied"

# Back to the list.
adb_e shell input keyevent 4
e2e_wait_text "Ready (1)" 15

# --- swipe the Actioned item to archive --------------------------------
e2e_scroll_to_text "Expand Actioned"
e2e_tap_text "Expand Actioned"
e2e_scroll_to_text "Finished draft $RUN_ID"
e2e_wait_text "Finished draft $RUN_ID" 15
read -r X1 Y1 X2 Y2 <<< "$(e2e_node_bounds "Finished draft $RUN_ID")"
CY=$(( (Y1 + Y2) / 2 ))
adb_e shell input swipe "$((X2 - 20))" "$CY" "$((X1 + 20))" "$CY" 300
sleep 2
assert_status "$ACTIONED" "archived"
echo "e2e: swipe archived the actioned item"

# --- archive all from the Actioned header -------------------------------
# Action the vendor item from its detail, back out, then Archive all.
e2e_scroll_to_text "Vendor research $RUN_ID"
e2e_tap_text_substring "Vendor research $RUN_ID"
e2e_wait_text "Mark actioned" 15
e2e_tap_text "Mark actioned"
sleep 2
assert_status "item-replied-$RUN_ID" "actioned"
adb_e shell input keyevent 4
e2e_wait_text "Actioned (1)" 15
e2e_tap_text "Archive all"
sleep 2
assert_status "item-replied-$RUN_ID" "archived"
echo "e2e: archive all archived every actioned item"

# --- search finds an archived item ---------------------------------------
e2e_tap_text "Search"
sleep 1
adb_e shell input text "Needle$RUN_ID"
sleep 2
e2e_tap_text "Expand Archived"
e2e_wait_text "Archived research $RUN_ID" 15
e2e_screenshot 05-search-archived
e2e_assert_status_bar_legible "$E2E_OUT/05-search-archived.png" search

echo "e2e: PASS, write-actions (typed reply, voice reply, actioned, unaction, swipe archive, archive all, search archived)"
