# Working on CalTrack together

Raiyan and Afra both work on this repo, often through their own Claude sessions. This guide is the shared playbook; `CLAUDE.md` points Claude here.

## The ground rules
1. **No secrets in the repo, ever.** The release keystore and its password, the sync key and the update key live only in GitHub Actions secrets (and on Raiyan's machine). Don't paste them into files, issues, commits or chats.
2. **No plain APKs on GitHub.** A built APK contains the sync key. The public site only hosts encrypted `.ctu` update files. Plain APKs are shared privately, and only for a first install.
3. **No personal health details in code or docs.** Each person enters their own settings in the app.
4. **Log what you do.** Add a dated entry to `DEVLOG.md`, and a `CHANGELOG.md` entry for anything that ships.

## How the project works
- Android, Kotlin, the Android framework only (no AndroidX, no Gradle). `./build.sh` builds both apps; `tools/setup-toolchain.sh` installs the tools on Ubuntu.
- Two apps from one source: `./build.sh raiyan` and `./build.sh afra`. `Flavor.ME` / `Flavor.PARTNER` tell the code which one it is.
- Code: `engine/` (data, planner, sync, reminders, health, updater), `screens/` (each screen), `ui/` (the animation and widget kit), `widget/`.
- Sync: an encrypted snapshot over ntfy.sh, keyed by the sync key. Each phone owns its own person's data; shared things (plan, groceries, the Together to-do list) merge by last edit.

## Everyday loop
1. Work on a branch: `git checkout -b <your-name>/<topic>`.
2. `tools/test.sh raiyan` and `tools/test.sh afra` (JVM unit tests) must pass.
3. `BUILD_DIR=/tmp/b ./build.sh` must build both apps.
4. For anything touching screens, sync or startup, run the emulator test: push your branch to `ci-tests` with `tools/ci-run.sh "message"` (it runs `.github/workflows/emulator.yml`: setup, every tab, sync, nudges, random taps, an encrypted self-update).
5. Open a pull request into `main`; the other person (or their Claude) reviews.

## Releasing an update
1. Bump `android:versionCode` (always +1) and `android:versionName` in `app/src/main/AndroidManifest.xml`.
2. Add the `CHANGELOG.md` entry and a `DEVLOG.md` note; merge to `main`.
3. Actions tab → **Release** → Run workflow, with a one-line patch note. It builds both apps with the real keys, encrypts them, updates both `version.json` files and commits to `main`. GitHub Pages then serves it and both apps offer the update (and notify within about 6 hours).
4. Locally instead (Raiyan's machine, with the keys): `tools/release.sh "patch note"`, then commit `docs/*.ctu docs/version.json version.json`.

## Repository secrets (set once by the repo owner)
Settings → Secrets and variables → Actions → New repository secret:
- `CALTRACK_KEYSTORE_B64`: the release keystore, base64 (`base64 -w0 caltrack-release.jks`)
- `CALTRACK_KEYSTORE_PASSWORD`: its password
- `CALTRACK_SYNC_KEY`: the sync key (must stay the same, or the two apps stop reading each other)
- `CALTRACK_UPDATE_KEY`: the update key (must stay the same, or installed apps can't unlock updates)

Anyone with write access can run workflows that use these, so only give write access to people you trust with them.
