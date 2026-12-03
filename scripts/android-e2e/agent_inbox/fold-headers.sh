#!/usr/bin/env bash
# agent_inbox fold-headers: every section header folds and unfolds on
# tap. Ready starts expanded: tapping its header hides its items
# while the header and count stay on screen; tapping again restores
# them. Actioned starts collapsed: tapping unfolds it (its item
# appears, and the header's Archive all button is present without
# having archived anything), tapping again folds it back. Posture
# shots folded + unfolded with status bar legibility; the unfolded
# leg repeats the Ready fold/unfold assertions. Runs against the
# local double only.
. "$(dirname "${BASH_SOURCE[0]}")/../lib.sh"
. "$(dirname "${BASH_SOURCE[0]}")/env.sh"

PKG="${E2E_PKG:?}"
RUN_ID=$(date +%s)

fail() { echo "e2e: FAIL - $*" >&2; exit 1; }

ai_start_backend
adb_e shell am force-stop "$PKG"
AI_SEED "$(ai_seed_items "$RUN_ID")"
AI_LAUNCH

# --- Ready folds and unfolds -----------------------------------------
e2e_wait_text "Ready (2)" 15
e2e_assert_text "Draft reply to Dana about Alarm Monitoring alarms $RUN_ID"
e2e_assert_text "Onboarding document $RUN_ID"
e2e_tap_text "Ready (2)"
e2e_wait_gone "Draft reply to Dana about Alarm Monitoring alarms $RUN_ID" 10
e2e_wait_gone "Onboarding document $RUN_ID" 10
# Header and count remain on screen while the section is folded.
e2e_assert_text "Ready (2)"
e2e_screenshot 01-ready-folded
e2e_assert_status_bar_legible "$E2E_OUT/01-ready-folded.png" ready-folded
e2e_tap_text "Ready (2)"
e2e_wait_text "Draft reply to Dana about Alarm Monitoring alarms $RUN_ID" 15
e2e_assert_text "Onboarding document $RUN_ID"
echo "e2e: Ready fold/unfold verified"

# --- Actioned unfolds and folds ---------------------------------------
if e2e_text_on_screen "Finished draft $RUN_ID"; then
    fail "actioned item visible while Actioned starts collapsed"
fi
e2e_tap_text "Actioned (1)"
e2e_wait_text "Finished draft $RUN_ID" 15
# Unfolding also reveals the header's Archive all button; it is its
# own tap target, and merely unfolding must not archive anything.
e2e_assert_text "Archive all"
[ "$(AI_STATUS "item-actioned-$RUN_ID")" = "actioned" ] \
    || fail "actioned item changed state on unfold (Archive all misfire?)"
e2e_screenshot 02-actioned-unfolded
e2e_assert_status_bar_legible "$E2E_OUT/02-actioned-unfolded.png" actioned-unfolded
e2e_tap_text "Actioned (1)"
e2e_wait_gone "Finished draft $RUN_ID" 10
e2e_assert_text "Actioned (1)"
echo "e2e: Actioned unfold/fold verified"

# --- postures -----------------------------------------------------------
_e2e_posture_reset
e2e_launch "$PKG/.MainActivity"
e2e_wait_text "Ready (2)" 20
e2e_screenshot 03-list-folded
e2e_assert_status_bar_legible "$E2E_OUT/03-list-folded.png" folded
_e2e_unfold
e2e_launch "$PKG/.MainActivity"
e2e_wait_text "Ready (2)" 20
# The unfolded posture verifies the same fold/unfold behavior, not
# just the screenshot: Ready starts expanded in this posture too.
e2e_assert_text "Draft reply to Dana about Alarm Monitoring alarms $RUN_ID"
e2e_assert_text "Onboarding document $RUN_ID"
e2e_tap_text "Ready (2)"
e2e_wait_gone "Draft reply to Dana about Alarm Monitoring alarms $RUN_ID" 10
e2e_wait_gone "Onboarding document $RUN_ID" 10
# Header and count remain on screen while the section is folded.
e2e_assert_text "Ready (2)"
e2e_tap_text "Ready (2)"
e2e_wait_text "Draft reply to Dana about Alarm Monitoring alarms $RUN_ID" 15
e2e_assert_text "Onboarding document $RUN_ID"
echo "e2e: Ready fold/unfold verified unfolded"
e2e_screenshot 04-list-unfolded
e2e_assert_status_bar_legible "$E2E_OUT/04-list-unfolded.png" unfolded
_e2e_posture_reset

echo "e2e: PASS, fold-headers (Ready fold/unfold, Actioned unfold/fold, postures)"
