#!/usr/bin/env bash
# Drives both CalTrack apps on a running emulator/device through adb + uiautomator.
#   tools/emulator-test.sh repro121   install the published 1.2.1 APKs (docs/) and reproduce the pairing crash
#   tools/emulator-test.sh update     UPDATE_BASE=https://.../ : 1.3 (b13/) updates itself to an encrypted 1.3.1
#   tools/emulator-test.sh full       install build/CalTrack-*.apk: setup, every tab, sync, nudge, monkey
# Writes screenshots, ui dumps and logcat to $OUT (default emu-out). In "full" mode exits 1 on a crash or ANR.
set -uo pipefail
MODE="${1:-full}"
OUT="${OUT:-emu-out}"; mkdir -p "$OUT"
PR=com.raiyan.caltrack.raiyan; PA=com.raiyan.caltrack.afra
if [ "$MODE" = repro121 ]; then APK_R=docs/CalTrack-Raiyan.apk; APK_A=docs/CalTrack-Afra.apk
else APK_R="${APK_R:-build/CalTrack-Raiyan.apk}"; APK_A="${APK_A:-build/CalTrack-Afra.apk}"; fi
FAILS=()
log() { echo "[$(date +%H:%M:%S)] $*"; }
fail() { log "FAIL: $*"; FAILS+=("$*"); }
shot() { adb exec-out screencap -p > "$OUT/$1.png" 2>/dev/null || true; }

# --- uiautomator helpers -------------------------------------------------------------------------
DUMP_ERR_SHOWN=0
dump() { # dump [name] -> $OUT/ui.xml (and a named copy)
  local err=""
  rm -f "$OUT/ui.xml"
  for _ in 1 2 3; do
    err=$(adb shell uiautomator dump /sdcard/ui.xml 2>&1)
    adb shell cat /sdcard/ui.xml > "$OUT/ui.xml" 2>/dev/null; adb shell rm -f /sdcard/ui.xml
    grep -q '<hierarchy' "$OUT/ui.xml" 2>/dev/null && break
    sleep 1
  done
  if ! grep -q '<hierarchy' "$OUT/ui.xml" 2>/dev/null; then
    [ $DUMP_ERR_SHOWN -lt 3 ] && { log "uiautomator dump failed: $err"; DUMP_ERR_SHOWN=$((DUMP_ERR_SHOWN + 1)); }
    echo '<hierarchy/>' > "$OUT/ui.xml"
  fi
  [ -n "${1:-}" ] && cp "$OUT/ui.xml" "$OUT/ui-$1.xml"; true
}
show() { log "screen ($1): $(screen_text | tr '\n' '|' | cut -c1-600)"; }
# find REGEX [ATTR-FILTER]: prints "x y" of the first node whose text or content-desc matches REGEX (case-insensitive)
find_node() {
  python3 - "$OUT/ui.xml" "$1" "${2:-}" <<'PY'
import sys, re, xml.etree.ElementTree as ET
path, pat, cls = sys.argv[1], re.compile(sys.argv[2], re.I), sys.argv[3]
try: root = ET.parse(path).getroot()
except Exception: sys.exit(1)
for n in root.iter('node'):
    if cls and n.get('class') != cls: continue
    t, d = n.get('text') or '', n.get('content-desc') or ''
    if pat.search(t) or pat.search(d):
        m = re.findall(r'\d+', n.get('bounds', ''))
        if len(m) == 4:
            x1, y1, x2, y2 = map(int, m)
            if x2 > x1 and y2 > y1: print((x1 + x2) // 2, (y1 + y2) // 2); sys.exit(0)
sys.exit(1)
PY
}
screen_text() { python3 -c "
import sys,xml.etree.ElementTree as ET
try:
  r=ET.parse(sys.argv[1]).getroot(); print('\n'.join(filter(None,[(n.get('text') or n.get('content-desc') or '') for n in r.iter('node')])))
except Exception: pass" "$OUT/ui.xml"; }
has() { dump; screen_text | grep -Eiq -- "$1"; }
# tap REGEX [scrolls]: tap the first match, scrolling up to N times to find it
tap() {
  local pat="$1" tries="${2:-6}" xy
  for ((i = 0; i <= tries; i++)); do
    dump
    if xy=$(find_node "$pat"); then adb shell input tap $xy; sleep 1.2; return 0; fi
    swipe_up; sleep 0.8
  done
  log "no element matching /$pat/"; show "$pat"; screen_text | grep -q "isn't responding" && anr_dump "notfound"; return 1
}
SW=1080; SH=1920
screen_size() { local s; s=$(adb shell wm size 2>/dev/null | grep -oE '[0-9]+x[0-9]+' | tail -1); [ -n "$s" ] && { SW=${s%x*}; SH=${s#*x}; }; log "screen ${SW}x${SH}"; }
swipe_up() { adb shell input swipe $((SW / 2)) $((SH * 72 / 100)) $((SW / 2)) $((SH * 30 / 100)) 400; sleep 0.6; }
scroll_top() { for _ in 1 2 3 4; do adb shell input swipe $((SW / 2)) $((SH * 25 / 100)) $((SW / 2)) $((SH * 80 / 100)) 250; done; sleep 0.5; }
allow_dialogs() { for _ in 1 2; do dump; xy=$(find_node '^(Allow|ALLOW|While using the app)$') && { adb shell input tap $xy; sleep 1; }; done; true; }
launch() { adb shell am force-stop "$1"; adb shell am start -W -n "$1/com.raiyan.caltrack.MainActivity" >/dev/null 2>&1 || adb shell monkey -p "$1" -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1; sleep 4; allow_dialogs; }
alive() { adb shell pidof "$1" >/dev/null 2>&1; }

# Java stacks of both apps (SIGQUIT -> /data/anr), main thread printed to the log. Needs a rootable image (google_apis).
ANR_DUMPS=0
anr_dump() {
  [ $ANR_DUMPS -ge 4 ] && return 0; ANR_DUMPS=$((ANR_DUMPS + 1))
  for p in $PR $PA; do pid=$(adb shell pidof "$p" 2>/dev/null | tr -d '\r'); [ -n "$pid" ] && adb shell kill -3 $pid 2>/dev/null; done
  sleep 4
  adb shell 'cat /data/anr/* 2>/dev/null' > "$OUT/anr-$1.txt" 2>/dev/null
  log "stack dump ($1): $(wc -l < "$OUT/anr-$1.txt") lines"
  python3 - "$OUT/anr-$1.txt" <<'PY'
import sys, re
txt = open(sys.argv[1], errors='replace').read()
for block in re.split(r'(?=----- pid \d+ at )', txt):
    m = re.search(r'Cmd line: (com\.raiyan\.\S+)', block)
    if not m: continue
    t = re.search(r'\n"main".*?(?=\n\n)', block, re.S)
    print("=== main thread of", m.group(1)); print((t.group(0) if t else "(no main thread)")[:6000])
PY
}
crash_count() { adb logcat -d 2>/dev/null | grep -cE "FATAL EXCEPTION|ANR in com\.raiyan" || true; }
save_logcat() { adb logcat -d -v threadtime > "$OUT/logcat-$1.txt" 2>/dev/null || true; }
extract_crashes() { # prints every crash block (FATAL EXCEPTION .. end of AndroidRuntime lines)
  adb logcat -d -v brief AndroidRuntime:E ActivityManager:E '*:S' 2>/dev/null | grep -E -A60 "FATAL EXCEPTION|ANR in com\.raiyan" | grep -E "AndroidRuntime|ANR|ActivityManager" | head -200
}

# first run: tap through onboarding (Next ... Start), answering system dialogs; stop when the tab bar shows
onboard() {
  local pkg="$1" who="$2"
  for step in $(seq 1 12); do
    allow_dialogs
    dump "onboard-$who-$step"; show "$who setup $step"
    if screen_text | grep -q "isn't responding"; then fail "$who: ANR dialog during setup"; anr_dump "$who-setup"; xy=$(find_node '^Wait$') && adb shell input tap $xy; sleep 3; continue; fi
    if find_node '^Today$' >/dev/null && ! find_node '^(Next|Start|Continue|Get started|Let.s go|Done|Skip)$' >/dev/null; then log "$who: setup done"; return 0; fi
    local xy
    if xy=$(find_node '^(Start|Get started|Let.s go|Done|Finish)$'); then adb shell input tap $xy
    elif xy=$(find_node '^(Next|Continue)$'); then adb shell input tap $xy
    elif xy=$(find_node '^Skip$'); then adb shell input tap $xy
    else swipe_up; fi
    sleep 1.5
    alive "$pkg" || { fail "$who died during setup"; return 1; }
  done
  shot "onboard-$who-stuck"; log "$who: could not confirm setup finished"; return 1
}
open_profiles() { scroll_top; tap '^Profiles( and settings)?$|Profiles & settings|^Settings$' 2 || tap 'Profile' 2; sleep 1; }

install_both() {
  adb uninstall "$PR" >/dev/null 2>&1; adb uninstall "$PA" >/dev/null 2>&1
  adb install -r -g "$APK_R" && adb install -r -g "$APK_A" || { fail "install failed"; return 1; }
  for p in $PR $PA; do adb shell pm grant "$p" android.permission.POST_NOTIFICATIONS 2>/dev/null || true; done
}

adb wait-for-device
until [ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = 1 ]; do sleep 2; done
# let the freshly booted emulator settle (Play services etc.) so boot-time ANRs aren't blamed on the app
for i in $(seq 1 24); do L=$(adb shell cat /proc/loadavg | cut -d' ' -f1); log "load $L"; awk "BEGIN{exit !($L < 4)}" && break; sleep 10; done
adb root >/dev/null 2>&1; sleep 3; adb wait-for-device; screen_size
adb shell input keyevent 3; sleep 2; adb logcat -c
adb shell settings put global window_animation_scale 0; adb shell settings put global transition_animation_scale 0; adb shell settings put global animator_duration_scale 0
adb shell input keyevent 82 || true

# ---------------- update: 1.3 updates itself to an encrypted 1.3.1 (and refuses a tampered file) ----------------
if [ "$MODE" = update ]; then
  : "${UPDATE_BASE:?set UPDATE_BASE to the https folder holding good/ and bad/}"
  APK13="${APK13:-b13/CalTrack-Raiyan.apk}"
  screen_size
  adb uninstall $PR >/dev/null 2>&1 || true
  adb install -r "$APK13" >/dev/null 2>&1 && log "installed 1.3" || fail "couldn't install 1.3"
  adb shell pm grant $PR android.permission.POST_NOTIFICATIONS >/dev/null 2>&1 || true
  adb shell appops set $PR REQUEST_INSTALL_PACKAGES allow >/dev/null 2>&1 || true
  adb logcat -c
  launch $PR; onboard $PR raiyan || true
  log "installed: $(adb shell dumpsys package $PR | grep -m1 versionName | tr -d ' \r')"
  try_update() { # try_update URL -> leaves the screen after "Download and install"
    launch $PR
    for _ in 1 2 3; do dump; xy=$(find_node '^(Close sheet|Not now|Maybe later|Later)$') || break; adb shell input tap $xy; sleep 1.5; done
    open_profiles; has 'App updates|Update address|Profiles' || { sleep 1; open_profiles; }
    for _ in $(seq 1 40); do has "Check for updates" && break; swipe_up; done
    has 'Check for updates' || { fail "no 'Check for updates' button"; return 1; }
    swipe_up; dump
    xy=$(find_node 'Leave empty for the CalTrack|raw\.githubusercontent|^https://' android.widget.EditText) || xy=$(find_node '^' android.widget.EditText | tail -1)
    [ -n "$xy" ] || { fail "no update address field"; return 1; }
    adb shell input tap $xy; sleep 0.5; adb shell input keyevent KEYCODE_MOVE_END
    adb shell input keyevent $(printf '67 %.0s' $(seq 1 160)); adb shell input text "$1"; adb shell input keyevent 111; sleep 0.5
    tap '^Check for updates$' 4 || { fail "couldn't tap Check for updates"; return 1; }
    sleep 6; show "after check"
    has 'Version 9\.9\.9 is ready' || { fail "the test update wasn't offered from $1"; return 1; }
    tap 'Download and install' 4 || { fail "no Download and install"; return 1; }
    sleep 12
  }
  # 1) tampered file: refused, app still alive, still 1.3
  try_update "${UPDATE_BASE}bad/" && { show "after tampered"; has "couldn.t be checked|couldn.t be unlocked|damaged" && log "tampered update refused" || fail "tampered update: no refusal message"; }
  alive $PR || fail "app died on the tampered update"
  adb shell dumpsys package $PR | grep -q "versionName=9.9.9" && fail "version changed after the tampered update"
  shot update-tampered
  # 2) genuine encrypted 1.3.1: Android's confirm dialog, then installed with data kept
  if try_update "${UPDATE_BASE}good/"; then
    for _ in 1 2 3 4 5 6; do dump; xy=$(find_node '^(Update|UPDATE|Install|INSTALL)$') && { shot update-confirm; adb shell input tap $xy; log "confirmed Android's install dialog"; break; }; sleep 2; done
    sleep 20
  fi
  V=$(adb shell dumpsys package $PR | grep -m1 versionName | tr -d ' \r'); log "after update: $V"
  [ "$V" = "versionName=9.9.9" ] && log "updated to the encrypted test version" || fail "not updated to the test version ($V)"
  launch $PR; sleep 2; show "after update"; shot update-after
  has 'Raiyan' && log "data kept (Raiyan's profile still there)" || fail "profile missing after the update"
  save_logcat update
  extract_crashes "$OUT/logcat-update.txt" > "$OUT/crashes.txt" 2>/dev/null || true
  grep -q "FATAL EXCEPTION" "$OUT/crashes.txt" 2>/dev/null && fail "crash during the update test"
  { echo "## Encrypted update test"; for f in "${FAILS[@]:-}"; do [ -n "$f" ] && echo "- FAIL: $f"; done; [ ${#FAILS[@]} -eq 0 ] && echo "- all checks passed"; } >> "${GITHUB_STEP_SUMMARY:-/dev/null}"
  [ ${#FAILS[@]} -eq 0 ] && { log "UPDATE TEST PASSED"; exit 0; } || { log "UPDATE TEST FAILED: ${#FAILS[@]}"; exit 1; }
fi

log "mode=$MODE  apks: $APK_R $APK_A"
install_both || exit 1

if [ "$MODE" = repro121 ]; then
  # ---------------- reproduce: "the app keeps crashing after trying to pair with a code" ----------------
  launch $PR; onboard $PR raiyan; shot r1-today
  open_profiles; shot r2-profiles
  tap 'Create a pairing code' 8 || fail "no 'Create a pairing code' button"
  sleep 3; dump r3-code; shot r3-code
  CODE=$(grep -oE '[A-HJ-NP-Z2-9]{4}-[A-HJ-NP-Z2-9]{4}-[A-HJ-NP-Z2-9]{4}-[A-HJ-NP-Z2-9]{4}' "$OUT/ui.xml" | head -1)
  log "pairing code on Raiyan's screen: ${CODE:-<none>}"; echo "${CODE:-}" > "$OUT/code.txt"
  alive $PR || log "Raiyan's app died after 'Create a pairing code'"
  [ -n "$CODE" ] || { CODE=ABCD-EFGH-JKMN-PQRS; log "no code on screen (app crashed?): Afra joins with $CODE instead"; }
  launch $PA; onboard $PA afra; open_profiles; shot a1-profiles
  for i in 1 2 3 4 5 6; do dump; xy=$(find_node "code" android.widget.EditText) && break; xy=$(find_node "^" android.widget.EditText | tail -1) && [ -n "$xy" ] && has "Pair with this code" && break; xy=""; swipe_up; sleep 0.8; done
  if [ -n "${xy:-}" ] && [ -n "$CODE" ]; then adb shell input tap $xy; sleep 0.5; adb shell input text "$CODE"; adb shell input keyevent 111; sleep 0.8
    tap 'Pair with this code|^Join$' 3 || fail "no Join button"
  else fail "couldn't find the code field or the code"; fi
  sleep 25; shot a2-after-join; alive $PA || log "Afra app is no longer running after Join"
  for round in 1 2; do
    log "reopen round $round"
    launch $PR; sleep 15; shot "reopen$round-raiyan"; alive $PR || log "Raiyan app died after reopen"
    open_profiles; tap 'Sync now' 3 && sleep 20; shot "reopen$round-raiyan-sync"
    launch $PA; sleep 15; shot "reopen$round-afra"; alive $PA || log "Afra app died after reopen"
    open_profiles; tap 'Sync now' 3 && sleep 20; shot "reopen$round-afra-sync"
  done
  save_logcat repro121; extract_crashes > "$OUT/crashes.txt"
  N=$(grep -c "FATAL EXCEPTION" "$OUT/crashes.txt" || true)
  log "crashes captured: $N"; cat "$OUT/crashes.txt"
  { echo "## 1.2.1 pairing repro: $N FATAL EXCEPTION(s)"; echo '```'; head -80 "$OUT/crashes.txt"; echo '```'; } >> "${GITHUB_STEP_SUMMARY:-/dev/null}"
  exit 0
fi

# ---------------- full run on the freshly built APKs ----------------
for pair in "$PR:raiyan" "$PA:afra"; do
  pkg=${pair%%:*}; who=${pair##*:}
  launch "$pkg"; onboard "$pkg" "$who" || true; shot "$who-01-today"
  for t in Plan Insights Move Today; do
    if tap "^$t\$" 0; then sleep 1.5; shot "$who-tab-$t"; else fail "$who: tab $t not found"; fi
    alive "$pkg" || { fail "$who died on tab $t"; launch "$pkg"; }
  done
  dump; xy=$(find_node '^(Add|Log)$') && { adb shell input tap $xy; sleep 1.5; shot "$who-add"; adb shell input keyevent 4; sleep 1; }
  open_profiles; shot "$who-profiles"
  tap 'Sync now' 8 || fail "$who: no 'Sync now' button"
  sleep 15; shot "$who-synced"
done
# second round so each app has read the other's freshly published snapshot
for pair in "$PR:raiyan:Afra" "$PA:afra:Raiyan"; do
  IFS=: read -r pkg who partner <<<"$pair"
  launch "$pkg"; onboard "$pkg" "$who"; open_profiles; tap 'Sync now' 8; sleep 20
  scroll_top; ok=0
  for i in 1 2 3 4 5 6 7 8; do dump "$who-syncline-$i"
    if screen_text | grep -Eiq "Last synced|$partner.s data synced"; then ok=1; screen_text | grep -Ei "synced" | head -2; break; fi
    swipe_up; sleep 0.8; done
  shot "$who-syncline"
  [ $ok = 1 ] && log "$who shows $partner's sync line" || fail "$who: no sync line for $partner"
done
# nudge: Raiyan -> Afra "I love you" (Afra's app in the background; its nudge job is forced to run)
adb shell input keyevent 3
launch $PR; onboard $PR raiyan; scroll_top
if tap '^Send Afra I love you$|^❤️ +I love you$' 8; then sleep 3; shot raiyan-nudge-sent; show "after love"
else fail "raiyan: no 'I love you' button"; fi
adb shell input keyevent 3
got=0
for i in $(seq 1 12); do
  adb shell cmd jobscheduler run -f $PA 7102 >/dev/null 2>&1
  sleep 8
  adb shell dumpsys notification --noredact > "$OUT/notif-afra.txt" 2>/dev/null
  if grep -A60 "pkg=$PA" "$OUT/notif-afra.txt" | grep -Eiq "android.title=.*(Raiyan|sent you)|love you"; then got=1; break; fi
  [ $i = 6 ] && { launch $PA; sleep 5; adb shell input keyevent 3; }
done
grep -A60 "pkg=$PA" "$OUT/notif-afra.txt" | grep -E "android.(title|text)=" | head -4
[ $got = 1 ] && log "Afra got the nudge notification" || fail "Afra: no nudge notification within 2 minutes"
launch $PA; sleep 3; shot afra-after-nudge
# ---------------- performance: cold start (am start -W) and frame stats per tab (dumpsys gfxinfo) ----------------
PERF="$OUT/perf.txt"; : > "$PERF"
gfx() { # gfx PKG LABEL: appends janky % and percentiles since the last reset
  adb shell dumpsys gfxinfo "$1" > "$OUT/gfx-$2.txt" 2>/dev/null
  python3 - "$OUT/gfx-$2.txt" "$2" >> "$PERF" <<'PY'
import sys, re
t = open(sys.argv[1], errors='replace').read()
def g(p, d='?'):
    m = re.search(p, t); return m.group(1) if m else d
fr = g(r'Total frames rendered: (\d+)'); jk = g(r'Janky frames: \d+ \(([\d.]+)%\)')
p50 = g(r'50th percentile: (\d+)ms'); p90 = g(r'90th percentile: (\d+)ms'); p99 = g(r'99th percentile: (\d+)ms')
print("%-22s frames=%-5s janky=%s%%  p50=%sms p90=%sms p99=%sms" % (sys.argv[2], fr, jk, p50, p90, p99))
PY
}
for pair in "$PR:raiyan" "$PA:afra"; do
  pkg=${pair%%:*}; who=${pair##*:}
  T=""
  for i in 1 2 3; do
    adb shell am force-stop "$pkg"; sleep 1.5
    t=$(adb shell am start -W -n "$pkg/com.raiyan.caltrack.MainActivity" 2>/dev/null | tr -d '\r' | awk -F': ' '/TotalTime/{print $2}')
    T="$T ${t:-?}"; sleep 3
  done
  echo "$who cold start TotalTime (ms):$T" >> "$PERF"
  allow_dialogs; sleep 2
  for t in Today Plan Insights Move; do
    tap "^$t\$" 0 >/dev/null || { scroll_top; tap "^$t\$" 0 >/dev/null; } || true
    sleep 1.5
    # Plan: generate a week first (runs in the background) so there is something to scroll
    [ "$t" = Plan ] && { tap '^(Plan our week|Re-plan the week)$' 0 >/dev/null && sleep 5; scroll_top; }
    adb shell dumpsys gfxinfo "$pkg" reset >/dev/null 2>&1
    for _ in 1 2 3; do adb shell input swipe $((SW / 2)) $((SH * 75 / 100)) $((SW / 2)) $((SH * 25 / 100)) 300; sleep 0.7; done
    for _ in 1 2; do adb shell input swipe $((SW / 2)) $((SH * 25 / 100)) $((SW / 2)) $((SH * 75 / 100)) 300; sleep 0.7; done
    gfx "$pkg" "$who-$t"
    scroll_top
    alive "$pkg" || { fail "$who died while scrolling $t"; launch "$pkg"; }
  done
  # food search: open the + sheet, Search, type a query (ranking runs off the main thread)
  dump; if xy=$(find_node '^(Add|Log)$|Log a meal'); then
    adb shell input tap $xy; sleep 1.5; adb shell dumpsys gfxinfo "$pkg" reset >/dev/null 2>&1
    if tap '^Search$' 1 >/dev/null; then sleep 1.5; dump; xy=$(find_node "Search 250" android.widget.EditText) && { adb shell input tap $xy; sleep 0.5; adb shell input text "chicken"; sleep 2; }
      gfx "$pkg" "$who-search"; adb shell input keyevent 4; sleep 0.5; adb shell input keyevent 4; sleep 1; fi
  fi
done
adb logcat -d -s CalTrack:W 2>/dev/null | grep -E "slow refresh|main thread blocked" | sed 's/^.*CalTrack: //' | sort | uniq -c | sort -rn | head -20 > "$OUT/slow.txt"
{ echo "-- startup breakdown (last cold starts)"; adb logcat -d -s CalTrack:I 2>/dev/null | grep "startup:" | sed 's/^.*CalTrack: //' | tail -6
  echo "-- slow screen refreshes / watchdog (count, message)"; cat "$OUT/slow.txt"; } >> "$PERF"
log "performance:"; cat "$PERF"
{ echo "## Performance (CI emulator, swiftshader)"; echo '```'; cat "$PERF"; echo '```'; } >> "${GITHUB_STEP_SUMMARY:-/dev/null}"

# monkey
for p in $PR $PA; do
  adb shell monkey -p "$p" --throttle 50 -s 42 --pct-syskeys 0 --ignore-security-exceptions 3000 > "$OUT/monkey-$p.txt" 2>&1 || fail "monkey reported a problem in $p"
  grep -E "CRASH|ANR" "$OUT/monkey-$p.txt" | head -5
done
grep -qE "ANR in com\.raiyan" <(adb logcat -d 2>/dev/null) && anr_dump final
save_logcat full; extract_crashes > "$OUT/crashes.txt"
grep -qE "FATAL EXCEPTION|ANR in com\.raiyan" "$OUT/crashes.txt" && fail "crash/ANR in logcat (see crashes.txt)"
{ echo "## Emulator full run"; for f in "${FAILS[@]}"; do echo "- FAIL: $f"; done; [ ${#FAILS[@]} = 0 ] && echo "All checks passed";
  echo '```'; head -60 "$OUT/crashes.txt"; echo '```'; } >> "${GITHUB_STEP_SUMMARY:-/dev/null}"
log "failures: ${#FAILS[@]}"; printf ' - %s\n' "${FAILS[@]}"
[ ${#FAILS[@]} = 0 ]
