package com.raiyan.caltrack.screens

import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import com.raiyan.caltrack.Flavor
import com.raiyan.caltrack.MainActivity
import com.raiyan.caltrack.engine.*
import com.raiyan.caltrack.ui.*
import java.time.LocalDate
import java.time.format.TextStyle as JTextStyle
import java.util.Locale

/** Sleep: last night, the week, a goal, a quick log, and the link to Health Connect (Samsung Health, Google Fit). */
object SleepScreen {
    private val QUALITY = listOf("😫", "😕", "😐", "🙂", "😴")

    fun build(a: MainActivity): View {
        val p = a.pal
        val me = Flavor.ME
        val s = scaffold(a, "Sleep", "Rest is when the body repairs and hunger settles", back = true)
        val c = s.col

        // Hero: last night
        val hero = Card.tinted(a, p.plum, 0.12f)
        val heroRow = hrow(a)
        val left = vcol(a)
        left.addView(text(a, TextStyle.LABEL, p.inkSoft, "LAST NIGHT"))
        val big = text(a, TextStyle.NUMBER_XL, p.ink, "–")
        left.addView(big)
        val verdict = text(a, TextStyle.CAPTION, p.inkSoft)
        left.addView(verdict, lpMatch(4, a))
        val avgLine = text(a, TextStyle.BODY_STRONG, p.plum)
        left.addView(avgLine, lpMatch(8, a))
        heroRow.addView(left, lpWeight())
        val pip = MascotView(a).apply { setMood(Mood.SLEEPY) }
        heroRow.addView(pip, LinearLayout.LayoutParams(dp(a, 96), dp(a, 104)))
        hero.addView(heroRow)
        c.add(hero, 14)

        // Week chart
        c.add(sectionTitle(a, "This week"))
        val chartCard = Card(a, padDp = 12f)
        val chart = BarChartView(a).apply { valueFormat = { v -> Fmt.one(v) + " h" } }
        chartCard.addView(chart, LinearLayout.LayoutParams(-1, dp(a, 170)))
        chart.onBarTap = { i -> chart.setHighlight(i) }
        c.add(chartCard)

        // Log last night
        c.add(sectionTitle(a, "Log last night"))
        val logCard = Card(a, padDp = 14f)
        val prefs = a.getSharedPreferences("caltrack_screens", android.content.Context.MODE_PRIVATE)
        var bed = prefs.getInt("sleep_bed", 23 * 60); var wake = prefs.getInt("sleep_wake", 7 * 60)
        val use24 = Store.settings.use24h
        val times = hrow(a, Gravity.TOP)
        times.addView(stepper(a, "Bed time", bed, 0..(24 * 60 - 15), 15, wrap = true, format = { Dates.clock(it, use24) }) { bed = it },
            lpWeight().apply { marginEnd = dp(a, 6) })
        times.addView(stepper(a, "Woke up", wake, 0..(24 * 60 - 15), 15, wrap = true, format = { Dates.clock(it, use24) }) { wake = it },
            lpWeight().apply { marginStart = dp(a, 6) })
        logCard.addView(times)
        logCard.addView(text(a, TextStyle.LABEL, p.inkSoft, "HOW DID YOU SLEEP? (OPTIONAL)"), lpMatch(12, a))
        val quality = ChipFlow(a, multi = false, accent = p.plum)
        quality.setItems(QUALITY)
        logCard.addView(quality, lpMatch(6, a))
        val save = PrimaryButton(a, "Save last night", IconKind.CHECK, p.plum)
        logCard.addView(save, LinearLayout.LayoutParams(-1, dp(a, 52)).apply { topMargin = dp(a, 12) })
        save.onClick = {
            val (st, en) = Sleep.bedWake(Dates.today(), bed, wake)
            val q = quality.selected.firstOrNull()?.plus(1) ?: 0
            if (!Sleep.valid(st, en) || en > System.currentTimeMillis() + 15 * 60_000L) {
                save.shake(6f); Snack.show(a, "That wake time hasn't happened yet. Check the times.", "⏰")
            } else {
                prefs.edit().putInt("sleep_bed", bed).putInt("sleep_wake", wake).apply()
                val e = SleepEntry(personId = me, startMillis = st, endMillis = en, quality = q)
                Store.addSleep(e)
                quality.setSelected(emptySet())
                pip.react("sleepy"); save.hapticSuccess()
                Snack.show(a, "Saved ${Sleep.label(Sleep.minutes(e))} of sleep", "🌙", "Undo") { Store.removeSleep(e.id) }
            }
        }
        c.add(logCard)

        // Goal
        val goalCard = Card(a, padDp = 14f)
        goalCard.addView(stepper(a, "Sleep goal", Store.sleepGoalMin, 240..720, 30, format = { Sleep.label(it) }) { Store.setSleepGoal(it) })
        goalCard.addView(text(a, TextStyle.CAPTION, p.inkSoft, "Most adults do best on 7 to 9 hours. Short nights make you hungrier the next day."), lpMatch(8, a))
        c.add(goalCard, 12)

        // Health Connect
        c.add(sectionTitle(a, "Samsung Health & Google Fit"))
        val healthCard = Card(a, padDp = 12f)
        c.add(healthCard)

        // Recent nights
        c.add(sectionTitle(a, "Recent nights"))
        val listCard = Card(a, padDp = 12f)
        c.add(listCard)

        c.add(text(a, TextStyle.CAPTION, p.inkSoft,
            "A night counts on the day you wake up. Overlapping records (say a watch and a manual log) are counted once."), 14)

        var listSig = ""; var first = true
        s.root.bindStore {
            val today = Dates.today()
            val all = Store.sleep
            val goal = Store.sleepGoalMin
            val last = Sleep.lastNight(all, me, today)
            big.text = last?.let { Sleep.label(it.second) } ?: "–"
            verdict.text = Sleep.verdict(last?.second, goal) + if (last != null && last.first != today) " (night before last)" else ""
            val avg = Sleep.averageMinutes(all, me, today)
            avgLine.text = avg?.let { "7-night average ${Sleep.label(it)} · goal ${Sleep.label(goal)}" } ?: "Goal ${Sleep.label(goal)} a night"
            pip.setMood(if (last != null && last.second >= goal) Mood.PROUD else Mood.SLEEPY)

            val series = Sleep.hoursSeries(all, me, today)
            val labels = (6 downTo 0).map { LocalDate.ofEpochDay(today - it).dayOfWeek.getDisplayName(JTextStyle.NARROW, Locale.getDefault()) }
            val sig = series.joinToString() + goal
            if (sig != listSig) {
                listSig = sig
                chart.setData(listOf(series), labels, listOf(p.plum), goal = goal / 60f, highlight = 6, animate = first)
            }

            renderHealth(a, healthCard)

            listCard.clear()
            val nights = all.filter { it.personId == me }.sortedByDescending { it.endMillis }.take(14)
            if (nights.isEmpty()) listCard.addView(text(a, TextStyle.BODY, p.inkSoft, "Nothing logged yet. Save last night above, or connect Samsung Health or Google Fit."))
            nights.forEach { e ->
                val d = LocalDate.ofEpochDay(Sleep.nightOf(e))
                val title = Sleep.label(Sleep.minutes(e)) + if (e.quality in 1..5) "  " + QUALITY[e.quality - 1] else ""
                val cap = d.dayOfWeek.getDisplayName(JTextStyle.SHORT, Locale.getDefault()) + " · " +
                    clockLabel(e.startMillis) + "–" + clockLabel(e.endMillis) + if (e.source == "health") " · from Health Connect" else ""
                val row = listRow(a, if (e.source == "health") "⌚" else "🌙", title, cap, p.plum)
                val sw = SwipeRow(a, row) {
                    Store.removeSleep(e.id)
                    Snack.show(a, "Removed that night", "🗑️", "Undo") { Store.addSleep(e) }
                }
                sw.contentDescription = "$title, $cap. Swipe left to delete"
                listCard.addView(sw)
            }
            if (first) { first = false; c.staggerIn(30L, 40L) }
        }
        // Fresh data when the screen opens (throttled to every 30 minutes inside).
        s.root.post { runCatching { Health.refresh(a) } }
        return s.root
    }

    private fun renderHealth(a: MainActivity, card: Card) {
        val p = a.pal
        card.clear()
        if (!Health.sdkOk()) {
            card.addView(listRow(a, "📱", "Needs Android 14", "Reading from Samsung Health and Google Fit needs Android 14 or newer. Logging by hand works on every phone.", p.sky))
            return
        }
        if (!Health.available(a)) {
            card.addView(listRow(a, "🩺", "Health Connect isn't available", "It's part of Android 14 and newer. Check for a system update; logging by hand still works.", p.sky))
            return
        }
        val guide = text(a, TextStyle.BODY_STRONG, p.plum, "Step-by-step connection check →").apply { setPadding(0, dp(a, 6), 0, dp(a, 6)) }
        guide.pressable(0.96f) { HealthGuide.show(a) }
        if (!Health.connected(a)) {
            card.addView(listRow(a, "🔗", "Connect health data", "Bring in sleep, steps, workouts, weight and heart rate", p.plum,
                IconView(a, IconKind.CHEVRON_RIGHT, p.inkSoft)) { HealthOffer.show(a) })
            card.addView(guide)
            val alt = text(a, TextStyle.BODY_STRONG, p.inkSoft, "No permission screen? Turn CalTrack on in Health Connect →").apply { setPadding(0, dp(a, 10), 0, dp(a, 4)) }
            alt.pressable(0.96f) { if (!Health.openSettings(a)) Snack.show(a, "Open Settings → Health Connect → App permissions → CalTrack", "⚙️") }
            card.addView(alt)
            return
        }
        val today = Dates.today()
        val st = Store.stepsFor(Flavor.ME, today)
        val stepsCap = buildString {
            append(if (st != null && st.steps > 0) "${Fmt.int(st.steps.toFloat())} steps today" else "No steps today yet")
            if (st != null && st.avgHeartRate > 0) append(" · heart rate ${st.avgHeartRate} bpm on average")
        }
        val refresh = text(a, TextStyle.BODY_STRONG, p.plum, "Refresh").apply { setPadding(dp(a, 10), dp(a, 8), 0, dp(a, 8)) }
        refresh.pressable(0.94f) {
            refresh.jelly()
            Health.refresh(a, force = true) { msg -> if (card.isAttachedToWindow) { Snack.show(a, msg ?: "Couldn't read Health Connect just now", "⌚"); renderHealth(a, card) } }
        }
        card.addView(listRow(a, "⌚", "Connected to Health Connect", stepsCap, p.mint, refresh))
        val last = Health.lastRead(a)
        val sum = Health.lastSummary(a)
        if (last > 0L) card.addView(text(a, TextStyle.CAPTION, p.inkSoft, "Last checked ${clockLabel(last)}" + if (sum.isNotEmpty()) " · $sum" else ""), lpMatch(4, a))
        val err = Health.lastError(a)
        if (err.isNotEmpty()) card.addView(text(a, TextStyle.CAPTION, p.coral, "Health Connect said: $err"), lpMatch(6, a))
        val srcs = Health.lastSources(a)
        val nPerm = Health.granted(a).size
        card.addView(text(a, TextStyle.CAPTION, p.inkSoft,
            "Access: $nPerm of 5 kinds allowed · " + (if (srcs.isEmpty()) "no app has shared data into Health Connect yet" else "data from $srcs")), lpMatch(6, a))
        if (Health.lastEmpty(a) || (st == null || st.steps == 0)) {
            card.addView(text(a, TextStyle.CAPTION, p.ink, HealthOffer.HOW_TO_SHARE), lpMatch(8, a))
            val sh = text(a, TextStyle.BODY_STRONG, p.plum, "Open Samsung Health →").apply { setPadding(0, dp(a, 10), 0, dp(a, 2)) }
            sh.pressable(0.96f) { if (!Health.openSamsungHealth(a)) Snack.show(a, "Samsung Health isn't on this phone", "⌚") }
            card.addView(sh)
        }
        card.addView(guide)
        val manage = text(a, TextStyle.BODY_STRONG, p.inkSoft, "Change what's shared").apply { setPadding(0, dp(a, 10), 0, dp(a, 4)) }
        manage.pressable(0.96f) { if (!Health.openSettings(a)) Snack.show(a, "Open Settings → Health Connect to change access", "⚙️") }
        card.addView(manage)
    }
}

/** The friendly ask before Health Connect's own permission screen. */
object HealthOffer {
    const val HOW_TO_SHARE = "Samsung Health only shares once you allow it: open Samsung Health → ☰ or ⋮ → Settings → Health Connect, " +
        "and turn on Steps, Sleep, Exercise and Weight. In Google Fit: Profile → Settings → Sync with Health Connect. Then tap Refresh."

    fun show(a: MainActivity) {
        val p = a.pal
        if (!Health.sdkOk()) { Snack.show(a, "This needs Android 14 or newer. You can still log sleep by hand.", "📱"); return }
        val col = vcol(a)
        val pip = MascotView(a).apply { setMood(Mood.SLEEPY) }
        col.addView(pip, LinearLayout.LayoutParams(dp(a, 110), dp(a, 120)).apply { gravity = Gravity.CENTER_HORIZONTAL })
        col.addView(text(a, TextStyle.BODY, p.inkSoft,
            "Samsung Health and Google Fit both share into Health Connect, Android's health hub. CalTrack can read from it.").apply { gravity = Gravity.CENTER })
        val rows = listOf(
            Triple("🌙", "What's read", "Sleep, steps, workouts, weight and heart rate, from the last two weeks."),
            Triple("🔒", "Stays on your phone", "Nothing goes anywhere except what CalTrack already shares with ${Together.partnerName()}: your sleep and steps."),
            Triple("⚙️", "Your choice", "Pick exactly what to share on the next screen. Change it any time in Health Connect.")
        )
        rows.forEachIndexed { i, (e, t, cap) ->
            val r = hrow(a).apply { setPadding(0, dp(a, 8), 0, dp(a, 8)) }
            r.addView(emojiBubble(a, e, if (i == 1) p.mint else p.plum))
            val tc = vcol(a).apply { setPadding(dp(a, 12), 0, 0, 0) }
            tc.addView(text(a, TextStyle.BODY_STRONG, p.ink, t)); tc.addView(text(a, TextStyle.CAPTION, p.inkSoft, cap))
            r.addView(tc, LinearLayout.LayoutParams(0, -2, 1f))
            col.addView(r, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(a, if (i == 0) 12 else 0) })
        }
        val go = PrimaryButton(a, "Connect", IconKind.CHECK, p.plum)
        col.addView(go, LinearLayout.LayoutParams(-1, dp(a, 56)).apply { topMargin = dp(a, 16) })
        val later = text(a, TextStyle.BODY_STRONG, p.inkSoft, "Not now").apply { gravity = Gravity.CENTER; setPadding(0, dp(a, 14), 0, dp(a, 6)) }
        col.addView(later, LinearLayout.LayoutParams(-1, -2))
        val h = Sheet.show(a, col, "Bring in your sleep and activity from Samsung Health and Google Fit?")
        runCatching { Health.markOffered(a) }
        go.onClick = {
            h.dismiss()
            a.window.decorView.postDelayed({
                if (!Health.available(a)) Snack.show(a, "Health Connect isn't available on this phone yet. Logging by hand still works.", "🩺")
                else if (!Health.request(a)) Snack.show(a, "Couldn't open Health Connect. Try Settings → Health Connect.", "⚙️")
            }, 250L)
        }
        later.pressable(0.96f) { h.dismiss() }
        pip.postDelayed({ pip.react("sleepy") }, 400L)
        col.staggerIn(40L, 60L)
    }
}
