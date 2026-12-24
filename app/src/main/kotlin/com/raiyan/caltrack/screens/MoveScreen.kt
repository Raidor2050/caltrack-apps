package com.raiyan.caltrack.screens

import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import com.raiyan.caltrack.MainActivity
import com.raiyan.caltrack.data.*
import com.raiyan.caltrack.engine.*
import com.raiyan.caltrack.ui.*
import kotlin.math.roundToInt

/** Daily no-equipment routine, exercise library with animated demos, and quick walks. */
object MoveScreen {
    fun build(a: MainActivity): View {
        val p = a.pal
        val s = scaffold(a, "Move", "A short routine every day, no equipment")
        val c = s.col
        val body = vcol(a)
        c.add(body)
        s.root.bindStore { body.clear(); render(a, body) }
        return s.root
    }

    private fun render(a: MainActivity, body: LinearLayout) {
        val p = a.pal
        val pr = Store.person(com.raiyan.caltrack.Flavor.ME)
        val today = Dates.today()
        val items = Routine.today(pr, today)

        // Today's routine
        val rc = Card.tinted(a, p.plum, 0.12f)
        rc.addView(text(a, TextStyle.LABEL, p.inkSoft, "TODAY FOR ${pr.name.uppercase()} · LEVEL ${pr.fitnessLevel}"))
        rc.addView(text(a, TextStyle.TITLE, p.ink, Routine.title(today)), lpMatch(4, a))
        rc.addView(text(a, TextStyle.CAPTION, p.inkSoft, "${Routine.focus(today)} · ${Routine.minutes(items)} min · about ${Routine.kcal(items, pr.weightKg)} kcal"), lpMatch(2, a))
        val figs = hrow(a).apply { setPadding(0, dp(a, 10), 0, 0) }
        items.take(4).forEach { it2 ->
            ExerciseDb.byId(it2.exerciseId)?.let { ex ->
                val f = StickFigureView(a, ex.anim, p.plum)
                figs.addView(f, LinearLayout.LayoutParams(0, dp(a, 76), 1f))
            }
        }
        rc.addView(figs)
        items.forEach { it2 ->
            val ex = ExerciseDb.byId(it2.exerciseId) ?: return@forEach
            val dose = "${it2.sets} × " + if (it2.reps > 0) "${it2.reps} reps" else "${it2.seconds} s"
            rc.addView(listRow(a, ex.emoji, ex.name, dose + " · " + ex.targets.joinToString(), p.plum) { openExercise(a, ex) })
        }
        val done = Store.workoutsFor(pr.id, today)
        val start = PrimaryButton(a, if (done.isEmpty()) "Start routine" else "Do it again", IconKind.RUN, p.plum)
        start.onClick = { startRoutine(a) }
        rc.addView(start, LinearLayout.LayoutParams(-1, dp(a, 54)).apply { topMargin = dp(a, 12) })
        body.add(rc, 14)

        // Done today
        if (done.isNotEmpty()) {
            val dc = Card(a, padDp = 12f)
            dc.addView(text(a, TextStyle.BODY_STRONG, p.ink, "Done today · ${done.sumOf { it.kcal }} kcal"))
            done.forEach { w ->
                val ex = ExerciseDb.byId(w.exerciseId)
                val del = IconButton(a, IconKind.TRASH, "Delete", p.inkSoft, sizeDp = 38f).apply { onClick = { Store.removeWorkout(w.id) } }
                dc.addView(listRow(a, ex?.emoji ?: "🚶", ex?.name ?: if (w.exerciseId == "walk") "Walk" else w.exerciseId,
                    "${Fmt.one(w.minutes)} min · ${w.kcal} kcal · ${clockLabel(w.timeMillis)}", p.plum, del))
            }
            body.add(dc, 10)
        }

        // Quick walk
        body.add(sectionTitle(a, "Walk it off"))
        val wc = Card(a)
        wc.addView(text(a, TextStyle.BODY, p.inkSoft, "A 10–15 minute walk after a meal helps blood sugar and adds up. Log one:"))
        val wr = hrow(a).apply { setPadding(0, dp(a, 10), 0, 0) }
        listOf(10, 20, 30).forEach { m ->
            val b = PrimaryButton(a, "$m min", null, p.mint, tonal = true)
            b.onClick = {
                val k = Nutrition.exerciseKcal(3.5f, m.toFloat(), pr.weightKg)
                Store.addWorkout(WorkoutEntry(personId = pr.id, timeMillis = System.currentTimeMillis(), exerciseId = "walk", minutes = m.toFloat(), kcal = k))
                Snack.show(a, "$m-minute walk · $k kcal", "🚶")
            }
            wr.addView(b, LinearLayout.LayoutParams(0, dp(a, 46), 1f).apply { marginEnd = dp(a, 6) })
        }
        wc.addView(wr)
        body.add(wc)

        // Honest note
        val note = Card.tinted(a, p.sun, 0.14f)
        note.addView(text(a, TextStyle.BODY_STRONG, p.ink, "You can't burn fat from one spot"))
        note.addView(text(a, TextStyle.BODY, p.inkSoft,
            "Belly or arm exercises build the muscle there, but the fat on top comes off from the whole body as you keep a calorie deficit. " +
            "What works: a steady deficit, enough protein, strength work 2–3 times a week, daily walking and good sleep."), lpMatch(6, a))
        body.add(note, 14)

        // Library
        body.add(sectionTitle(a, "All exercises"))
        ExerciseKind.values().forEach { k ->
            val list = ExerciseDb.exercises.filter { it.kind == k }
            if (list.isEmpty()) return@forEach
            body.add(text(a, TextStyle.LABEL, p.inkSoft, k.label.uppercase()), 12)
            val row = hrow(a, Gravity.TOP)
            list.forEach { ex ->
                val card = Card(a, padDp = 10f)
                val fig = StickFigureView(a, ex.anim, p.plum)
                card.addView(fig, LinearLayout.LayoutParams(-1, dp(a, 96)))
                card.addView(text(a, TextStyle.BODY_STRONG, p.ink, ex.name).apply { maxLines = 2 }, lpMatch(4, a))
                card.addView(text(a, TextStyle.CAPTION, p.inkSoft, "${"●".repeat(ex.level)}${"○".repeat(3 - ex.level)} · ${ex.targets.take(2).joinToString()}"))
                card.pressable(0.97f) { openExercise(a, ex) }
                row.addView(card, LinearLayout.LayoutParams(dp(a, 140), -2).apply { marginEnd = dp(a, 10) })
            }
            body.add(hscroll(a, row), 6)
        }
    }

    fun openExercise(a: MainActivity, ex: Exercise) {
        val p = a.pal
        val col = vcol(a); var h: Sheet.Handle? = null
        val fig = StickFigureView(a, ex.anim, p.plum).apply { showGhost = true }
        col.add(fig); (fig.layoutParams as LinearLayout.LayoutParams).height = dp(a, 220)
        col.add(text(a, TextStyle.CAPTION, p.inkSoft, "${ex.kind.label} · works ${ex.targets.joinToString()} · tap the figure to pause"), 6)
        fig.pressable(0.98f, haptic = false) { fig.toggle() }
        col.add(sectionTitle(a, "How to"))
        ex.cues.forEachIndexed { i, cue ->
            val r = hrow(a, Gravity.TOP).apply { setPadding(0, dp(a, 4), 0, dp(a, 4)) }
            r.addView(text(a, TextStyle.NUMBER, p.plum, "${i + 1}"), LinearLayout.LayoutParams(dp(a, 24), -2))
            r.addView(text(a, TextStyle.BODY, p.ink, cue), lpWeight())
            col.add(r)
        }
        val dose = "${ex.defaultSets} × " + if (ex.defaultReps > 0) "${ex.defaultReps} reps" else "${ex.defaultSeconds} s"
        val go = PrimaryButton(a, "Do $dose now", IconKind.RUN, p.plum)
        go.onClick = { h?.dismiss(); a.nav.push(Player(a, listOf(RoutineItem(ex.id, ex.defaultSets, ex.defaultReps, ex.defaultSeconds)))) }
        col.add(go, 16); (go.layoutParams as LinearLayout.LayoutParams).height = dp(a, 54)
        h = Sheet.show(a, col, "${ex.emoji}  ${ex.name}")
    }

    fun startRoutine(a: MainActivity) {
        val items = Routine.today(Store.person(com.raiyan.caltrack.Flavor.ME))
        if (items.isEmpty()) { Snack.show(a, "Rest day. A walk still counts!", "🌿"); return }
        a.nav.push(Player(a, items))
    }

    /** Guided player: demo, reps or countdown, rest, next. Logs each finished move. */
    private class Player(private val a: MainActivity, private val items: List<RoutineItem>) : FrameLayout(a) {
        private val p = a.pal
        private val h = Handler(Looper.getMainLooper())
        private var idx = 0; private var set = 1; private var resting = false; private var remaining = 0
        private var startedAt = 0L
        private val title = text(a, TextStyle.HEADLINE, p.ink)
        private val sub = text(a, TextStyle.BODY, p.inkSoft)
        private val figBox = FrameLayout(a)
        private val big = text(a, TextStyle.NUMBER_XL, p.plum).apply { gravity = Gravity.CENTER }
        private val cue = text(a, TextStyle.BODY, p.ink).apply { gravity = Gravity.CENTER }
        private val prog = ProgressBarView(a, p.plum)
        private val main = PrimaryButton(a, "Done", IconKind.CHECK, p.plum)
        private val skip = PrimaryButton(a, "Skip", null, p.ink, tonal = true)
        private var totalKcal = 0
        private val tick = object : Runnable { override fun run() {
            remaining--
            big.text = "${remaining}s"
            if (remaining <= 3 && remaining > 0) big.jelly(0.4f)
            if (remaining <= 0) next() else h.postDelayed(this, 1000)
        } }

        init {
            val s = scaffold(a, "Workout", null, back = true)
            addView(s.root, LayoutParams(-1, -1))
            val c = s.col
            c.add(prog, 12); (prog.layoutParams as LinearLayout.LayoutParams).height = dp(a, 8)
            c.add(title, 18); c.add(sub, 2)
            c.add(figBox, 12); (figBox.layoutParams as LinearLayout.LayoutParams).height = dp(a, 260)
            c.add(big, 8); c.add(cue, 4)
            val br = hrow(a).apply { setPadding(0, dp(a, 18), 0, 0) }
            br.addView(skip, LinearLayout.LayoutParams(0, dp(a, 56), 1f).apply { marginEnd = dp(a, 8) })
            br.addView(main, LinearLayout.LayoutParams(0, dp(a, 56), 2f))
            c.add(br)
            main.onClick = { next() }
            skip.onClick = { h.removeCallbacks(tick); resting = false; set = 1; idx++; show() }
            show()
        }

        override fun onDetachedFromWindow() { super.onDetachedFromWindow(); h.removeCallbacks(tick) }

        private fun show() {
            h.removeCallbacks(tick)
            if (idx >= items.size) { finish(); return }
            val it2 = items[idx]
            val ex = ExerciseDb.byId(it2.exerciseId) ?: run { idx++; show(); return }
            prog.setProgress((idx + (set - 1f) / it2.sets) / items.size)
            figBox.removeAllViews()
            if (resting) {
                title.text = "Rest"
                sub.text = "Next: ${ex.name}, set $set of ${it2.sets}"
                val pip = MascotView(a).apply { setMood(Mood.HAPPY) }
                figBox.addView(pip, LayoutParams(dp(a, 160), dp(a, 160), Gravity.CENTER))
                pip.post { pip.say("Breathe…") }
                remaining = it2.restSeconds.coerceAtLeast(10)
                big.text = "${remaining}s"; cue.text = "Shake out your arms and legs"
                main.label = "Skip rest"; main.invalidate()
                h.postDelayed(tick, 1000)
                return
            }
            startedAt = System.currentTimeMillis()
            title.text = ex.name
            sub.text = "Move ${idx + 1} of ${items.size} · set $set of ${it2.sets}"
            val fig = StickFigureView(a, ex.anim, p.plum).apply { showGhost = true }
            figBox.addView(fig, LayoutParams(-1, -1))
            fig.popIn()
            cue.text = ex.cues.firstOrNull() ?: ""
            if (it2.reps > 0) {
                big.text = "${it2.reps} reps"; main.label = "Done set"
            } else {
                remaining = it2.seconds; big.text = "${remaining}s"; main.label = "Done early"
                h.postDelayed(tick, 1000)
            }
            main.invalidate()
        }

        private fun next() {
            h.removeCallbacks(tick)
            if (idx >= items.size) { finish(); return }
            val it2 = items[idx]
            if (resting) { resting = false; show(); return }
            // finished a set: log time-weighted calories
            val ex = ExerciseDb.byId(it2.exerciseId)
            if (ex != null) {
                val mins = ((System.currentTimeMillis() - startedAt) / 60000f).coerceIn(0.25f, 10f)
                totalKcal += Nutrition.exerciseKcal(ex, mins, Store.person(com.raiyan.caltrack.Flavor.ME).weightKg)
                if (set >= it2.sets) {
                    Store.addWorkout(WorkoutEntry(personId = Store.person(com.raiyan.caltrack.Flavor.ME).id, timeMillis = System.currentTimeMillis(), exerciseId = ex.id,
                        sets = it2.sets, reps = it2.reps, seconds = it2.seconds,
                        minutes = (Routine.totalSeconds(listOf(it2)) / 60f), kcal = Nutrition.exerciseKcal(ex, Routine.totalSeconds(listOf(it2)) / 60f, Store.person(com.raiyan.caltrack.Flavor.ME).weightKg)))
                }
            }
            main.hapticSuccess()
            if (set < it2.sets) { set++; resting = true } else { set = 1; idx++; resting = idx < items.size }
            show()
        }

        private fun finish() {
            h.removeCallbacks(tick)
            prog.setProgress(1f)
            figBox.removeAllViews()
            val pip = MascotView(a)
            figBox.addView(pip, LayoutParams(dp(a, 180), dp(a, 180), Gravity.CENTER))
            pip.post { pip.setMood(Mood.CHEER); pip.cheer(); pip.say("You did it!"); ConfettiView.burstFrom(a, pip) }
            title.text = "Routine done"
            sub.text = "Nice work, ${Store.person(com.raiyan.caltrack.Flavor.ME).name}."
            big.text = "✓"; cue.text = "Logged to today. Drink some water."
            main.label = "Finish"; main.invalidate()
            main.onClick = { a.nav.pop() }
            skip.visibility = View.GONE
        }
    }
}
