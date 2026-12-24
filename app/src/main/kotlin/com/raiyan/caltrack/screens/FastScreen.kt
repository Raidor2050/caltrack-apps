package com.raiyan.caltrack.screens

import android.content.Context
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.SweepGradient
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import com.raiyan.caltrack.Flavor
import com.raiyan.caltrack.MainActivity
import com.raiyan.caltrack.engine.*
import com.raiyan.caltrack.ui.*
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Intermittent fasting timer for this phone's person: a big live ring (ticks once a second only while on screen),
 * Start / End fast buttons that record what really happened, the planned window, a streak and the last 7 fasts.
 */
object FastScreen {
    private val dayFmt = DateTimeFormatter.ofPattern("EEE d MMM", Locale.ENGLISH)

    fun build(a: MainActivity): View {
        val p = a.pal
        val s = scaffold(a, "Fasting timer", "Your eating window and fasts", back = true)
        val c = s.col
        val me0 = Store.person(Flavor.ME)
        guard("settle fast") { if (Fasting.settle(me0)) Store.updatePerson(me0) }

        // ---- the ring ----
        val ringBox = FrameLayout(a)
        val ring = FastRing(a)
        ringBox.addView(ring, FrameLayout.LayoutParams(-1, -2))
        val centre = vcol(a).apply { gravity = Gravity.CENTER }
        val stateLbl = text(a, TextStyle.LABEL, p.plum).apply { gravity = Gravity.CENTER }
        val big = text(a, TextStyle.NUMBER_XL, p.ink).apply { gravity = Gravity.CENTER; maxLines = 1 }
        val sub = text(a, TextStyle.CAPTION, p.inkSoft).apply { gravity = Gravity.CENTER }
        centre.addView(stateLbl, LinearLayout.LayoutParams(-2, -2))
        centre.addView(big, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(a, 2) })
        centre.addView(sub, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(a, 2) })
        ringBox.addView(centre, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))
        c.add(ringBox, 12)

        val headline = text(a, TextStyle.BODY_STRONG, p.ink).apply { gravity = Gravity.CENTER }
        c.add(headline, 6)

        // ---- buttons ----
        val primary = PrimaryButton(a, "Start fast now", IconKind.CLOCK, p.plum)
        val secondary = PrimaryButton(a, "I ate later · start from now", IconKind.SWAP, p.ink, tonal = true)
        c.addView(primary, LinearLayout.LayoutParams(-1, dp(a, 54)).apply { topMargin = dp(a, 14) })
        c.addView(secondary, LinearLayout.LayoutParams(-1, dp(a, 46)).apply { topMargin = dp(a, 8) })

        // ---- plan + Pip ----
        val planCard = Card.tinted(a, p.plum, 0.10f)
        val planRow = hrow(a)
        val pip = MascotView(a)
        planRow.addView(pip, LinearLayout.LayoutParams(dp(a, 64), dp(a, 72)))
        val planTxt = vcol(a).apply { setPadding(dp(a, 12), 0, 0, 0) }
        val planTitle = text(a, TextStyle.BODY_STRONG, p.ink); val planCap = text(a, TextStyle.CAPTION, p.inkSoft)
        planTxt.addView(planTitle); planTxt.addView(planCap, lpMatch(2, a))
        planRow.addView(planTxt, lpWeight())
        planCard.addView(planRow)
        val change = text(a, TextStyle.BODY_STRONG, p.plum, "Change the window in Profiles →").apply { setPadding(0, dp(a, 10), 0, 0) }
        change.pressable(0.97f) { a.openProfiles() }
        planCard.addView(change)
        val planTitleV = c.add(sectionTitle(a, "Your plan"))
        c.add(planCard)

        // ---- streak + history ----
        val histTitleV = c.add(sectionTitle(a, "Last 7 fasts"))
        val histCard = Card(a)
        c.add(histCard)

        // ---- fasting off ----
        val offCard = Card.tinted(a, p.plum, 0.10f)
        offCard.addView(text(a, TextStyle.BODY_STRONG, p.ink, "Intermittent fasting is off"))
        offCard.addView(text(a, TextStyle.CAPTION, p.inkSoft, "Turn it on to eat inside a daily window (12 PM to 8 PM to start; change it in Profiles). General guidance, not medical advice."), lpMatch(4, a))
        val turnOn = PrimaryButton(a, "Turn on fasting", IconKind.CHECK, p.plum)
        turnOn.onClick = {
            guard("fast on") { val me = Store.person(Flavor.ME); me.fastEnabled = true; Store.updatePerson(me) }
            turnOn.hapticSuccess()
        }
        offCard.addView(turnOn, LinearLayout.LayoutParams(-1, dp(a, 48)).apply { topMargin = dp(a, 12) })
        c.add(offCard, 12)

        var lastFasting: Boolean? = null
        var lastOn: Boolean? = null
        val onViews = arrayOf(ringBox, headline, primary, secondary, planTitleV, planCard, histTitleV, histCard)
        var histKey = ""
        fun clockAt(t: Long) = Dates.clock(Dates.minuteOfDay(t), Store.settings.use24h)

        fun renderHistory(me: Person) {
            val list = Fasting.recent(me, 7)
            val key = list.joinToString { "${it.start}-${it.end}" } + "|" + Dates.today()
            if (key == histKey) return
            histKey = key
            histCard.clear()
            val streak = Fasting.streak(me)
            histCard.addView(text(a, TextStyle.TITLE, p.ink, if (streak > 0) "🔥 $streak fast${if (streak == 1) "" else "s"} in a row" else "🌱 Your streak starts with the next fast"))
            if (list.isEmpty()) {
                histCard.addView(text(a, TextStyle.CAPTION, p.inkSoft, "Tap \"End fast now\" when you eat, and Pip keeps a record of each fast here."), lpMatch(6, a))
                return
            }
            val maxH = list.maxOf { it.hours }.coerceAtLeast(1f)
            for (r in list) guard("fast row") {
                val row = hrow(a).apply { setPadding(0, dp(a, 10), 0, 0) }
                val day = Instant.ofEpochMilli(r.end).atZone(Dates.zone()).format(dayFmt)
                row.addView(text(a, TextStyle.BODY, p.ink, day), LinearLayout.LayoutParams(dp(a, 92), -2))
                val bar = ProgressBarView(a, if (r.met) p.mint else p.sun)
                row.addView(bar, LinearLayout.LayoutParams(0, dp(a, 8), 1f).apply { marginEnd = dp(a, 10) })
                bar.setProgress(r.hours / maxH)
                row.addView(text(a, TextStyle.NUMBER_SM, p.ink, Fmt.one(r.hours) + " h " + if (r.met) "✓" else "·"))
                row.contentDescription = "$day, ${Fmt.one(r.hours)} hours, " + if (r.met) "goal met" else "short of ${r.goalHours} hours"
                histCard.addView(row)
            }
            histCard.addView(text(a, TextStyle.CAPTION, p.inkSoft, "✓ = reached your goal"), lpMatch(10, a))
        }

        fun render(animate: Boolean) {
            val me = Store.person(Flavor.ME)
            val now = System.currentTimeMillis()
            val st = Fasting.state(me, now)
            val on = st != null
            if (on != lastOn) {
                lastOn = on
                for (v in onViews) v.visibility = if (on) View.VISIBLE else View.GONE
                offCard.visibility = if (on) View.GONE else View.VISIBLE
                if (on) ringBox.popIn() else offCard.popIn()
            }
            if (st == null) { lastFasting = null; return }
            val col = if (st.fasting) p.plum else p.mint
            ring.color = col
            ring.setProgress(st.progress(now), animate)
            stateLbl.setTextColor(darken(col, 0.15f))
            if (st.fasting) {
                stateLbl.text = "⏳ FASTING"
                big.text = Fasting.hms(st.elapsedMs(now))
                sub.text = "ends at ${clockAt(st.until)}"
                headline.text = "Fasting · ${Fasting.span(st.leftMs(now))} to go · goal ${st.goalHours} h"
            } else {
                stateLbl.text = "🍽️ EATING WINDOW"
                val left = st.leftMs(now) / 60_000L
                big.text = "${left / 60}:" + (if (left % 60 < 10) "0" else "") + (left % 60)
                sub.text = "left · closes at ${clockAt(st.until)}"
                headline.text = "Eating window · ${Fasting.span(st.leftMs(now))} left"
            }
            big.contentDescription = "${stateLbl.text}, ${headline.text}"
            if (lastFasting != st.fasting) {
                if (lastFasting != null) { ring.jelly(0.5f); if (!st.fasting) pip.cheer() }
                lastFasting = st.fasting
                primary.label = if (st.fasting) "End fast now" else "Start fast now"
                primary.color = if (st.fasting) p.mint else p.plum
                primary.invalidate()
                secondary.visibility = if (st.fasting) View.VISIBLE else View.GONE
                pip.setMood(if (st.fasting) Mood.HAPPY else Mood.HUNGRY)
            }
            val w = Fasting.window(me)
            val use24 = Store.settings.use24h
            if (w != null) {
                planTitle.text = "Eat ${Dates.clock(w.startHour * 60, use24)} – ${Dates.clock(w.endHour * 60, use24)} · ${24 - w.hours}:${w.hours}"
                planCap.text = if (st.fasting) "Water, black tea and coffee are fine while you fast. Pip is right here with you." +
                    (if (st.manual) " Started at ${clockAt(st.since)}." else "")
                    else "Break your fast with protein and vegetables, then enjoy your meals." + (if (st.manual) " Opened at ${clockAt(st.since)}." else "")
            }
            renderHistory(me)
        }

        primary.onClick = {
            guard("fast tap") {
                val me = Store.person(Flavor.ME)
                val now = System.currentTimeMillis()
                val fasting = Fasting.state(me, now)?.fasting == true
                if (fasting) {
                    val rec = Fasting.endNow(me, now)
                    Store.updatePerson(me)
                    Reminders.cancelFast(a)
                    if (rec != null && rec.met) {
                        ConfettiView.burstFrom(a, ring, 70); pip.cheer(); primary.hapticSuccess()
                        Snack.show(a, "${Fmt.one(rec.hours)} h fast. Pip is so proud of you!", "🎉")
                    } else {
                        pip.wave(); primary.hapticTap()
                        Snack.show(a, if (rec != null) "Fast ended at ${Fmt.one(rec.hours)} h. Enjoy your meal" else "Eating window open. Enjoy your meal", "🍽️")
                    }
                } else {
                    Fasting.startNow(me, now)
                    Store.updatePerson(me)
                    Fasting.state(me, now)?.let { Reminders.fastStarted(a, it.until) }
                    Hearts.burstFrom(a, ring, Particle.STAR, intArrayOf(p.plum, p.sky, p.sun), 12)
                    pip.say("You've got this!"); primary.hapticSuccess()
                }
                guard("reschedule") { Reminders.reschedule(a) }
            }
        }
        secondary.onClick = {
            guard("restart fast") {
                val me = Store.person(Flavor.ME)
                Fasting.startNow(me); Store.updatePerson(me)
                guard("reschedule") { Reminders.reschedule(a) }
                ring.jelly(0.6f); Snack.show(a, "Fast restarted from now", "⏳")
            }
        }

        // Store changes (a tap, a sync) refresh at most once a frame; the clock ticks once a second while on screen.
        val refresh = s.root.bindStore { render(animate = true) }
        val tick = object : Runnable {
            override fun run() {
                guard("fast tick") { render(animate = true) }
                s.root.postDelayed(this, 1000L - System.currentTimeMillis() % 1000L + 5L)
            }
        }
        s.root.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) { v.removeCallbacks(tick); v.postDelayed(tick, 1000L - System.currentTimeMillis() % 1000L + 5L) }
            override fun onViewDetachedFromWindow(v: View) { v.removeCallbacks(tick) }
        })
        guard("first render") { render(animate = false) }
        ring.post { guard("ring in") { val st = Fasting.state(Store.person(Flavor.ME)); if (st != null) { ring.setProgress(0f, false); ring.setProgress(st.progress(System.currentTimeMillis()), true) } } }
        refresh()
        return s.root
    }

    /** The big ring: a soft track, a gradient arc with a round cap, a bright dot at its tip and 24 hour ticks. */
    private class FastRing(ctx: Context) : View(ctx) {
        private val pal = Theme.c(ctx)
        private val track = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
        private val arc = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
        private val tickP = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND }
        private val dot = Paint(Paint.ANTI_ALIAS_FLAG)
        private val rect = RectF()
        private val m = Matrix()
        private var shown = 0f
        private val spring = Spring(90f, 0.9f, 0.0005f) { v -> shown = v; invalidate() }
        private val ticks = FloatArray(24 * 4)
        var color: Int = pal.plum
            set(v) { if (field != v) { field = v; shade(); invalidate() } }

        fun setProgress(f: Float, animate: Boolean) {
            val v = if (f.isNaN()) 0f else f.coerceIn(0f, 1f)
            if (animate && isAttachedToWindow) spring.animateTo(v) else spring.snapTo(v)
        }

        override fun onMeasure(w: Int, h: Int) {
            val size = minOf(MeasureSpec.getSize(w), dp(context, 280))
            setMeasuredDimension(MeasureSpec.getSize(w), size)
        }

        override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
            val size = minOf(w, h).toFloat()
            val stroke = size * 0.075f
            track.strokeWidth = stroke; arc.strokeWidth = stroke
            val cx = w / 2f; val cy = h / 2f; val r = size / 2f - stroke / 2f - 2f
            rect.set(cx - r, cy - r, cx + r, cy + r)
            val r1 = r - stroke * 0.9f; val r2 = r1 - size * 0.025f
            tickP.strokeWidth = size * 0.008f
            for (i in 0 until 24) {
                val ang = Math.toRadians(i * 15.0 - 90.0)
                val cs = Math.cos(ang).toFloat(); val sn = Math.sin(ang).toFloat()
                ticks[i * 4] = cx + r1 * cs; ticks[i * 4 + 1] = cy + r1 * sn
                ticks[i * 4 + 2] = cx + (if (i % 6 == 0) r2 - size * 0.015f else r2) * cs; ticks[i * 4 + 3] = cy + (if (i % 6 == 0) r2 - size * 0.015f else r2) * sn
            }
            shade()
        }

        private fun shade() {
            if (width == 0) return
            val g = SweepGradient(width / 2f, height / 2f, intArrayOf(lighten(color, 0.35f), color, darken(color, 0.1f)), floatArrayOf(0f, 0.6f, 1f))
            m.setRotate(-90f, width / 2f, height / 2f); g.setLocalMatrix(m)
            arc.shader = g
            track.color = withAlpha(color, 0.14f)
            tickP.color = withAlpha(pal.inkSoft, 0.35f)
            dot.color = 0xFFFFFFFF.toInt()
        }

        override fun onDraw(c: Canvas) {
            c.drawArc(rect, 0f, 360f, false, track)
            c.drawLines(ticks, tickP)
            val sweep = 360f * shown.coerceIn(0f, 1f)
            if (sweep > 0.5f) {
                c.drawArc(rect, -90f, sweep, false, arc)
                val ang = Math.toRadians((sweep - 90f).toDouble())
                val r = rect.width() / 2f
                c.drawCircle(rect.centerX() + r * Math.cos(ang).toFloat(), rect.centerY() + r * Math.sin(ang).toFloat(), track.strokeWidth * 0.28f, dot)
            }
        }

        override fun onDetachedFromWindow() { spring.cancel(); super.onDetachedFromWindow() }
    }
}
