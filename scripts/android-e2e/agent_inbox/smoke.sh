#!/usr/bin/env bash
# agent_inbox smoke: list sections render (Ready / Replied / Actioned
# collapsed / Archived collapsed, Ready count badge), the Dana style
# draft opens with its markdown rendered, Copy text puts the full raw
# body on the clipboard (verified by pasting into the detail's own
# multiline reply field, since this image has no shell clipboard
# read), and posture shots folded + unfolded
# with status bar legibility. Runs against the local double only.
. "$(dirname "${BASH_SOURCE[0]}")/../lib.sh"
. "$(dirname "${BASH_SOURCE[0]}")/env.sh"

PKG="${E2E_PKG:?}"
RUN_ID=$(date +%s)

fail() { echo "e2e: FAIL - $*" >&2; exit 1; }

ai_start_backend
adb_e shell am force-stop "$PKG"
AI_SEED "$(ai_seed_items "$RUN_ID")"
AI_LAUNCH

# --- list sections ---------------------------------------------------
e2e_wait_text "Ready (2)" 15
e2e_assert_text "Replied (1)"
e2e_assert_text "Actioned (1)"
e2e_assert_text "Archived (1)"
# Ready items visible, newest first section content present.
e2e_assert_text "Draft reply to Dana about Alarm Monitoring alarms $RUN_ID"
e2e_assert_text "Onboarding document $RUN_ID"
e2e_assert_text "Draft"
e2e_assert_text "Document"
# Collapsed sections hide their items by default.
if e2e_text_on_screen "Finished draft $RUN_ID"; then
    fail "actioned item visible while Actioned is collapsed"
fi
if e2e_text_on_screen "Archived research $RUN_ID"; then
    fail "archived item visible while Archived is collapsed"
fi
e2e_screenshot 01-list
e2e_assert_status_bar_legible "$E2E_OUT/01-list.png" list

# --- open the Dana draft ---------------------------------------------
e2e_tap_text "Draft reply to Dana about Alarm Monitoring alarms $RUN_ID"
e2e_wait_text "Draft for Dana" 15
e2e_assert_text "Copy text"
e2e_assert_text "Mark actioned"
e2e_assert_text "Send reply"
# Markdown rendered for reading: heading text present, body present.
e2e_assert_text "Hi Dana,"
e2e_screenshot 02-detail
e2e_assert_status_bar_legible "$E2E_OUT/02-detail.png" detail

# --- copy text, verify by paste ---------------------------------------
# Paste into the detail's own reply field (multiline). The Settings
# search field technique used for single-line copies truncates a
# multiline body at its first newline, so it cannot verify this one.
e2e_tap_text "Copy text"
sleep 1
e2e_tap_text "Reply"
sleep 1
adb_e shell input keycombination CTRL_LEFT V
sleep 1
if ! e2e_text_on_screen "DistinctiveBodyToken$RUN_ID"; then
    fail "clipboard does not contain the item body after Copy text"
fi
echo "e2e: clipboard verified, body token pasted into the reply field"
adb_e shell input keycombination CTRL_LEFT A >/dev/null 2>&1 || true
adb_e shell input keyevent DEL >/dev/null 2>&1 || true
# First back dismisses the soft keyboard raised by the reply field;
# the second leaves the detail screen for the list.
adb_e shell input keyevent 4
sleep 1
adb_e shell input keyevent 4
e2e_wait_text "Ready (2)" 15

# --- postures (manual: e2e_posture_shots asserts a fixed node name) ---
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

echo "e2e: PASS, smoke (sections, badge, Dana draft, copy text, postures)"
