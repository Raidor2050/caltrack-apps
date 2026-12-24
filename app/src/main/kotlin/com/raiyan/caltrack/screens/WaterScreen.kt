package com.raiyan.caltrack.screens

import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import com.raiyan.caltrack.MainActivity
import com.raiyan.caltrack.engine.*
import com.raiyan.caltrack.ui.*
import kotlin.math.max
import kotlin.math.roundToInt

/** Water tracker with a sip schedule, plus what to eat or drink next and when. */
object WaterScreen {
    fun build(a: MainActivity): View {
        val p = a.pal
        val s = scaffold(a, "Water", "Little and often beats a lot at once", back = true)
        val c = s.col

        val hero = Card.tinted(a, p.sky, 0.10f)
        val heroRow = hrow(a)
        val glass = WaterGlassView(a)
        heroRow.addView(glass, LinearLayout.LayoutParams(dp(a, 110), dp(a, 190)))
        val right = vcol(a).apply { setPadding(dp(a, 18), 0, 0, 0) }
        val amount = OdometerText(a, TextStyle.NUMBER_XL, p.ink).apply { suffix = " ml" }
        val ofGoal = text(a, TextStyle.CAPTION, p.inkSoft)
        val pip = MascotView(a)
        right.addView(amount); right.addView(ofGoal)
        right.addView(pip, LinearLayout.LayoutParams(dp(a, 96), dp(a, 96)).apply { topMargin = dp(a, 8) })
        heroRow.addView(right, lpWeight())
        hero.addView(heroRow)
        val btns = hrow(a).apply { setPadding(0, dp(a, 14), 0, 0) }
        listOf(150 to "Sip", 250 to "Glass", 500 to "Bottle").forEach { (ml, l) ->
            val b = PrimaryButton(a, "+$ml", IconKind.WATER, p.sky, tonal = ml != 250)
            b.contentDescription = "$l, $ml ml"
            b.onClick = { Store.addWater(com.raiyan.caltrack.Flavor.ME, ml); pip.drink(); glass.jelly(0.6f) }
            btns.addView(b, LinearLayout.LayoutParams(0, dp(a, 52), 1f).apply { marginEnd = dp(a, 6) })
        }
        hero.addView(btns)
        val undo = text(a, TextStyle.BODY_STRONG, p.sky, "Undo last").apply { setPadding(0, dp(a, 12), 0, dp(a, 4)) }
        undo.pressable { Store.undoLastWater(com.raiyan.caltrack.Flavor.ME) }
        hero.addView(undo)
        c.add(hero, 14)

        c.add(sectionTitle(a, "Today's sip schedule"))
        val sched = Card(a, padDp = 14f)
        c.add(sched)

        c.add(sectionTitle(a, "What next, and when"))
        val next = vcol(a)
        c.add(next)

        c.add(sectionTitle(a, "Logged today"))
        val logCard = Card(a, padDp = 12f)
        c.add(logCard)

        c.add(text(a, TextStyle.CAPTION, p.inkSoft,
            "Tea, milk, soups, fruit and lassi count toward hydration too. Need more on hot days, during Ramadan evenings, or when you exercise. If a doctor has told you to limit fluids, follow their advice."), 14)

        s.root.bindStore {
            val pr = Store.person(com.raiyan.caltrack.Flavor.ME)
            val today = Dates.today()
            val goal = Nutrition.waterGoalMl(pr)
            val drunk = Store.totalsFor(pr.id, today).waterMl
            val lvl = frac(drunk.toFloat(), goal.toFloat()).coerceIn(0f, 1f)
            glass.setLevel(lvl); pip.waterLevel = lvl
            pip.setMood(if (lvl >= 1f) Mood.PROUD else Mood.THIRSTY.takeIf { behindBy(pr, drunk) > 300 } ?: Mood.HAPPY)
            amount.setValue(drunk)
            ofGoal.text = "of ${Fmt.int(goal.toFloat())} ml for ${pr.name}" + if (lvl >= 1f) " · goal reached 🎉" else ""

            // schedule: a 250 ml glass at even steps between wake and sleep
            sched.clear()
            val wake = Store.settings.wakeHour * 60; val sleep = (Store.settings.sleepHour * 60).coerceAtLeast(wake + 60)
            val glasses = max(1, (goal / 250f).roundToInt())
            val step = (sleep - 60 - wake) / glasses.toFloat()
            val nowMin = Dates.minuteOfDay(System.currentTimeMillis())
            val doneGlasses = drunk / 250
            val row = hrow(a)
            for (i in 0 until glasses) {
                val at = (wake + step * (i + 0.5f)).roundToInt()
                val done = i < doneGlasses
                val due = !done && at <= nowMin
                val dot = vcol(a).apply { gravity = Gravity.CENTER }
                val bubble = text(a, TextStyle.CAPTION, if (done) p.bg else if (due) p.sky else p.inkSoft, if (done) "✓" else "💧").apply {
                    gravity = Gravity.CENTER
                    background = pillBg(if (done) p.sky else if (due) withAlpha(p.sky, 0.18f) else p.surfaceAlt, dpf(a, 16f))
                }
                dot.addView(bubble, LinearLayout.LayoutParams(dp(a, 32), dp(a, 32)))
                dot.addView(text(a, TextStyle.NUMBER_SM, if (due) p.sky else p.inkSoft, Dates.clock(at, Store.settings.use24h).replace(":00", "")).apply { gravity = Gravity.CENTER })
                row.addView(dot, LinearLayout.LayoutParams(dp(a, 58), -2))
            }
            sched.addView(hscroll(a, row))
            val nextAt = (0 until glasses).map { (wake + step * (it + 0.5f)).roundToInt() }.getOrNull(doneGlasses)
            sched.addView(text(a, TextStyle.BODY, p.ink, when {
                nextAt == null -> "All glasses done for today."
                nextAt <= nowMin -> "A glass is due now" + (if (behindBy(pr, drunk) > 250) ", you're about ${behindBy(pr, drunk)} ml behind." else ".")
                else -> "Next glass by ${Dates.clock(nextAt, Store.settings.use24h)}."
            }), lpMatch(10, a))

            next.clear()
            (guard("coach") { Coach.suggestions(pr) } ?: emptyList()).take(5).forEach { sg ->
                val accent = TodayScreen.suggestionAccent(a, sg.kind)
                val trailing = if ((sg.kind == "water" || sg.kind == "fast") && pr.id == com.raiyan.caltrack.Flavor.ME) IconButton(a, IconKind.PLUS, "Add ${sg.ml ?: 250} ml", p.bg, p.sky, 40f).apply {
                    onClick = { Store.addWater(pr.id, sg.ml ?: 250); pip.drink() } } else null
                val card = Card(a, padDp = 12f)
                card.addView(listRow(a, sg.emoji, sg.title, "${sg.whenLabel} · ${sg.detail}", accent, trailing))
                next.add(card, 6)
            }

            logCard.clear()
            val entries = Store.waterFor(pr.id, today).sortedByDescending { it.timeMillis }
            if (entries.isEmpty()) logCard.addView(text(a, TextStyle.BODY, p.inkSoft, "Nothing yet today."))
            entries.forEach { w ->
                val del = IconButton(a, IconKind.TRASH, "Delete", p.inkSoft, sizeDp = 36f).apply { onClick = { Store.removeWater(w.id) } }
                logCard.addView(listRow(a, "💧", "${w.ml} ml", clockLabel(w.timeMillis), p.sky, del))
            }
        }
        return s.root
    }

    private fun behindBy(pr: Person, drunk: Int): Int {
        val wake = Store.settings.wakeHour * 60; val sleep = Store.settings.sleepHour * 60
        val now = Dates.minuteOfDay(System.currentTimeMillis())
        val frac = ((now - wake) / (sleep - 60f - wake)).coerceIn(0f, 1f)
        return (Nutrition.waterGoalMl(pr) * frac - drunk).roundToInt()
    }
}
