#!/usr/bin/env bash
# agent_inbox folded-history: the detail screen pins the reply bar
# (reply field + Send reply) at the bottom, visible without any
# scrolling, and the History section starts folded behind one
# "History · N versions" row; tapping the row expands the past
# revisions inline (note above body, newest first), tapping again
# folds them away. Posture shots folded + unfolded with status bar
# legibility. Local double only.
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
# A long current body so the detail scrolls well past one screen:
# the reply bar must still be visible before any scrolling, and
# the folded History row sits far below the fold.
long_body = ("CurrentBodyToken" + run + " the current version.\n\n" +
             "\n\n".join("Filler paragraph %02d of the current draft, long enough to push History far down the page." % i for i in range(1, 15)))
print(json.dumps({"items": [
    it(f"item-long-{run}", kind="Draft",
       title=f"Long revised draft {run}",
       body=long_body,
       note="CurrentNoteToken" + run + " the latest revision note.",
       revised_at="2026-12-05T08:00:00Z",
       revision_history=[
           {"body": "OldestBodyToken" + run + " the first filed version.",
            "note": "OldestNoteToken" + run + " filed the first pass.",
            "revised_at": "2026-12-03T09:00:00Z"},
           {"body": "MiddleBodyToken" + run + " the second version.",
            "note": "MiddleNoteToken" + run + " second pass.",
            "revised_at": "2026-12-04T09:00:00Z"},
           {"body": "NewestBodyToken" + run + " the third version.",
            "note": "NewestNoteToken" + run + " third pass.",
            "revised_at": "2026-12-04T15:00:00Z"}],
       created_at="2026-12-05T08:00:00Z", updated_at="2026-12-05T08:00:00Z"),
]}))
PY
}

ai_start_backend
adb_e shell am force-stop "$PKG"
AI_SEED "$(seed)"
AI_LAUNCH
# The first list fetch can race the pooled emulator's networking
# (the app lands in "Failed to connect" though the double is up):
# tap Retry and keep waiting, the comments.sh pattern.
ready=""
for i in $(seq 1 40); do
    if e2e_text_on_screen "Ready (1)"; then ready=1; break; fi
    if e2e_text_on_screen "Failed to connect"; then e2e_tap_text "Retry" || true; fi
    sleep 1
done
[ -n "$ready" ] || fail "list did not load after launch (with Retry taps)"
e2e_tap_text "Long revised draft $RUN_ID"
e2e_wait_text "CurrentBodyToken$RUN_ID" 15

# --- sticky bar: visible with NO scrolling ----------------------------
e2e_assert_text "Optional general note"
e2e_assert_text "Send reply"
echo "e2e: reply bar is visible on open, before any scrolling"
e2e_screenshot 01-detail-top
e2e_assert_status_bar_legible "$E2E_OUT/01-detail-top.png" detail-top

# --- history starts folded --------------------------------------------
e2e_scroll_to_text "History · 3 versions" || fail "folded History row not found"
e2e_assert_text "History · 3 versions"
if e2e_text_on_screen "NewestNoteToken$RUN_ID"; then
    fail "history content visible before expanding the row"
fi
echo "e2e: history starts folded behind the count row"

# --- tap expands: newest first, note above body ------------------------
# Verify-and-retry the tap: a tap that lands while the LazyColumn is
# still settling after the scroll hunt is swallowed (the documented
# comments.sh trap). The expanded revision sits below the row at the
# very bottom of the viewport, so it is only composed once scrolled
# to: the check scrolls to the newest note instead of merely looking
# for it in the current dump.
sleep 1
expanded=""
for i in 1 2 3; do
    e2e_tap_text "History · 3 versions" || true
    sleep 1
    if e2e_scroll_to_text "NewestNoteToken$RUN_ID third pass." 6; then expanded=1; break; fi
    e2e_scroll_to_text "History · 3 versions" 6 || true
    sleep 1
done
[ -n "$expanded" ] || fail "history did not expand after tapping the row"
e2e_assert_text "NewestBodyToken$RUN_ID"
ny=$(y_top "NewestNoteToken$RUN_ID"); nby=$(y_top "NewestBodyToken$RUN_ID")
[ -n "$ny" ] && [ -n "$nby" ] || fail "expanded history missing a node (ny=$ny nby=$nby)"
[ "$ny" -lt "$nby" ] || fail "newest history note is not above its body ($ny !< $nby)"
echo "e2e: tapping the row expands history, newest note ($ny) above its body ($nby)"
e2e_scroll_to_text "OldestBodyToken$RUN_ID the first filed version." || fail "oldest revision not reachable after expanding"
e2e_assert_text "OldestNoteToken$RUN_ID"
# The bar stays pinned even scrolled to the very end of the history.
e2e_assert_text "Send reply"
echo "e2e: all three revisions render expanded; reply bar still pinned at the end"
e2e_screenshot 02-history-expanded
e2e_assert_status_bar_legible "$E2E_OUT/02-history-expanded.png" history-expanded

# --- tap again folds ----------------------------------------------------
# Folded is proven by search: with the row back in view, a short
# scroll hunt for the newest note must come up empty (when expanded,
# the note is within a swipe or two below the row).
folded=""
for i in 1 2 3; do
    e2e_scroll_to_text "History · 3 versions" 8 || fail "History row not found for re-fold"
    sleep 1
    e2e_tap_text "History · 3 versions" || true
    sleep 1
    if ! e2e_scroll_to_text "NewestNoteToken$RUN_ID third pass." 3; then folded=1; break; fi
done
[ -n "$folded" ] || fail "history content still visible after folding the row again"
echo "e2e: tapping the row again folds history away"
e2e_screenshot 03-history-folded
e2e_assert_status_bar_legible "$E2E_OUT/03-history-folded.png" history-folded

# --- postures: reopening the item resets to folded + pinned bar --------
adb_e shell input keyevent 4
e2e_wait_text "Ready (1)" 15
_e2e_posture_reset
e2e_tap_text "Long revised draft $RUN_ID"
e2e_wait_text "CurrentBodyToken$RUN_ID" 15
e2e_assert_text "Send reply"
e2e_scroll_to_text "History · 3 versions" || fail "folded History row not found (folded posture)"
if e2e_text_on_screen "NewestNoteToken$RUN_ID"; then
    fail "history not folded on reopen (folded posture)"
fi
echo "e2e: folded posture reopens with the bar pinned and history folded"
e2e_screenshot 04-folded
e2e_assert_status_bar_legible "$E2E_OUT/04-folded.png" folded

adb_e shell input keyevent 4
e2e_wait_text "Ready (1)" 15
_e2e_unfold
e2e_launch "$PKG/.MainActivity"
e2e_wait_text "Ready (1)" 20
e2e_tap_text "Long revised draft $RUN_ID"
e2e_wait_text "CurrentBodyToken$RUN_ID" 15
e2e_assert_text "Send reply"
e2e_scroll_to_text "History · 3 versions" || fail "folded History row not found (unfolded)"
if e2e_text_on_screen "NewestNoteToken$RUN_ID"; then
    fail "history not folded on reopen (unfolded)"
fi
echo "e2e: unfolded reopens with the bar pinned and history folded"
e2e_screenshot 05-unfolded
e2e_assert_status_bar_legible "$E2E_OUT/05-unfolded.png" unfolded
_e2e_posture_reset

echo "e2e: PASS, folded-history (sticky bar, folded default, expand/fold, postures)"
