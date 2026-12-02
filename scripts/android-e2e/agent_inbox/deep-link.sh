#!/usr/bin/env bash
# agent_inbox deep link: opening agentinbox://item/<id> (the click URL
# on the fallback ntfy notification, and the same MainActivity item
# routing the app notification's PendingIntent uses via EXTRA_ITEM_ID)
# lands directly on that item's detail screen, not the list.
. "$(dirname "${BASH_SOURCE[0]}")/../lib.sh"
. "$(dirname "${BASH_SOURCE[0]}")/env.sh"

PKG="${E2E_PKG:?}"
RUN_ID=$(date +%s)
ITEM_ID="item-dana-$RUN_ID"

fail() { echo "e2e: FAIL - $*" >&2; exit 1; }

ai_start_backend
adb_e shell am force-stop "$PKG"
AI_SEED "$(ai_seed_items "$RUN_ID")"

# Cold start straight into the deep link: no list interaction at all.
adb_e shell am start -a android.intent.action.VIEW -d "agentinbox://item/$ITEM_ID" "$PKG/.MainActivity" >/dev/null
e2e_wait_text "Draft for Dana" 20
e2e_assert_text "Copy text"
e2e_assert_text "Mark actioned"
if e2e_text_on_screen "Onboarding document $RUN_ID"; then
    fail "list item visible: deep link opened the list, not the detail"
fi
e2e_screenshot 01-deep-link-detail
e2e_assert_status_bar_legible "$E2E_OUT/01-deep-link-detail.png" deep-link detail

echo "e2e: PASS, deep link (agentinbox://item/<id> opens the detail screen)"
