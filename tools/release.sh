#!/usr/bin/env bash
# Builds a release of both apps, encrypts them for the in-app updater and writes the update feed.
#
#   tools/release.sh "Short patch note shown in the app"
#
# Needs (never commit any of these):
#   RELEASE_KEYSTORE=path/to/caltrack-release.jks   RELEASE_PASS_FILE=path/to/password.txt
#   SYNC_KEY_FILE=... or CALTRACK_SYNC_KEY=...      UPDATE_KEY_FILE=... or CALTRACK_UPDATE_KEY=...
# Bump android:versionCode / versionName in app/src/main/AndroidManifest.xml first.
#
# Output: docs/CalTrack-<Name>-<version>.ctu (encrypted), docs/version.json and ./version.json (GitHub Pages serves the
# repo root, so the root feed points into docs/). The plain APKs stay in build/release/ and must never be published:
# they contain the sync key. Share them privately for first installs only.
set -euo pipefail
cd "$(dirname "$0")/.."
NOTES="${1:?usage: tools/release.sh \"patch note\"}"
[ -n "${RELEASE_KEYSTORE:-}" ] && [ -f "$RELEASE_KEYSTORE" ] || { echo "RELEASE_KEYSTORE missing" >&2; exit 1; }
[ -n "${RELEASE_PASS_FILE:-}" ] && [ -f "$RELEASE_PASS_FILE" ] || { echo "RELEASE_PASS_FILE missing" >&2; exit 1; }
[ -n "${SYNC_KEY_FILE:-}${CALTRACK_SYNC_KEY:-}" ] || { echo "sync key missing: a release must use the real one" >&2; exit 1; }
[ -n "${UPDATE_KEY_FILE:-}${CALTRACK_UPDATE_KEY:-}" ] || { echo "update key missing: a release must use the real one" >&2; exit 1; }

VC=$(grep -o 'android:versionCode="[0-9]*"' app/src/main/AndroidManifest.xml | grep -o '[0-9][0-9]*')
VN=$(grep -o 'android:versionName="[^"]*"' app/src/main/AndroidManifest.xml | sed 's/.*="//; s/"$//')
OLD=$(python3 -c 'import json;print(json.load(open("docs/version.json"))["v2"]["raiyan"]["versionCode"])' 2>/dev/null || echo 0)
[ "$VC" -gt "$OLD" ] || { echo "versionCode $VC is not higher than the published $OLD: bump it in the manifest" >&2; exit 1; }

BUILD_DIR=build/release ./build.sh
find docs -maxdepth 1 -name 'CalTrack-*.ctu' -exec git rm -q --ignore-unmatch {} + 2>/dev/null || true
find docs -maxdepth 1 -name 'CalTrack-*.ctu' -delete
MR=$(python3 tools/encrypt-update.py build/release/CalTrack-Raiyan.apk "docs/CalTrack-Raiyan-$VN.ctu" com.raiyan.caltrack.raiyan)
MA=$(python3 tools/encrypt-update.py build/release/CalTrack-Afra.apk "docs/CalTrack-Afra-$VN.ctu" com.raiyan.caltrack.afra)
python3 - "$VC" "$VN" "$NOTES" "$MR" "$MA" <<'PY'
import json, sys
vc, vn, notes, mr, ma = int(sys.argv[1]), sys.argv[2], sys.argv[3], json.loads(sys.argv[4]), json.loads(sys.argv[5])
feed = json.load(open("docs/version.json"))
def e(m, f): return {"versionCode": vc, "versionName": vn, "file": f, "sha256": m["sha256"], "apkSha256": m["apkSha256"], "size": m["size"], "notes": notes}
feed["v2"] = {"raiyan": e(mr, f"CalTrack-Raiyan-{vn}.ctu"), "afra": e(ma, f"CalTrack-Afra-{vn}.ctu")}
json.dump(feed, open("docs/version.json", "w"), indent=2)
root = json.loads(json.dumps(feed))
for k in ("raiyan", "afra"):
    root["v2"][k]["file"] = "docs/" + root["v2"][k]["file"]
    if "apk" in root.get(k, {}): root[k]["apk"] = "docs/" + root[k]["apk"]
json.dump(root, open("version.json", "w"), indent=2)
print(f"feed: {vn} ({vc})")
PY
echo "Release $VN built. Encrypted files and both version.json files are ready to commit."
echo "Plain APKs (private, for first installs only): build/release/CalTrack-Raiyan.apk build/release/CalTrack-Afra.apk"
