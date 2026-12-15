#!/usr/bin/env bash
# agent_inbox comments: anchored draft comments end to end against
# the local double. Covers: reply history renders a commented reply
# (quote + comment), long-press text selection in the detail body
# surfaces the selection toolbar's Add comment, the bottom-sheet editor (quote shown, chip
# appends its phrase, free text), edit and delete of a pending
# comment, the Message to agent preview (quote + comment + general),
# and Send submitting {text, comments:[{quote,text}]} so the item
# moves to Replied with the comments stored on the reply. Voice with
# no comments pending is covered by write-actions.sh. Runs against
# the local double only.
. "$(dirname "${BASH_SOURCE[0]}")/../lib.sh"
. "$(dirname "${BASH_SOURCE[0]}")/env.sh"

PKG="${E2E_PKG:?}"
RUN_ID=$(date +%s)
DANA="item-dana-$RUN_ID"
RESEARCH="item-replied-$RUN_ID"

fail() { echo "e2e: FAIL - $*" >&2; exit 1; }

hide_keyboard() {
    # Poll for the IME, then BACK (consumed by the IME whenever it
    # is shown). The check captures dumpsys output first: a grep -q
    # in the pipeline exits on match, upstream dies with SIGPIPE,
    # and pipefail (env.sh) turns that into a false "not shown".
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

# Long-press the body at a few spots until a selection sticks and
# the Add comment bar appears. The body is one read-only text field;
# a stationary long press selects the word under the point.
select_body_word() {
    local size w h fx fy x y bounds x1 y1 x2 y2 i dy
    # Press directly on the token word first: it is the last line of
    # the body field, so press near the start of the field's bottom
    # line, from the field's real bounds. The percentage scan below
    # missed on the unfolded fold, where wm size reports the cover
    # display and the percentages landed on blank lines and buttons
    # while the selection never registered (fold run, 2026-12-02).
    for i in 1 2 3; do
        bounds=$(e2e_node_bounds_substring "DistinctiveBodyToken$RUN_ID" 2>/dev/null || true)
        if [ -n "$bounds" ]; then
            read -r x1 y1 x2 y2 <<< "$bounds"
            for dy in 25 45 65; do
                x=$((x1 + (x2 - x1) / 10)); y=$((y2 - dy))
                adb_e shell input swipe "$x" "$y" "$x" "$y" 1200
                sleep 1
                if e2e_text_on_screen "Add comment"; then return 0; fi
            done
        fi
        sleep 1
    done
    size=$(adb_e shell wm size | tr -d '\r' | grep -oE '[0-9]+x[0-9]+' | head -1)
    w=${size%x*}; h=${size#*x}
    for fy in 30 40 50 26 58; do
        x=$((w / 2)); y=$((h * fy / 100))
        adb_e shell input swipe "$x" "$y" "$x" "$y" 1200
        sleep 1
        if e2e_text_on_screen "Add comment"; then return 0; fi
        # The bar may sit below the fold; nudge the list and recheck.
        adb_e shell input swipe $((w / 2)) $((h * 60 / 100)) $((w / 2)) $((h * 45 / 100)) 200
        sleep 1
        if e2e_text_on_screen "Add comment"; then return 0; fi
        adb_e shell input swipe $((w / 2)) $((h * 45 / 100)) $((w / 2)) $((h * 60 / 100)) 200
        sleep 1
    done
    return 1
}

type_reply_verified() { # typed-text
    # The Reply tap can land while the column is still settling from
    # the scroll that revealed the field: the tap is swallowed, focus
    # stays on the app-bar back button, and input text goes nowhere
    # (run 17 dump: field unfocused and empty). Verify and retry.
    local i
    for i in 1 2 3; do
        type_into "Reply" "$1"
        if e2e_text_on_screen "$1"; then return 0; fi
    done
    return 1
}

add_comment_with_text() { # typed-token
    select_body_word || fail "no text selection produced the Add comment bar"
    e2e_tap_text "Add comment"
    e2e_wait_text "Rewrite this" 15
    type_into "Comment" "$1"
    hide_keyboard # hide the soft keyboard covering the button below
    sleep 1
    e2e_tap_text "Add"
    e2e_wait_text "Comment 1" 15
}

ai_start_backend
adb_e shell am force-stop "$PKG"
adb_e shell pm grant "$PKG" android.permission.POST_NOTIFICATIONS 2>/dev/null || true
AI_SEED "$(ai_seed_items "$RUN_ID")"
AI_LAUNCH
# The first list fetch can race the pooled emulator's networking:
# the app lands in its Failed state ("Failed to connect") even
# though the backend double is up (its host-side seed succeeded).
# Tap the app's Retry and keep waiting instead of failing the run
# (e2e_wait_text gives up after 15s; runs 7, 14, 22 died here).
ready=""
for i in $(seq 1 40); do
    if e2e_text_on_screen "Ready (2)"; then ready=1; break; fi
    if e2e_text_on_screen "Failed to connect"; then e2e_tap_text "Retry" || true; fi
    sleep 1
done
[ -n "$ready" ] || fail "list did not load after launch (with Retry taps)"

# --- history: a commented reply renders quote + comment ---------------
e2e_tap_text "Vendor research $RUN_ID"
e2e_wait_text "Earlier reply" 15
e2e_assert_text "Research body."
e2e_assert_text "CommentedReplyToken rewrite this section."
echo "e2e: commented reply history renders quote and comment"
adb_e shell input keyevent 4
e2e_wait_text "Ready (2)" 15

# --- add a comment: selection, chip, free text -------------------------
e2e_tap_text "Draft reply to Dana about Alarm Monitoring alarms $RUN_ID"
e2e_wait_text "Send reply" 15
select_body_word || fail "no text selection produced the Add comment bar"
e2e_tap_text "Add comment"
e2e_wait_text "Rewrite this" 15
e2e_tap_text "Rewrite this"
sleep 1
e2e_assert_text "Rewrite this."
type_into "Comment" "Sharper$RUN_ID"
hide_keyboard # hide the soft keyboard covering the button below
sleep 1
e2e_tap_text "Add"
e2e_wait_text "Comment 1" 15
e2e_assert_text "Sharper$RUN_ID"
e2e_assert_text "Message to agent"
echo "e2e: comment added via selection, chip appended, preview visible"
e2e_screenshot 01-comments-pending
e2e_assert_status_bar_legible "$E2E_OUT/01-comments-pending.png" comments

# --- edit: another chip appends to the same comment ---------------------
e2e_tap_text "Edit"
e2e_wait_text "Save comment" 15
e2e_tap_text "Shorten this"
sleep 1
hide_keyboard # the editor now opens focused with the keyboard up; the dump reports the Save button behind the IME and taps land on Gboard keys
sleep 1
e2e_tap_text "Save comment"
e2e_wait_text "Shorten this." 15
echo "e2e: pending comment edited, chip appended"

# --- delete: the pending comment and preview go away ---------------------
e2e_tap_text "Delete"
e2e_wait_gone "Comment 1" 10
if e2e_text_on_screen "Message to agent"; then
    fail "preview still visible after deleting the only comment"
fi
echo "e2e: pending comment deleted, preview gone"

# --- add the final comment, a general note, and send ---------------------
add_comment_with_text "FinalComment$RUN_ID"
e2e_scroll_to_text "Reply" || fail "Reply field not reachable by scrolling"
type_reply_verified "General$RUN_ID" || fail "general reply text never landed in the Reply field"
# Dismiss the IME when it is up (it covers the viewport bottom on
# fresh AVDs, so the preview item below the pending comments is not
# composed and scrolling up cannot reach it). hide_keyboard only
# sends BACK when the IME is shown, so it never pops to the list —
# the blind BACK that did pop is why this step avoids BACK outright.
hide_keyboard
sleep 1
sleep 1
if ! e2e_scroll_up_to_text "Message to agent"; then
    echo "e2e: visible texts at preview-scroll failure:" >&2
    e2e_dump | head -c 6000 >&2 || true
    fail "preview not reachable by scrolling"
fi
e2e_assert_text "Message to agent"
e2e_assert_text "General:"
# The keyboard is still open from typing the general reply and it
# covers the Send button: the dump reports the button's layout
# bounds behind the IME, so taps land on Gboard keys (run 23
# screenshot; three taps, no POST reached the backend).
hide_keyboard
e2e_scroll_to_text "Send reply" || fail "Send reply not reachable by scrolling"
# Verify-and-retry the Send tap: a tap that lands while the column is
# still settling is swallowed and no request reaches the backend
# (run 18 backend log: no POST /reply at all).
sent=""
for i in 1 2 3; do
    e2e_tap_text "Send reply" || true
    sleep 2
    if [ "$(AI_STATUS "$DANA")" = "replied" ]; then sent=1; break; fi
done
[ -n "$sent" ] || fail "item did not move to Replied after sending comments"
AI_ITEM "$DANA" | grep -q "FinalComment$RUN_ID" || fail "sent comment text not stored on the reply"
AI_ITEM "$DANA" | grep -q '"comments"' || fail "reply carries no comments array"
AI_ITEM "$DANA" | grep -q "General$RUN_ID" || fail "general reply text not stored"
AI_ITEM "$DANA" | python3 -c "
import json, sys
item = json.load(sys.stdin)
sent = [r for r in item['replies'] if r.get('comments')]
assert sent, 'no commented reply stored'
c = sent[-1]['comments'][0]
assert c['quote'].strip(), 'stored comment quote is empty'
assert 'FinalComment$RUN_ID' in c['text'], 'stored comment text mismatch'
print('e2e: stored comment quote:', c['quote'][:60])
" || fail "stored comment failed shape check"
echo "e2e: send submitted comments + general text, item replied"

# History now shows the sent comment on the reloaded detail.
e2e_wait_text "FinalComment$RUN_ID" 15
echo "e2e: sent comment renders in reply history"

echo "e2e: PASS, comments (history, select, chip, edit, delete, preview, send)"
