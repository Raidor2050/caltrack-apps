# Shared dev log

A running log for everyone working on CalTrack (Raiyan, Afra, and the Claude sessions either of you uses). Add a short dated entry whenever you change something, decide something, or find a problem. Newest at the top. Keep personal health details out of this file: the repo is public.

Template:

```
## YYYY-MM-DD · who
- What changed / what was decided, and why.
- Anything the next person should know (open bugs, half-done work, things to test on a real phone).
```

## 2026-12-24 (night) · Raiyan (with Claude)
- Galaxy Fit3: no direct connection possible (it runs Samsung's own system, pairs only through Galaxy Wearable, no public Bluetooth data profile). Added a Fit3 hop-by-hop guide instead.
- Second route under review: the Samsung Health Data SDK reads Samsung Health directly. Needs a Samsung developer account and the SDK download (owner accepts the terms), partner registration of each app's package name and signing SHA-256 for normal use; developer mode is for testing only.

## 2026-12-24 (later) · Raiyan (with Claude)
- 1.3.4/1.3.5: Samsung Health wasn't visible to CalTrack (Android package visibility; fixed with <queries>). Steps now use max(aggregate, best single source's raw records) per day because Health Connect totals skip apps outside its priority list. Added an in-app connection check (screens/HealthGuide.kt).
- Samsung Health only writes into Health Connect once it has write permission there (Health Connect → App permissions → Samsung Health) and its own sharing switch is on. Health Connect lets apps read only from 30 days before the first grant.
- Not tested on a real Samsung phone yet. Release workflow secrets: the secrets check failed on Dec 24 (CALTRACK_KEYSTORE_B64 not found), so releases were made locally with tools/release.sh.

## 2026-12-24 · Raiyan (with Claude)
- Released 1.3 → 1.3.4 in one day (see CHANGELOG.md).
- Decided: sync is automatic with a key built into the apps, so plain APKs are shared privately (first installs only) and the public site hosts only encrypted update files.
- Decided: GitHub Pages publishes from the repo root, so every release updates both `docs/version.json` and the root `version.json` (tools/release.sh does both).
- Tested on an Android 14 emulator in GitHub Actions: setup, every tab, sync, nudges, 3,000 random taps per app, and an encrypted self-update. Not yet tested on a real phone: the camera, Health Connect data from Samsung Health, notifications firing at their times.
- Next up (requested): cooking instructions for meals and meal-prep planning.
