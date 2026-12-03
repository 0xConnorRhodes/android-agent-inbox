#!/usr/bin/env bash
# agent_inbox annotate: the pop-up comment editor driven from the
# text selection toolbar, on a LONG item (annotate-popup session,
# 2026-12-02). Covers: scroll into the middle of a long body,
# long-press selection shows the selection toolbar (Copy, Select
# all, Add comment), Add comment opens the bottom-sheet editor in
# place (quoted passage, chips, focused field, Cancel / Add, all
# fully visible without scrolling), a chip appends its phrase,
# Add saves with the scroll position unchanged (the body node's
# bounds are identical before and after) and the passage left
# highlighted (screenshot), and a second annotation cancelled from
# the sheet is discarded. Runs against the local double only.
. "$(dirname "${BASH_SOURCE[0]}")/../lib.sh"
. "$(dirname "${BASH_SOURCE[0]}")/env.sh"

PKG="${E2E_PKG:?}"
RUN_ID=$(date +%s)
LONG="item-long-$RUN_ID"

fail() { echo "e2e: FAIL - $*" >&2; exit 1; }

hide_keyboard() {
    # Same helper as comments.sh: poll for the IME, then BACK.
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

type_into() { # field-text-to-tap typed-text
    e2e_tap_text "$1"
    sleep 1
    adb_e shell input text "$2"
    sleep 1
}

seed_long_item() {
    python3 - "$RUN_ID" <<'PY'
import json, sys
run = sys.argv[1]
paras = [
    "# Long draft " + run,
    "ExtendedTextStart" + run + " opening paragraph with enough ordinary"
    " words to wrap across the screen width in both postures of the"
    " fold, so the document reads like a real draft from the top.",
]
for i in range(1, 29):
    paras.append(
        "Filler paragraph %d: " % i
        + " ".join(["ordinary"] * 30)
        + " filler%d." % i)
paras.insert(16,
    "The AnnotateToken" + run + " paragraph: one distinctive word in"
    " the middle of the document for an annotation to anchor on,"
    " surrounded by plain sentences so the passage reads like real"
    " draft text from Connor's inbox.")
item = dict(
    id="item-long-" + run, kind="Draft",
    title="Long annotate target " + run,
    body="\n\n".join(paras), link=None, attachment=None, source=None,
    status="ready", created_at="2026-12-01T12:00:00Z",
    updated_at="2026-12-01T12:00:00Z", replies=[])
print(json.dumps({"items": [item]}))
PY
}

body_bounds() { # bounds of the (single, huge) body text node
    e2e_node_bounds_substring "ExtendedTextStart$RUN_ID" 2>/dev/null || true
}

# Long-press words at a scan of screen heights until the selection
# toolbar (Select all + Add comment) appears. The body is one text
# node, so a line's exact y is not in the dump; the scan finds a
# selectable word wherever the scroll stopped.
select_word_in_body() {
    local size w h fy x y
    size=$(adb_e shell wm size | tr -d '\r' | grep -oE '[0-9]+x[0-9]+' | head -1)
    w=${size%x*}; h=${size#*x}
    for fy in 35 45 55 65 30 50 60 40; do
        x=$((w / 2)); y=$((h * fy / 100))
        adb_e shell input swipe "$x" "$y" "$x" "$y" 1200
        sleep 1
        if e2e_text_on_screen "Select all" && e2e_text_on_screen "Add comment"; then
            return 0
        fi
    done
    return 1
}

scroll_up_once() {
    # A short, fast swipe: a slow drag over the body text field is
    # partly eaten by the field's own drag handling and the list
    # barely moves (first annotate run: three 300ms drags moved
    # the detail by one header row).
    local w h
    read -r w h <<< "$(e2e_disp_size)"
    adb_e shell input swipe $((w / 2)) $((h * 70 / 100)) $((w / 2)) $((h * 35 / 100)) 150
    sleep 1
}

launch_app() {
    if AI_LAUNCH; then return 0; fi
    # A freshly booted pooled fold emulator can greet the first
    # launch with a "System UI isn't responding" ANR dialog that
    # keeps the app out of the dump until dismissed (both annotate
    # attempts on 2026-12-02; the runner only dismisses it between
    # scenarios, and comments.sh, running second, never saw it).
    # Dismiss it and launch again.
    if e2e_text_on_screen "isn't responding"; then
        e2e_tap_text "Wait" || true
        sleep 2
    fi
    AI_LAUNCH
}

ai_start_backend
adb_e shell am force-stop "$PKG"
adb_e shell pm grant "$PKG" android.permission.POST_NOTIFICATIONS 2>/dev/null || true
AI_SEED "$(seed_long_item)"
launch_app
ready=""
for i in $(seq 1 40); do
    if e2e_text_on_screen "Ready (1)"; then ready=1; break; fi
    if e2e_text_on_screen "Failed to connect"; then e2e_tap_text "Retry" || true; fi
    sleep 1
done
[ -n "$ready" ] || fail "list did not load after launch (with Retry taps)"

# --- open the long item and scroll into the middle of the body --------
e2e_tap_text "Long annotate target $RUN_ID"
# Detail-loaded signal is the body itself: on a long item the
# Send reply button sits below the whole body in the LazyColumn
# and is never composed (so never in the dump) until scrolled to.
e2e_wait_text "ExtendedTextStart$RUN_ID" 15
scroll_up_once
scroll_up_once
scroll_up_once
before=$(body_bounds)
[ -n "$before" ] || fail "body node not found after scrolling"
read -r bx1 by1 bx2 by2 <<< "$before"
echo "e2e: body bounds before annotate: $before"

# --- selection toolbar: Copy / Select all / Add comment ---------------
select_word_in_body || fail "long-press selection never showed the selection toolbar"
# Waits, not immediate asserts: the scan's last long press can
# leave the menu mid-re-show, and an immediate dump catches it
# between states (unfolded leg, 2026-12-02: scan saw Select all +
# Add comment, the very next dump had already lost Copy).
e2e_wait_text "Copy" 10
e2e_wait_text "Select all" 10
e2e_wait_text "Add comment" 10
e2e_assert_fully_visible "Add comment" || fail "Add comment not fully visible in the selection toolbar"
echo "e2e: selection toolbar shows Copy, Select all, Add comment"
e2e_screenshot 01-selection-toolbar
e2e_assert_status_bar_legible "$E2E_OUT/01-selection-toolbar.png" annotate

# --- the sheet opens in place, sized to fit ----------------------------
e2e_tap_text "Add comment"
e2e_wait_text "Rewrite this" 15
e2e_assert_text "Cancel"
e2e_assert_fully_visible "Add" || fail "sheet Add action not fully visible without scrolling"
echo "e2e: comment editor sheet opened over the same scroll position"
e2e_screenshot 02-annotate-sheet
e2e_assert_status_bar_legible "$E2E_OUT/02-annotate-sheet.png" annotate

# --- chip + free text, Add saves, scroll position unchanged ------------
e2e_tap_text "Rewrite this"
sleep 1
e2e_assert_text "Rewrite this."
type_into "Comment" "AnnotateNote$RUN_ID"
hide_keyboard
sleep 1
e2e_tap_text "Add"
e2e_wait_gone "Rewrite this" 15
after=$(body_bounds)
[ -n "$after" ] || fail "body node not found after Add"
read -r ax1 ay1 ax2 ay2 <<< "$after"
echo "e2e: body bounds after annotate: $after"
dy=$((ay1 - by1)); [ "$dy" -lt 0 ] && dy=$((-dy))
[ "$dy" -le 4 ] || fail "scroll position moved across Add (body top $by1 -> $ay1)"
echo "e2e: comment saved in place, scroll position unchanged, passage highlighted (screenshot)"
e2e_screenshot 03-after-add

# --- Cancel discards a second annotation -------------------------------
select_word_in_body || fail "second long-press selection never showed the toolbar"
e2e_tap_text "Add comment"
e2e_wait_text "Rewrite this" 15
type_into "Comment" "DiscardMe$RUN_ID"
hide_keyboard
sleep 1
e2e_tap_text "Cancel"
e2e_wait_gone "DiscardMe$RUN_ID" 15
echo "e2e: Cancel discarded the second annotation"

# --- the saved comment is the only pending one --------------------------
# e2e_scroll_to_text cannot find the comment: it looks the target
# up by EXACT node text, and the card's text node is the whole
# comment ("Rewrite this. AnnotateNote..."), never the token
# alone. Scroll with flings and check the dump for the token
# instead. A tap first collapses the leftover selection so the
# drags are not eaten by the text field's selection handling.
read -r w h <<< "$(e2e_disp_size)"
adb_e shell input tap $((w / 2)) $((h / 5))
sleep 1
# If the tap landed on the re-shown toolbar's Add comment instead
# of the text, the sheet reopened: cancel out of it.
if e2e_text_on_screen "Rewrite this"; then
    e2e_tap_text "Cancel"
    e2e_wait_gone "Rewrite this" 10
fi
found=""
for i in $(seq 1 20); do
    if e2e_text_on_screen "AnnotateNote$RUN_ID"; then found=1; break; fi
    adb_e shell input swipe $((w / 2)) $((h * 75 / 100)) $((w / 2)) $((h * 25 / 100)) 150
    sleep 1
done
[ -n "$found" ] || fail "saved comment not reachable by scrolling"
e2e_assert_text "Comment 1"
if e2e_text_on_screen "Comment 2"; then
    fail "a second pending comment exists after Cancel"
fi
if e2e_text_on_screen "DiscardMe$RUN_ID"; then
    fail "cancelled comment text is still present"
fi
echo "e2e: exactly one pending comment, the saved one"

echo "e2e: PASS, annotate (toolbar, sheet in place, chip, add keeps scroll, cancel discards)"
