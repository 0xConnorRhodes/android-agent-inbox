#!/usr/bin/env bash
# agent_inbox selection-edge: the text selection toolbar anchored
# near the RIGHT edge of the body must stay fully on screen
# (selection popup clipped session, 2026-12-05). The detail body
# is one read-only text field whose custom selection toolbar card
# (Copy / Select all / Add comment) was placed with its left edge
# at the selection's left and never clamped to the display, so a
# selection starting mid-line or further right pushed the last
# actions off the right edge, unreachable. Covers, in both fold
# postures: long-press a word near the right edge, the whole
# toolbar (first action Copy, last action Add comment) fully
# inside the display, and Select all / Copy still work from that
# toolbar. Runs against the local double only.
#
# Postures are wm overrides, the harness pattern: the pooled fold
# AVD boots at the inner display (2076x2152), so the folded leg
# narrows it to the cover display's 1080x2424 @ 420 first, the
# width where the clipping was reported, and the unfolded leg
# restores the inner size via _e2e_unfold.
. "$(dirname "${BASH_SOURCE[0]}")/../lib.sh"
. "$(dirname "${BASH_SOURCE[0]}")/env.sh"

PKG="${E2E_PKG:?}"
RUN_ID=$(date +%s)

# A failure mid-leg must not leak the wm overrides into the next
# scenario on this emulator. env.sh already owns an EXIT trap
# (ai_kill_backend); a bare second trap would replace it and leak
# the backend port instead, so chain both.
trap '_e2e_posture_reset; ai_kill_backend' EXIT

fail() { echo "e2e: FAIL - $*" >&2; exit 1; }

seed_item() {
    python3 - "$RUN_ID" <<'PY'
import json, sys
run = sys.argv[1]
paras = ["EdgeBodyStart" + run + " " + " ".join(["short"] * 40) + " end."]
for i in range(1, 16):
    paras.append("Filler %d: " % i + " ".join(["plain"] * 34) + " done%d." % i)
item = dict(
    id="item-edge-" + run, kind="Draft",
    title="Selection edge target " + run,
    body="\n\n".join(paras), link=None, attachment=None, source=None,
    status="ready", created_at="2026-12-01T12:00:00Z",
    updated_at="2026-12-01T12:00:00Z", replies=[])
print(json.dumps({"items": [item]}))
PY
}

launch_app() {
    if AI_LAUNCH; then return 0; fi
    # Same first-launch ANR guard as annotate.sh.
    if e2e_text_on_screen "isn't responding"; then
        e2e_tap_text "Wait" || true
        sleep 2
    fi
    AI_LAUNCH
}

open_item() {
    launch_app
    local ready=""
    for i in $(seq 1 40); do
        if e2e_text_on_screen "Ready (1)"; then ready=1; break; fi
        if e2e_text_on_screen "Failed to connect"; then e2e_tap_text "Retry" || true; fi
        sleep 1
    done
    [ -n "$ready" ] || fail "list did not load after launch (with Retry taps)"
    e2e_tap_text "Selection edge target $RUN_ID"
    e2e_wait_text "EdgeBodyStart$RUN_ID" 15
}

# Long-press words near the right edge until the selection toolbar
# shows. The toolbar nodes are in the dump even when the card is
# laid out off screen, so presence here is not the assert; the
# bounds checks in check_toolbar_on_screen are. Display size via
# e2e_disp_size: it prefers the wm OVERRIDE, where a raw wm size
# parse reads the physical size first and would put the scan's x
# off the narrowed display entirely (folded leg, 2026-12-05).
select_word_at_right_edge() {
    local w h fx fy x y
    read -r w h <<< "$(e2e_disp_size)"
    for fx in 93 88 96; do
        for fy in 24 30 36 42 20; do
            x=$((w * fx / 100)); y=$((h * fy / 100))
            adb_e shell input swipe "$x" "$y" "$x" "$y" 1200
            sleep 1
            if e2e_text_on_screen "Add comment" && e2e_text_on_screen "Copy"; then
                return 0
            fi
        done
    done
    return 1
}

check_toolbar_on_screen() { # posture-label
    if ! select_word_at_right_edge; then
        # Diagnostics for the failure report: what is on screen,
        # and are any toolbar actions in the tree at all?
        e2e_screenshot "00-selection-scan-failed-$1" || true
        echo "e2e: dump actions at scan failure ($1):" >&2
        e2e_dump 2>/dev/null | grep -o 'text="[^"]*"' | sort | uniq -c | grep -E "Copy|Select all|Add comment" >&2 || echo "e2e: no toolbar actions in dump" >&2
        fail "right-edge long-press never showed the selection toolbar ($1)"
    fi
    e2e_wait_text "Select all" 10
    e2e_assert_fully_visible "Copy" || fail "Copy not fully visible in the selection toolbar ($1)"
    e2e_assert_fully_visible "Add comment" || fail "Add comment not fully visible in the selection toolbar ($1)"
    echo "e2e: selection toolbar fully on screen at the right edge ($1)"
    e2e_screenshot "01-selection-toolbar-$1"
    # The actions still work from the clamped toolbar: Select all
    # keeps the menu up, Copy dismisses it.
    e2e_tap_text "Select all"
    sleep 1
    e2e_assert_text "Add comment"
    e2e_tap_text "Copy"
    e2e_wait_gone "Add comment" 10
    echo "e2e: Select all and Copy work from the toolbar ($1)"
}

ai_start_backend
adb_e shell am force-stop "$PKG"
adb_e shell pm grant "$PKG" android.permission.POST_NOTIFICATIONS 2>/dev/null || true
AI_SEED "$(seed_item)"

# --- folded (cover width, wm override) -----------------------------------
adb_e shell wm size 1080x2424
adb_e shell wm density 420
sleep 2
open_item
check_toolbar_on_screen folded

# --- unfolded (inner display) ---------------------------------------------
adb_e shell input keyevent 4
sleep 1
_e2e_unfold
open_item
check_toolbar_on_screen unfolded
_e2e_posture_reset

echo "e2e: PASS, selection-edge (toolbar fully on screen at the right edge, both postures)"
