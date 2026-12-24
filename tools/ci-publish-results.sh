#!/usr/bin/env bash
# CI only: commits emu-out/ (screenshots, ui dumps, logcat) to branch ci-results under <run id>/<job name>,
# so results can be fetched with plain git where artifact downloads are not reachable.
set -uo pipefail
NAME="${1:-results}"; SRC="${2:-emu-out}"
[ -d "$SRC" ] || { echo "no $SRC"; exit 0; }
D=$(mktemp -d); URL="https://x-access-token:${GITHUB_TOKEN}@github.com/${GITHUB_REPOSITORY}.git"
if git clone -q --depth 1 --branch ci-results "$URL" "$D" 2>/dev/null; then :; else
  git init -q "$D"; git -C "$D" checkout -q --orphan ci-results; git -C "$D" remote add origin "$URL"; fi
mkdir -p "$D/$GITHUB_RUN_ID/$NAME"; cp -r "$SRC"/. "$D/$GITHUB_RUN_ID/$NAME/"
find "$D/$GITHUB_RUN_ID/$NAME" -name 'ui-onboard-*.xml' -delete
cd "$D"; git add -A
git -c user.name="CalTrack CI" -c user.email="ci@caltrack.invalid" commit -q -m "results $GITHUB_RUN_ID $NAME" || exit 0
for i in 1 2 3 4 5; do git push -q origin HEAD:ci-results && exit 0; git pull -q --rebase origin ci-results; sleep $((i * 3)); done
