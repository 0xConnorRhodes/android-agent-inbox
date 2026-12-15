#!/usr/bin/env bash
# agent_inbox edit-text: the detail screen edits an item's body the
# way the web app does. Edit text opens the full raw body in an
# editor; Save edit posts it (the double mirrors edit_body: the
# filed text survives in original_body, the edit lands in
# edit_history, edited_at is stamped); the detail then shows the
# edited marker and a Show original / Show current toggle between
# the current body and the preserved original. Cancel discards.
# An archived item offers no Edit text. Posture shots folded +
# unfolded with status bar legibility. Local double only.
. "$(dirname "${BASH_SOURCE[0]}")/../lib.sh"
. "$(dirname "${BASH_SOURCE[0]}")/env.sh"

PKG="${E2E_PKG:?}"
RUN_ID=$(date +%s)
DANA="item-dana-$RUN_ID"

fail() { echo "e2e: FAIL - $*" >&2; exit 1; }

hide_keyboard() {
    # Poll for the IME, then BACK (consumed by the IME whenever it
    # is shown). Same helper as comments.sh.
    local i out
    for i in 1 2 3 4 5 6; do
        out=$(adb_e shell dumpsys input_method 2>/dev/null | tr -d '\r' || true)
        case "$out" in
            *mInputShown=true*)
                adb_e shell input keyevent 4
                sleep 1
                return 0
                ;;
        esac
        sleep 0.5
    done
}

replace_editor_body() { # tap-substring new-body-text
    # Tap the editor field by its current raw text (the markdown
    # source, which the rendered body never shows verbatim), select
    # all, delete, type the replacement.
    e2e_tap_text_substring "$1" || fail "edit field not tappable"
    sleep 1
    adb_e shell input keycombination CTRL_LEFT A >/dev/null 2>&1 || true
    adb_e shell input keyevent DEL >/dev/null 2>&1 || true
    sleep 1
    adb_e shell input text "$2"
    sleep 1
}

ai_start_backend
adb_e shell am force-stop "$PKG"
AI_SEED "$(ai_seed_items "$RUN_ID")"
AI_LAUNCH
e2e_wait_text "Ready (2)" 15

# --- open the Dana draft: Edit text offered, no Show original yet -----
e2e_tap_text "Draft reply to Dana about Alarm Monitoring alarms $RUN_ID"
e2e_wait_text "Edit text" 15
e2e_assert_text "Copy text"
if e2e_text_on_screen "Show original"; then
    fail "Show original visible before any edit"
fi
echo "e2e: detail offers Edit text, no original toggle before an edit"

# --- edit the body and save --------------------------------------------
# Verify-and-retry the Edit-text tap: a tap that lands while the
# detail is still settling is swallowed, and the editor never opens.
opened=0
for i in 1 2 3; do
    e2e_tap_text "Edit text"
    sleep 1.5
    if e2e_text_on_screen "Draft text"; then opened=1; break; fi
done
[ "$opened" = "1" ] || fail "editor never opened from the Edit text tap"
# The editor field opens focused, so the IME can cover the Save/Cancel
# row (a fresh AVD shows it; pooled AVDs often do not), and with a
# long draft the row can sit below the fold either way. Dismiss the
# IME when present, then scroll the row into view.
hide_keyboard
e2e_scroll_to_text "Save edit" || fail "Save edit not reachable by scrolling"
e2e_assert_text "Cancel"
# The editor is prefilled with the full raw body (markdown source,
# which the rendered body never shows verbatim).
e2e_assert_text "# Draft for Dana"
replace_editor_body "# Draft for Dana" "EditedBodyToken$RUN_ID"
hide_keyboard
e2e_scroll_to_text "Save edit" || fail "Save edit not reachable by scrolling"
e2e_tap_text "Save edit"
e2e_wait_text "EditedBodyToken$RUN_ID" 15
e2e_wait_text "Show original" 15
e2e_assert_text "edited"
e2e_screenshot 01-edited
e2e_assert_status_bar_legible "$E2E_OUT/01-edited.png" edited
echo "e2e: saved edit renders with the edited marker and original toggle"

# The double stored the edit with the real store's shape.
AI_ITEM "$DANA" | grep -q "EditedBodyToken$RUN_ID" || fail "edited body not stored"
AI_ITEM "$DANA" | python3 -c "
import json, sys
item = json.load(sys.stdin)
assert item['edited'] is True, 'edited flag not set'
assert 'DistinctiveBodyToken$RUN_ID' in item['original_body'], 'original body not preserved'
assert item['edit_history'], 'edit_history empty'
assert 'EditedBodyToken$RUN_ID' in item['edit_history'][-1]['body'], 'edit history missing the edit'
print('e2e: stored edit verified (body, original_body, edit_history)')
" || fail "stored edit failed shape check"

# --- Show original / Show current ---------------------------------------
e2e_tap_text "Show original"
e2e_wait_text "DistinctiveBodyToken$RUN_ID" 15
e2e_assert_text "Show current"
if e2e_text_on_screen "EditedBodyToken$RUN_ID"; then
    fail "edited body still shown while viewing the original"
fi
e2e_screenshot 02-original
e2e_assert_status_bar_legible "$E2E_OUT/02-original.png" original
e2e_tap_text "Show current"
e2e_wait_text "EditedBodyToken$RUN_ID" 15
echo "e2e: original toggle shows the filed text and back"

# --- Cancel discards ------------------------------------------------------
e2e_tap_text "Edit text"
e2e_wait_text "Save edit" 15
replace_editor_body "EditedBodyToken" "CancelToken$RUN_ID"
hide_keyboard
e2e_tap_text "Cancel"
sleep 1
if e2e_text_on_screen "CancelToken$RUN_ID"; then
    fail "cancelled edit text leaked into the detail"
fi
e2e_assert_text "EditedBodyToken$RUN_ID"
if AI_ITEM "$DANA" | grep -q "CancelToken"; then
    fail "cancelled edit reached the backend"
fi
echo "e2e: cancel discards the edit, body and store unchanged"

# --- archived item: no Edit text ------------------------------------------
hide_keyboard
adb_e shell input keyevent 4
e2e_wait_text "Ready (2)" 15
e2e_tap_text "Archived (1)"
sleep 1
e2e_tap_text "Archived research $RUN_ID"
e2e_wait_text "Copy text" 15
if e2e_text_on_screen "Edit text"; then
    fail "archived item offers Edit text"
fi
echo "e2e: archived item has no Edit text"
adb_e shell input keyevent 4
e2e_wait_text "Ready (2)" 15

# --- postures ---------------------------------------------------------------
_e2e_posture_reset
e2e_launch "$PKG/.MainActivity"
e2e_wait_text "Ready (2)" 20
e2e_screenshot 03-list-folded
e2e_assert_status_bar_legible "$E2E_OUT/03-list-folded.png" folded
_e2e_unfold
e2e_launch "$PKG/.MainActivity"
e2e_wait_text "Ready (2)" 20
e2e_screenshot 04-list-unfolded
e2e_assert_status_bar_legible "$E2E_OUT/04-list-unfolded.png" unfolded
_e2e_posture_reset

echo "e2e: PASS, edit-text (edit, marker, original toggle, cancel, archived, postures)"
