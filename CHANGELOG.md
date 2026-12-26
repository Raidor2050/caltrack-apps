# CalTrack patch notes

Newest first. Each release ships as two apps (Raiyan's and Afra's) built from this repo. Add an entry here before every release; the first line of your entry is a good patch note for the release workflow.

## 1.3.8 · 26 Dec 2026
- Photo recognition on the phone, no API key: after a photo, CalTrack suggests the 3 likeliest dishes (Google's open AIY food model, 2,023 dishes), you tap one and set the amount. It works offline after a one-time 21 MB download. The Claude estimate stays as an optional extra for people with their own key.
- Grocery list: each item now syncs on its own, so ticks and removals on one phone no longer get wiped by the other. Swipe an item to remove it, long-press to edit it.
- To-do lists: items keep their place after an edit or untick, an overdue item ticked by mistake can be unticked, saving an edit no longer undoes the partner's tick, a fast phone clock no longer undoes ticks, and reminders disappear once an item is ticked or deleted.

## 1.3.7 · 24 Dec 2026
- Connection check → Details: what Health Connect actually sent in the last 2 days (each record with its time, value and app), the record count or exact error for each kind of data, and a log of recent reads, with a Share button.
- Sleep sessions that Samsung Health later extends are updated instead of skipped.
- Cleaner Sleep screen: troubleshooting text moved into the connection check.

## 1.3.6 · 24 Dec 2026
- Galaxy Fit3 guide in the health connection check: band → Galaxy Wearable → Samsung Health → Health Connect → CalTrack, with buttons to open Galaxy Wearable and Samsung Health.

## 1.3.5 · 24 Dec 2026
- Health connection check (Sleep → "Step-by-step connection check"): checks Android version, Health Connect, CalTrack's access, and which apps shared data in the last 7 days, with a fix and a button for each step.
- Steps: per day, the larger of Health Connect's total and Samsung Health's own records, so steps still come in when Samsung Health isn't in Health Connect's priority list. Reads more records per check.

## 1.3.4 · 24 Dec 2026
- CalTrack can now see Samsung Health, Google Fit and Health Connect (Android hides other apps unless they're listed), so "Open Samsung Health" works.
- The Sleep screen shows how many kinds of health data are allowed and which apps shared data.
- Update notifications: a background check every 6 hours, one notification per new version.

## 1.3.3 · 24 Dec 2026
- Steadier Health Connect reading: steps fall back to raw records (phone + watch not double-counted), errors are shown, refresh every 5 minutes, retry after a failed read.
- Link straight to CalTrack's page in Health Connect when no permission screen appears; clearer steps to turn on sharing in Samsung Health and Google Fit.

## 1.3.2 · 24 Dec 2026
- Sleep tracking: log last night, 7-day chart, sleep goal, partner's last night.
- Sleep, steps, workouts, weight and heart rate from Samsung Health and Google Fit through Health Connect (Android 14+), after asking.
- To-do lists: your own list (visible to your partner), plus a shared "Together" day plan with reminders.
- Fasting presets (skip breakfast, skip snack & dinner, 16:8); snack and dinner count as fasting when the window closes early.
- One cheat day and one cheat-meal day.
- New animated website.

## 1.3.1 · 24 Dec 2026
- Nudges can be sent again after 1 minute; daily limit raised to 100.

## 1.3 · 24 Dec 2026
- Meal plan built around the household's own staples, salads, egg dishes and favourite dishes; satiety tips.
- Intermittent fasting window and timer, fasting notifications, cheat days and cheat cook-offs.
- Automatic sync with no pairing; reminders to eat, drink and move; nudges between the two apps; cute shared moments.
- Faster and smoother: heavy work off the main thread, crash and freeze guards.
- Setup can't fail and has no pairing step.
- Encrypted in-app updates: the public site only hosts encrypted update files.

## 1.2.1 and earlier
- 1.2.1: privacy clean-up (no personal health settings in the code).
- 1.2: gut-friendly options and lactose-free swaps, goals, partner sync, motion upgrades, release signing, in-app updates.
- 1.1: two apps (one each) that sync, goals.
- 1.0: photo and food-type calorie logging, shared meal planner, groceries, budget in ৳, money-to-calories charts, exercise, water, Home screen widget.
