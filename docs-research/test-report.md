# CalTrack test report

_Updated 24 Dec 2026._

## 1. The 1.2.1 crash: "the app keeps crashing after trying to pair with a code"

I reproduced it on an API 34 emulator in GitHub Actions with the published APKs (`docs/CalTrack-*.apk`). The run was
https://github.com/Raidor2050/caltrack-apps/actions/runs/51583983609 (job `repro-121`).
The steps were: Raiyan's app → Profiles → **Create a pairing code**.

```
FATAL EXCEPTION: main
Process: com.raiyan.caltrack.raiyan
java.lang.SecurityException: android.permission.ACCESS_NETWORK_STATE required for jobs with a connectivity constraint
    at android.app.job.IJobScheduler$Stub$Proxy.schedule(IJobScheduler.java:438)
    at android.app.JobSchedulerImpl.schedule(JobSchedulerImpl.java:87)
    at com.raiyan.caltrack.engine.Sync.schedule(Sync.kt:84)
    at com.raiyan.caltrack.engine.Sync.pair(Sync.kt:58)
    at com.raiyan.caltrack.screens.ProfileScreen$syncCard$render$1.invoke(ProfileScreen.kt:124)
    ...
```

Every launch after that crashed too, because the code was already saved and `MainActivity.onCreate` calls `Sync.schedule`:

```
java.lang.RuntimeException: Unable to start activity ComponentInfo{com.raiyan.caltrack.raiyan/com.raiyan.caltrack.MainActivity}:
  java.lang.SecurityException: android.permission.ACCESS_NETWORK_STATE required for jobs with a connectivity constraint
    at com.raiyan.caltrack.engine.Sync.schedule(Sync.kt:84)
    at com.raiyan.caltrack.MainActivity.onCreate(MainActivity.kt:31)
Caused by: android.os.RemoteException: Remote stack trace:
    at com.android.server.job.JobSchedulerService$JobSchedulerStub.enforceValidJobRequest(JobSchedulerService.java:4308)
```

**Cause.** 1.2.1 targets API 34. From Android 14, a job with `setRequiredNetworkType(...)` needs the
`ACCESS_NETWORK_STATE` permission. The 1.2.1 manifest didn't declare it. Tapping Join with a typed code goes through
the same `Sync.pair → schedule` path.

**Fix.** The current source has both parts of the fix:
- The manifest now declares `ACCESS_NETWORK_STATE`.
- `Sync.schedule` is wrapped in try/catch, so a refused job can no longer take the app down.

On the new build, the same emulator run created no crash (section 3).

## 1b. New build: main-thread hang (ANR), found by the emulator run

Run https://github.com/Raidor2050/caltrack-apps/actions/runs/51589892115 (job `full`) tested the current source. Both apps showed
"isn't responding" during setup and under monkey. There were no FATAL EXCEPTIONs. The main-thread stacks, taken with SIGQUIT, show:

```
"main" Native
  at java.util.regex.Pattern.compile(Pattern.java:921)
  at kotlin.text.Regex.<init>(Regex.kt:88)
  at com.raiyan.caltrack.engine.Diet.tokens(Planner.kt:37)
  at com.raiyan.caltrack.engine.Diet.mentions(Planner.kt:44)
  at com.raiyan.caltrack.engine.Diet.dislikeHits(Planner.kt:102)
  at com.raiyan.caltrack.engine.Diet.fitsFood(Planner.kt:119)
  at com.raiyan.caltrack.engine.Coach.pickFor$main(Coach.kt:247)
  at com.raiyan.caltrack.engine.Coach.suggestions(Coach.kt:37)
  at com.raiyan.caltrack.screens.TodayScreen$build$17.invoke(TodayScreen.kt:200)
  at com.raiyan.caltrack.screens.CommonKt$bindStore$1.onViewAttachedToWindow(Common.kt:51)
```
(Afra's app showed the same frames, under `Planner.generateWeek` ← `PlanScreen.kt:61`.)

**Cause.** `Diet.tokens` builds a new `Regex("[^\\p{L}\\p{N}]+")` on every call. On Android every compile is a native ICU
compile, and the logcat is full of "NativeAlloc concurrent copying GC". `mentions()` tokenizes the text and each word on every call. That runs once per
food or recipe × each dislike, on the main thread, from:
- `Coach.suggestions`: Today's render, and the widget refresh in `Store.writeWidget` for both people on every flush
- `Planner.generateWeek`: the Plan button

On the JVM these take 38 ms and 180 ms. On the device they block the main thread for several seconds, and longer when
several Store changes come in a row (sync apply, nudges).

**Fix** (in `engine/Planner.kt`, `Diet`):
```kotlin
private val NON_WORD = Regex("[^\\p{L}\\p{N}]+")
private val tokCache = java.util.concurrent.ConcurrentHashMap<String, List<String>>()
fun tokens(text: String): List<String> = tokCache.getOrPut(text) {
    text.lowercase().split(NON_WORD).filter { it.isNotEmpty() }
}.also { if (tokCache.size > 5000) tokCache.clear() }
```
Also recommended:
- run `Planner.generateWeek` off the main thread in PlanScreen
- coalesce `bindStore` refreshes, for example by posting one refresh per frame instead of re-rendering synchronously on every `Store.changed()`

The 1.2.1 code has the same `tokens()`, but there it ran less often.

## 2. JVM unit tests: `tools/test.sh`

`tools/test.sh [raiyan|afra]` compiles `engine/` and `data/` with the generated `Flavor`, `BuildSecrets` (a fixed test key) and `R`. It also compiles `app/src/test/kotlin`.
- It compiles with kotlinc against the API-34 `android.jar`. That jar is built from Robolectric's android-all, so `org.json`, `javax.crypto` and the rest are real implementations.
- It runs the tests with JUnit 4.13.2, which it downloads from Maven Central.
- Health conditions, fasting and cheat days are set only inside the test code.

| Class | Tests | Covers |
|---|---|---|
| PlannerTest | 9 | Every meal planned; most slots are "core" (4 seeds); no repeat within 3 days; okra/bhindi/dherosh dislike honoured (synthetic recipes + whole week); no unswapped dairy for a "lactose" person; no breakfast slot for someone fasting 12–20 (meal shares still sum to 1); a shared Friday cheat day gives exactly one cook-off dinner; swap; determinism |
| StoreTest | 4 | Save→load round trip, byte-identical on re-save; loading a 1.2.1-shaped file (old fields only); garbage fields; partner merge leaves own data alone, and a second snapshot replaces the first rather than duplicating it |
| GoalsFastingTest | 7 | Cheat day shrinks the calorie goal target ("1 cheat day off (target 4)") and a cheat-day feast isn't counted; water goal ignores cheat days; all-week cheat days don't divide by zero; Fasting.status/progress (incl. a window over midnight); CookOffs.winner/scoreboard (ties, cleared ratings); Cheat helpers |
| SyncCodecTest | 9 | Key derivation (stable, whitespace-tolerant, distinct topics); seal/open round trip; wrong key, wrong AAD, truncated, tampered and junk input all give null without throwing; gzip bomb capped; chunk + shuffled reassembly, newest group first, incomplete groups dropped; 300 random garbage inputs through parse/assemble/open/decode; a full Afra→relay→Raiyan merge (own profile, log, water, goals, cook-off dish and rating untouched; injected "raiyan" entries, a future entry and absurd water dropped); older snapshots keep known fields; out-of-range profile values clamped |
| NudgesRemindersTest | 11 | Limiter per-kind cooldown, clock skew, daily cap and reset at midnight; nudge JSON, the decode rules (not for me, too old, from the future, unknown kind) and the envelope; the store keeps only the newest 60; suggestions (missed meal, low water, stale data, fasting); quiet hours; nextTimes (order, quiet hours, meal/move/water, 20-minute spacing, disabled); logged meals, water or a workout drop today's reminders only; meal reminders stay inside the eating window (incl. over midnight); waterMinutes for every setting; a phrase for every reminder kind |

**Result: 40/40 pass for both flavors**, locally and in CI (job `full`, step "JVM tests").

Robolectric (activity-level tests) was tried. It needs `androidx.test:monitor` from Google's Maven, which this
environment can't reach (dl.google.com is blocked). It was dropped in favour of the emulator run, which drives the real activity.

## 3. Emulator CI: `.github/workflows/emulator.yml`

The workflow runs on a push to `ci-tests` or on workflow_dispatch. It has two jobs, each on an API 34 google_apis x86_64 emulator with KVM:
- **repro-121** installs the published 1.2.1 APKs and runs `tools/emulator-test.sh repro121`. The script does setup in both apps, then Raiyan → Profiles → Create a pairing code, reads the code from the screen and has Afra type it and Join. It then reopens both apps twice and collects the crash traces.
- **full** sets up the toolchain, runs the JVM tests, then builds both APKs. The key comes from the `CALTRACK_SYNC_KEY` secret if set, otherwise build.sh's shared random key. It then runs `tools/emulator-test.sh full`:
  - install both apps and grant POST_NOTIFICATIONS
  - go through first-run setup by `uiautomator dump` and taps on text
  - visit every tab and the + sheet
  - Profiles → Sync now in both apps, twice; check each shows the partner's sync line ("Last synced …" / "Afra's data synced …")
  - Raiyan taps "I love you"; Afra's nudge job is forced (`cmd jobscheduler run`), and `dumpsys notification` must show Afra's notification
  - `monkey -p <pkg> --throttle 50 -s 42 3000` per app
  - the job fails on any `FATAL EXCEPTION` or `ANR in com.raiyan`

  The script waits for the freshly booted emulator's load to settle, so boot-time ANRs aren't blamed on the app.

Screenshots, UI dumps, notification dumps and logcat are uploaded as artifacts. They are also committed to the branch
`ci-results` under `<run id>/<job>/`, so `tools/ci-run.sh` can fetch them with plain git.

Runs:
- 51581511474: first try; the tap helpers needed fixing.
- 51583983609: the 1.2.1 crash was reproduced.
- 51589892115: the setup ANR (above) was diagnosed from the main-thread stacks.
- 51593341972 is the latest run on the current source. Result:
  - JVM tests 40/40 and both APKs build.
  - Setup finished in both apps, and every tab opened.
  - **Auto-sync works with no pairing.** Each app shows "Last synced … Up to date" for the other.
  - **The nudge works.** Raiyan's "I love you" reached Afra's phone as the notification "Raiyan sent you ❤️ / I love you".
  - No FATAL EXCEPTION.
  - **The job still fails on ANRs under monkey.** Both are `Diet.tokens`: Raiyan's via `LogFlow.ranked`, the food search on "+"; Afra's via `Planner.generateWeek` ← the Plan screen button. The fix is in 1b.

### Re-running

`tools/ci-run.sh "message"` does the whole round:
- copies this tree onto branch `ci-tests` (never main), leaving out `build/`, key stores and `sync-key.txt`
- commits and pushes, with retries
- waits for the "Emulator tests" run and downloads its logs and results to `/tmp/ci-artifacts/<run>/`
- prints the job results, crash traces and FAIL lines

## 4. What can't be tested off a real phone

- Real-world sync between two phones on different networks, over a long time: relay retention of about 12 hours, phones offline for days, clock skew between phones. The emulator syncs both apps through the real ntfy.sh, but on one device.
- How each phone's battery and background limits treat jobs and alarms: Doze, App Standby buckets, vendor killers (Xiaomi, Samsung, Oppo). This decides whether hourly sync, the 15-minute nudge poll and inexact reminder alarms arrive on time. In CI, jobs are forced with `cmd jobscheduler run`.
- Notification look and feel: sound, vibration, heads-up, the lock screen, and the do-not-disturb interaction.
- Animation smoothness and jank on real GPUs, and how things feel to touch. The emulator runs with animations off, and `monkey` checks only for crashes.
- Camera / photo meal logging with a real camera, the home-screen widget on real launchers, and installing updates over an existing install signed with the release key.
- Upgrading in place from 1.2.1 with real user data on a phone. The JVM test loads a 1.2.1-shaped file; the CI installs fresh.
