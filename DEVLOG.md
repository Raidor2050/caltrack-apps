# Shared dev log

A running log for everyone working on CalTrack (Raiyan, Afra, and the Claude sessions either of you uses). Add a short dated entry whenever you change something, decide something, or find a problem. Newest at the top. Keep personal health details out of this file: the repo is public.

Template:

```
## YYYY-MM-DD · who
- What changed / what was decided, and why.
- Anything the next person should know (open bugs, half-done work, things to test on a real phone).
```

## 2026-12-24 · Raiyan (with Claude)
- Released 1.3 → 1.3.4 in one day (see CHANGELOG.md).
- Decided: sync is automatic with a key built into the apps, so plain APKs are shared privately (first installs only) and the public site hosts only encrypted update files.
- Decided: GitHub Pages publishes from the repo root, so every release updates both `docs/version.json` and the root `version.json` (tools/release.sh does both).
- Tested on an Android 14 emulator in GitHub Actions: setup, every tab, sync, nudges, 3,000 random taps per app, and an encrypted self-update. Not yet tested on a real phone: the camera, Health Connect data from Samsung Health, notifications firing at their times.
- Next up (requested): cooking instructions for meals and meal-prep planning.
