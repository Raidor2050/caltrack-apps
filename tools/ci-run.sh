#!/usr/bin/env bash
# Copies this source tree onto branch ci-tests of Raidor2050/caltrack-apps, pushes, waits for the
# "Emulator tests" workflow, downloads its artifacts and prints a summary.  Never touches main.
#   tools/ci-run.sh ["commit message"]
set -euo pipefail
SRC="$(cd "$(dirname "$0")/.." && pwd)"
REPO_URL=https://github.com/Raidor2050/caltrack-apps; REPO=Raidor2050/caltrack-apps
CI=${CI_REPO_DIR:-/tmp/ci-repo}; BR=ci-tests
MSG="${1:-CI: test run of current source}"
retry() { for i in 1 2 3 4 5; do "$@" && return 0; [ $i = 5 ] && return 1; echo "retry $i: $*"; sleep $((2 ** i)); done; }

[ -d "$CI/.git" ] || retry git clone -q "$REPO_URL" "$CI"
cd "$CI"; retry git fetch -q origin
if git ls-remote --exit-code --heads origin $BR >/dev/null 2>&1; then git checkout -q -B $BR origin/$BR; else git checkout -q -B $BR origin/main; fi
[ "$(git rev-parse --abbrev-ref HEAD)" = "$BR" ] || { echo "not on $BR"; exit 1; }

# app/ mirrors the source exactly; everything else is added/updated (keeps the repo's docs/*.apk, README, build.yml)
EXC=(--exclude=./build --exclude='*.jks' --exclude='*.keystore' --exclude=sync-key.txt --exclude=local.properties --exclude=signing --exclude=.git)
rm -rf "$CI/app"
(cd "$SRC" && tar cf - "${EXC[@]}" .) | (cd "$CI" && tar xf -)
# belt and braces: never commit secrets
find "$CI" -path "$CI/.git" -prune -o \( -name '*.jks' -o -name '*.keystore' -o -name 'sync-key.txt' \) -print -exec rm -f {} +
git add -A
if git diff --cached --quiet; then echo "nothing changed; re-running workflow"; NEW=0; else
  git -c user.name="CalTrack CI" -c user.email="ci@caltrack.invalid" commit -q -m "$MSG

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"; NEW=1; fi
SHA=$(git rev-parse HEAD)
retry git push -q -u origin $BR
[ $NEW = 1 ] || gh workflow run emulator.yml -R $REPO --ref $BR
echo "pushed $SHA; waiting for the run"
RUN=""
for i in $(seq 1 20); do
  RUN=$(gh api "repos/$REPO/actions/runs?branch=$BR&per_page=10" --jq "[.workflow_runs[] | select(.head_sha==\"$SHA\" and .name==\"Emulator tests\")][0].id // empty")
  [ -n "$RUN" ] && break; sleep 15
done
[ -n "$RUN" ] || { echo "no run found"; exit 1; }
echo "run: https://github.com/$REPO/actions/runs/$RUN"
while :; do
  ST=$(gh api "repos/$REPO/actions/runs/$RUN" --jq '.status + " " + (.conclusion // "")')
  echo "$(date +%H:%M) $ST"; [[ $ST == completed* ]] && break; sleep 60
done
OUTD=${OUTD:-/tmp/ci-artifacts/$RUN}; mkdir -p "$OUTD"
gh api "repos/$REPO/actions/runs/$RUN/jobs" --jq '.jobs[] | "\(.name): \(.conclusion)  (job \(.id))"' | tee "$OUTD/jobs.txt"
for id in $(gh api "repos/$REPO/actions/runs/$RUN/jobs" --jq '.jobs[].id'); do gh api "repos/$REPO/actions/jobs/$id/logs" > "$OUTD/job-$id.log" 2>/dev/null || true; done
gh run download "$RUN" -R $REPO -D "$OUTD" 2>/dev/null || echo "(artifact download not reachable; using branch ci-results)"
if (cd "$CI" && retry git fetch -q origin ci-results 2>/dev/null); then
  (cd "$CI" && git archive FETCH_HEAD "$RUN" 2>/dev/null | tar xf - -C "$OUTD" 2>/dev/null) && echo "results: $OUTD/$RUN"; fi
echo "== artifacts in $OUTD"; ls "$OUTD"
for c in "$OUTD"/*/crashes.txt "$OUTD"/*/*/crashes.txt; do [ -s "$c" ] && { echo "== $c"; head -60 "$c"; }; done
grep -h "FAIL:" "$OUTD"/job-*.log 2>/dev/null | sed 's/^.*FAIL:/FAIL:/' | sort -u || true
