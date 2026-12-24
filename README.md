# CalTrack

A calorie, meal-plan, grocery, budget, water and exercise tracker for two people who share a kitchen. Android 8.0+ (API 26). All data stays on the phone.

## Features
- **Log a meal in seconds:** snap one or more photos (extra angles help), pick the dish from 250+ foods (Bangladeshi dishes first), set the portion or type the weight in grams, choose how oily. Calories show as a range that tightens when you weigh.
- **Optional AI photo estimate** with your own Anthropic API key (stored encrypted on the phone, off by default).
- **Meal planner for two** that respects each person's diet, restrictions, likes and dislikes, shares a dish when you both can eat it and sizes each serving to each goal. Swap any meal in one tap.
- **Grocery list** from the plan, grouped by aisle, with estimated cost.
- **Food budget:** weekly budget, planned vs actual spend, taka per 100 kcal, spend-vs-calories scatter, best protein for the money.
- **Water tracker** with a sip schedule and "what to eat or drink next, and when".
- **Daily 12–20 minute routine** with animated stick-figure demos, a guided player, and walks.
- **Science-based targets:** Mifflin-St Jeor, ~500 kcal deficit with safe floors, protein 1.4–1.6 g/kg, Asian BMI cut-offs, adaptive target from your weight trend.
- **Two apps that sync:** each person has their own app. Pair them with a code (Profiles → Sync) to see each other's meals, water, workouts, weight and goals, and to share the meal plan and grocery list. Data is encrypted with the code (AES-GCM) and relayed through ntfy.sh; no account or server key.
- **Food needs:** per-person diet, restrictions, likes and dislikes, plus gut conditions: lactose-free swaps on recipes and groceries, and gentler low-FODMAP picks for IBS (general guidance, not medical advice).
- **In-app updates:** Profiles → App updates checks `version.json` (its `v2` part) daily, and a background job checks every 6 hours and notifies once per new version. Update files are encrypted (`docs/*.ctu`, AES-256-GCM); the app downloads one, checks its SHA-256, unlocks it with the key built into the app, checks the APK inside is the same app, newer and signed with the same key, then hands it to Android's installer.
- **Goals** with weekly progress: workouts, calories, protein, water, logging streak, weight, shared food budget.
- **Home-screen widget:** calories left, water, the next suggestion, "+250 ml" and "Log meal".
- **Pip,** the mascot, reacts to what you do.

## Download
Two apps, one per person. New installs are shared privately by Raiyan; the public site only hosts encrypted update files, which the installed apps unlock themselves.

## Build
The app uses only the Android framework (no AndroidX), so it builds without Google's Maven repository:
```
./tools/setup-toolchain.sh   # Ubuntu: aapt2, dx, zipalign, apksigner, Kotlin 2.0, an API 34 android.jar
./build.sh                   # -> build/CalTrack-Raiyan.apk and build/CalTrack-Afra.apk (debug-signed)
```
Release builds: `RELEASE_KEYSTORE=… RELEASE_PASS_FILE=… SYNC_KEY_FILE=… UPDATE_KEY_FILE=… ./build.sh`, then `tools/encrypt-update.py` for each APK (the signing, sync and update keys are kept outside this repo; updates only install over an app signed with the same key). GitHub Actions builds debug APKs on every push to `main` as a compile check.

## Layout
- `app/src/main/kotlin/com/raiyan/caltrack/data` — bundled food, recipe, exercise and tips databases
- `.../engine` — storage, nutrition maths, planner, groceries, budget, coach, routine, photo estimate
- `.../ui` — motion and component kit (springs, Pip, rings, charts, sheets, navigation)
- `.../screens` — Today, Log, Plan & Groceries, Insights, Move, Water, Profiles
- `.../widget` — the home-screen widget
- `docs/` — the showcase website

## Credits
Nutrition values are estimates based on USDA FoodData Central and the Food Composition Table for Bangladesh (INFS); prices are rough Dhaka estimates. Exercise calories use the Compendium of Physical Activities. Feature ideas were inspired by OpenNutriTracker, Fud AI, FitBook and Shui; no code was copied. General guidance only, not medical advice.

## Working on it together
See [CONTRIBUTING.md](CONTRIBUTING.md) for the ground rules, the build/test loop and how to release, [CHANGELOG.md](CHANGELOG.md) for patch notes and [DEVLOG.md](DEVLOG.md) for the shared dev log.
