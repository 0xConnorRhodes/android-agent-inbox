#!/usr/bin/env bash
# Agent Inbox launcher icon: home/app-drawer screenshots in
# folded and unfolded postures showing the three stacked sheets on slate.
. "$(dirname "${BASH_SOURCE[0]}")/../lib.sh"

# Safe-circle check: every glyph point must fit inside radius 31 of
# the 108-unit viewport center (54,54), and the stroke-inclusive
# radius inside the circle mask radius (36), so the launcher mask
# cannot clip the glyph.
python3 - "$(dirname "${BASH_SOURCE[0]}")/../../../app/src/main/res/drawable/ic_launcher_foreground.xml" <<'PYEOF'
import math, re, sys
t = open(sys.argv[1]).read()
sw = max(float(x) for x in re.findall(r'strokeWidth="([\d.]+)"', t))
worst = 0.0
for pd in re.findall(r'pathData="([^"]+)"', t):
    for x, y in re.findall(r'([\d.]+),([\d.]+)', pd):
        worst = max(worst, math.hypot(float(x) - 54, float(y) - 54))
print(f"icon glyph: max point radius {worst:.1f} (limit 31); stroke-inclusive {worst + sw/2:.1f} (circle mask radius 36)")
assert worst <= 31.0, "glyph points escape the radius-31 safe circle"
assert worst + sw / 2 <= 36.0, "glyph stroke escapes the circle mask"
PYEOF
adb_e shell wm size reset >/dev/null 2>&1 || true
adb_e shell wm density reset >/dev/null 2>&1 || true
adb_e shell input keyevent HOME; sleep 1
# Open the app drawer (swipe up) where the icon grid shows.
# Note: the just-installed app appears in the predicted-apps row
# at the top of the drawer before it joins the alphabetical list.
adb_e shell input swipe 540 1900 540 900 300; sleep 2
e2e_screenshot "agent-inbox-icon-drawer-folded"
# No status-bar legibility assert here: the Pixel launcher drawer hides
# the status icons itself (system surface, not the app).

adb_e shell wm size 2076x2152; adb_e shell wm density 480; sleep 2
adb_e shell input keyevent HOME; sleep 1
adb_e shell input swipe 1038 1800 1038 800 300; sleep 2
# Unfolded grid shows fewer rows; scroll the drawer until the
# Agent Inbox row is on screen.
for _ in 1 2 3; do
    e2e_dump | grep -q "Agent Inbox" && break
    adb_e shell input swipe 1038 1700 1038 700 300; sleep 1
done
e2e_screenshot "agent-inbox-icon-drawer-unfolded"
adb_e shell wm size reset; adb_e shell wm density reset
echo "icon scenario OK"
