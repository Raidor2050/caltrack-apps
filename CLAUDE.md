# Notes for Claude

Read `CONTRIBUTING.md` first: it has the build, test and release steps and the ground rules. In short:

- Never add, print or ask for the release keystore, its password, the sync key or the update key. Never commit or upload a plain APK (it contains the sync key). Only encrypted `.ctu` files go in `docs/`.
- Never put a person's health details in code, docs or commits.
- Before finishing: `tools/test.sh raiyan`, `tools/test.sh afra`, and a build of both apps. Run `tools/ci-run.sh` (emulator test on branch `ci-tests`) for changes to screens, sync or startup. Never push test branches to `main`.
- Releases: bump versionCode +1, add CHANGELOG.md and DEVLOG.md entries, then run the Release workflow. GitHub Pages serves the repo root, so both `docs/version.json` and `version.json` must change together (tools/release.sh does it).
- Keep the main thread light (use `ui/Bg.kt`), guard anything built from synced data with `runCatching`, and keep animations at 60fps.
- Write a dated `DEVLOG.md` entry for what you changed and anything left open, so the other person's Claude can pick it up.
