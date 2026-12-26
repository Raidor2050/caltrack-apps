# Shared dev log

A running log for everyone working on CalTrack (Raiyan, Afra, and the Claude sessions either of you uses). Add a short dated entry whenever you change something, decide something, or find a problem. Newest at the top. Keep personal health details out of this file: the repo is public.

Template:

```
## YYYY-MM-DD · who
- What changed / what was decided, and why.
- Anything the next person should know (open bugs, half-done work, things to test on a real phone).
```

# 1.3.8 · 26 Dec 2026

## 2026-12-26 · Claude (on-device food recognition)
- Photo recognition with no API key: `ml/FoodModel.kt` runs Google's open AIY food classifier V1 (MobileNet V1, 2,023 dishes, Apache 2.0, 192x192 uint8 in, 2,024 uint8 scores out) with TensorFlow Lite 2.16.1 from Maven Central (vendored in `app/libs/tflite/`, arm64-v8a and armeabi-v7a native code only; build.sh adds the jars, `lib/` and `assets/`). Photos of one meal are centre-cropped, scored and averaged; the top 3 dishes over 5% show in the log screen's "Photo recognition" card, and a tap opens the usual portion sheet.
- The model file (21 MB) isn't in the APK: the app downloads `models/food-v1.tflite` from the Pages site once and checks its size and SHA-256 before use. tfhub.dev and kaggle.com were unreachable from the build session, so the file came from the WasmEdge project's public demo copy; its embedded metadata names Google and `aiy/vision/classifier/food_V1`, and it classifies a test photo correctly.
- `assets/food_labels.tsv`: per-dish kcal/100 g, typical serving and macros (estimates for a typical recipe), with 87 dishes linked to FoodDb entries (those use the app's own nutrition and price). 50 unnamed or unknown classes are skipped. Pure logic in `engine/FoodGuess.kt`, tested in `FoodGuessTest`.
- The Claude estimate stays, as a second button, only when the person's own key is saved and turned on.
- Open: not tried on a real phone yet. Bangladeshi home dishes such as bhorta, shutki or ilish aren't classes in the model, so it suggests the nearest dish and the person picks from the list below.

## 2026-12-25 · Claude (to-do and grocery lists)
- To-do lists: the order no longer reshuffles when an item is edited or ticked and unticked (sorted by when it was added, new `made` field; older items fall back to their edit time). An overdue item ticked today stays under "Earlier" (crossed out) until tomorrow, so a mistaken tick can be undone. Saving the edit sheet now changes the item as it is at that moment, so a tick that synced in while the sheet was open is kept; the sheet's time switch is honoured (moving the time stepper no longer turns a time on). An exact same-millisecond tie in the shared merge is settled the same way on both phones. A partner clock a few minutes fast no longer undoes ticks (stamps are only pulled back when over a day ahead). Over the 600-item cap, tombstones and done items go before open ones. A to-do reminder that is already showing is taken down once the item is ticked or deleted on either phone (`Reminders.clearStaleTodoNotifications`).
- Grocery list: it synced as one whole list stamped when it was sent, so a tick or removal made on one phone (for example offline at the shop) could be wiped by the other phone's next snapshot. Each line now has its own stamp (`upd`) and removals leave a tombstone (`del`, kept 30 days); the snapshot carries them as `groceryItems` and newer apps merge line by line (newest change wins). The plain `groceries` list and `grocTs` are still sent and read, so a 1.3.7 partner app keeps working. Rebuilding from the plan keeps the stamp of unchanged lines (so the partner's ticks still win) and removes lines the plan no longer needs for both phones. Typing an item that's already on the list no longer replaces its amount and price (it's unticked instead). Lines stay in aisle-then-name order on both phones.
- Grocery list, new gestures (no visual change): swipe a line to remove it (Undo in the snackbar), long-press to change its name or amount, the same as on the to-do lists. What's typed in "Add an item" is kept when the list redraws (a tick or a sync arriving mid-typing used to wipe it).
- Tests: `TodosTest` (9 new) and new `GroceriesTest` (8). Both flavors pass, both apps build.
- Open: rebuilding the grocery list from the plan (including the automatic rebuild after swapping a dish) still brings back lines already cleared with "Bought ticked", as before; deciding what a rebuild should do after shopping is a product choice. The first sync after updating merges the two old lists, so a line removed on one phone before the update can come back once. Meal prep has no checklist yet, and the daily routine is a guided player, not a tick list. Not tested on a real phone or the emulator workflow yet (run `tools/ci-run.sh`).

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
