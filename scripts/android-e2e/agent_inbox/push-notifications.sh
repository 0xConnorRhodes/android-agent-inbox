#!/usr/bin/env bash
# agent_inbox push notifications: a filed (created) or revised
# (updated) item produces a phone notification, and tapping it opens
# that item's detail screen.
#
# A real UnifiedPush delivery cannot be simulated from adb (the
# distributor binds to the app process), so the push legs drive the
# app's debug-only PushTestReceiver, which assembles the API's exact
# payload and runs it through the same handler
# AgentInboxPushService uses (handleInboxPush). The tap leg opens
# the notification shade and taps the posted notification for real.
. "$(dirname "${BASH_SOURCE[0]}")/../lib.sh"
. "$(dirname "${BASH_SOURCE[0]}")/env.sh"

PKG="${E2E_PKG:?}"
RUN_ID=$(date +%s)
ITEM_ID="item-dana-$RUN_ID"
TITLE="Draft reply to Dana about Alarm Monitoring alarms $RUN_ID"

fail() { echo "e2e: FAIL - $*" >&2; exit 1; }

wait_notification_text() { # SUBSTRING, poll the notification dump
    # Grep a FILE, never a pipe: env.sh sets pipefail, and grep -q
    # exiting on an early match SIGPIPEs the writer, which pipefail
    # turns into a false no-match.
    local i
    for i in $(seq 1 20); do
        adb_e shell dumpsys notification --noredact \
            > "$E2E_OUT/notifications.txt" 2>/dev/null || true
        if grep -q "$1" "$E2E_OUT/notifications.txt"; then
            return 0
        fi
        sleep 1
    done
    return 1
}

ai_start_backend
adb_e shell am force-stop "$PKG"
AI_SEED "$(ai_seed_items "$RUN_ID")"
AI_LAUNCH
e2e_wait_text "Draft for Dana" 20
adb_e shell pm grant "$PKG" android.permission.POST_NOTIFICATIONS 2>/dev/null || true

# Background the app: the pushes below must post while the app is
# not on screen. Poll until focus has actually left the package.
adb_e shell input keyevent 3
for _ in $(seq 1 20); do
    focus=$(adb_e shell dumpsys window windows 2>/dev/null \
        | grep -a "mCurrentFocus" | head -1 || true)
    case "$focus" in *"$PKG"*) sleep 1 ;; *) break ;; esac
done
sleep 1

# --- a created push posts a notification carrying the item title -------------
adb_e shell am broadcast -p "$PKG" -a com.connor.agentinbox.PUSH_TEST \
    --es item_id "$ITEM_ID" --es title "'$TITLE'" --es kind Draft \
    --es event created >/dev/null
if ! wait_notification_text "$TITLE"; then
    fail "the created push produced no notification with the item title"
fi

# --- an updated push re-posts it with the updated heading --------------------
adb_e shell am broadcast -p "$PKG" -a com.connor.agentinbox.PUSH_TEST \
    --es item_id "$ITEM_ID" --es title "'$TITLE'" --es kind Draft \
    --es event updated >/dev/null
if ! wait_notification_text "Agent Inbox: updated"; then
    fail "the updated push produced no updated notification"
fi
e2e_screenshot 01-push-shade-ready

# --- tapping the notification opens the item's detail screen -----------------
adb_e shell cmd statusbar expand-notifications >/dev/null 2>&1
sleep 2
e2e_screenshot 02-push-shade
e2e_tap_text "Agent Inbox: updated"
e2e_wait_text "Copy text" 20
e2e_assert_text "Mark actioned"
if e2e_text_on_screen "Onboarding document $RUN_ID"; then
    fail "list item visible: notification tap opened the list, not the detail"
fi
adb_e shell cmd statusbar collapse >/dev/null 2>&1 || true
e2e_screenshot 03-push-detail
e2e_assert_status_bar_legible "$E2E_OUT/03-push-detail.png" push detail

echo "e2e: PASS, push notifications (created and updated pushes post a notification; tap opens the item detail)"
