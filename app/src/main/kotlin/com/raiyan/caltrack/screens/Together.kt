package com.raiyan.caltrack.screens

import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import com.raiyan.caltrack.Flavor
import com.raiyan.caltrack.MainActivity
import com.raiyan.caltrack.engine.Dates
import com.raiyan.caltrack.engine.Fasting
import com.raiyan.caltrack.engine.Goals
import com.raiyan.caltrack.engine.Nudge
import com.raiyan.caltrack.engine.NudgeKind
import com.raiyan.caltrack.engine.Nudges
import com.raiyan.caltrack.engine.Nutrition
import com.raiyan.caltrack.engine.Person
import com.raiyan.caltrack.engine.Store
import com.raiyan.caltrack.engine.Sync
import com.raiyan.caltrack.ui.*
import java.util.Calendar

/** The couple's corner: the partner card on Today, and the shared send-a-nudge helpers. */
object Together {

    // ---------- shared helpers (also used by NudgeOverlay) ----------

    fun partner(): Person? = runCatching { Store.people.firstOrNull { it.id == Flavor.PARTNER } }.getOrNull()
    fun partnerName(): String = partner()?.name?.takeIf { it.isNotBlank() } ?: Flavor.PARTNER.replaceFirstChar { it.uppercase() }
    fun nameOf(id: String): String = runCatching { Store.people.firstOrNull { it.id == id }?.name }.getOrNull()
        ?.takeIf { it.isNotBlank() } ?: id.replaceFirstChar { it.uppercase() }

    fun colorOf(ctx: Context, p: Person?): Int {
        val pal = Theme.c(ctx)
        return if (p == null) pal.rose else if (p.colorIndex % 2 == 0) pal.teal else pal.rose
    }

    fun particle(k: NudgeKind): Particle = when (k) {
        NudgeKind.LOVE, NudgeKind.HUG -> Particle.HEART
        NudgeKind.WATER -> Particle.DROP
        NudgeKind.CHEER -> Particle.STAR
        NudgeKind.MEAL, NudgeKind.MOVE -> Particle.SPARKLE
    }

    fun colors(ctx: Context, k: NudgeKind): IntArray = when (k) {
        NudgeKind.LOVE -> Hearts.love(ctx)
        NudgeKind.HUG -> Theme.c(ctx).let { intArrayOf(it.plum, it.rose, lighten(it.plum, 0.3f)) }
        NudgeKind.WATER -> Hearts.water(ctx)
        NudgeKind.CHEER -> Hearts.sparkle(ctx)
        NudgeKind.MEAL -> Hearts.warm(ctx)
        NudgeKind.MOVE -> Theme.c(ctx).let { intArrayOf(it.mint, it.teal, it.sun) }
    }

    fun accent(ctx: Context, k: NudgeKind): Int = Theme.c(ctx).let {
        when (k) { NudgeKind.LOVE -> it.rose; NudgeKind.HUG -> it.plum; NudgeKind.WATER -> it.sky
            NudgeKind.CHEER -> it.sun; NudgeKind.MEAL -> it.coral; NudgeKind.MOVE -> it.mint }
    }

    fun shortLabel(k: NudgeKind): String = when (k) {
        NudgeKind.LOVE -> "Love"; NudgeKind.WATER -> "Water"; NudgeKind.MEAL -> "Eat"
        NudgeKind.MOVE -> "Move"; NudgeKind.CHEER -> "Cheer"; NudgeKind.HUG -> "Hug"
    }

    fun ago(ms: Long): String = when {
        ms < 60_000 -> "just now"; ms < 3_600_000 -> "${ms / 60_000} min ago"
        ms < 86_400_000 -> "${ms / 3_600_000} h ago"; else -> "${ms / 86_400_000} d ago"
    }

    fun inLabel(ms: Long): String = when {
        ms <= 60_000 -> "in 1 min"; ms < 3_600_000 -> "in ${(ms + 59_999) / 60_000} min"
        else -> "in ${(ms + 3_599_999) / 3_600_000} h"
    }

    /** Pip reaction that fits a nudge kind. */
    fun react(pip: MascotView?, k: NudgeKind) {
        pip ?: return
        when (k) {
            NudgeKind.LOVE -> pip.love(); NudgeKind.HUG -> pip.hug(); NudgeKind.CHEER -> pip.cheer()
            NudgeKind.WATER -> pip.drink(); NudgeKind.MOVE -> pip.wave(); NudgeKind.MEAL -> pip.hop()
        }
    }

    /**
     * Sends [k] to the partner with the full cute treatment: burst from [from], Pip hops, snack when done.
     * Cooling down: a gentle shake and a "you can send again in …" note. Never throws.
     */
    fun send(a: MainActivity, k: NudgeKind, from: View?, pip: MascotView? = null, after: ((Boolean) -> Unit)? = null) {
        runCatching {
            if (!Nudges.canSend(k)) {
                from?.shake(6f)
                val left = runCatching { Nudges.cooldownLeft(k) }.getOrDefault(0L)
                val msg = runCatching { Nudges.waitMessage(k, left) }.getOrNull()?.takeIf { it.isNotBlank() }
                    ?: "${k.emoji} You can send another ${inLabel(left)}"
                Snack.show(a, msg, "⏳")
                after?.invoke(false); return
            }
            if (from != null) {
                from.hapticSuccess()
                Hearts.burstFrom(a, from, particle(k), colors(a, k), if (k == NudgeKind.LOVE) 18 else 12)
                if (k == NudgeKind.CHEER) ConfettiView.burstFrom(a, from, 40)
            }
            if (pip != null) { if (k == NudgeKind.LOVE) pip.love() else pip.hop() }
            Nudges.send(a, k) { ok, msg ->
                runCatching {
                    if (ok) Snack.show(a, "Sent ${k.emoji}", "💌", 1800L)
                    else Snack.show(a, msg.ifBlank { "Couldn't send just now. Try again in a bit." }, "🫶")
                    after?.invoke(ok)
                }
            }
        }.onFailure { runCatching { Snack.show(a, "Couldn't send just now. Try again in a bit.", "🫶") } }
    }

    // ---------- the partner card ----------

    /** The partner card on Today: their progress, nudge buttons, hearts. Returns a View sized to fit a column. */
    fun card(a: MainActivity): View = runCatching { PartnerCard(a).root }.getOrElse { View(a) }

    private class NudgeButton(val a: MainActivity, val kind: NudgeKind) : LinearLayout(a) {
        val bg = GradientDrawable().apply { cornerRadius = dpf(a, 18f) }
        val caption: TextView
        var stopGlow: (() -> Unit)? = null
        init {
            orientation = VERTICAL; gravity = Gravity.CENTER
            val pal = Theme.c(a)
            bg.setColor(blend(pal.surface, accent(a, kind), 0.14f)); background = bg
            setPadding(dp(a, 4), dp(a, 8), dp(a, 4), dp(a, 7))
            minimumHeight = dp(a, 64)
            addView(TextView(a).apply { text = kind.emoji; textSize = 22f; gravity = Gravity.CENTER; importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO })
            caption = text(a, TextStyle.LABEL, pal.inkSoft, shortLabel(kind)).apply { gravity = Gravity.CENTER; maxLines = 1; ellipsize = TextUtils.TruncateAt.END }
            addView(caption, LayoutParams(-1, -2).apply { topMargin = dp(a, 2) })
            contentDescription = "Send ${kind.title}"
        }
        fun setCooling(left: Long) {
            val cooling = left > 0
            alpha = if (cooling) 0.45f else 1f
            caption.text = if (cooling) inLabel(left) else shortLabel(kind)
            contentDescription = if (cooling) "${kind.title}, can send ${inLabel(left)}" else "Send ${kind.title}"
        }
        fun glow(on: Boolean) {
            if (on && stopGlow == null) stopGlow = glowPulse(accent(a, kind), bg, 1.06f)
            else if (!on) { stopGlow?.invoke(); stopGlow = null }
        }
    }

    private class PartnerCard(val a: MainActivity) {
        val pal = Theme.c(a)
        val partner = partner()
        val name = partnerName()
        val tint = colorOf(a, partner)
        val root = Card(a)
        val pip = MascotView(a).apply { setTint(tint); contentDescription = "$name's Pip" }
        val title = text(a, TextStyle.TITLE, pal.ink, name)
        val syncLine = text(a, TextStyle.CAPTION, pal.inkSoft)
        val fastLine = text(a, TextStyle.BODY_STRONG, pal.plum)
        val rings = RingsView(a).apply { strokeDp = 7f; gapDp = 3f; setRings(pal.coral, pal.sky, pal.mint) }
        val kcalLine = text(a, TextStyle.NUMBER_SM, pal.ink)
        val waterLine = text(a, TextStyle.NUMBER_SM, pal.ink)
        val protLine = text(a, TextStyle.NUMBER_SM, pal.ink)
        val celebrate = LinearLayout(a)
        val celebrateText = text(a, TextStyle.BODY_STRONG, pal.ink)
        val celebrateBtn = text(a, TextStyle.BODY_STRONG, darken(pal.sun, 0.25f), "Send 🎉")
        val suggest = LinearLayout(a)
        val suggestBg = GradientDrawable().apply { cornerRadius = dpf(a, 16f) }
        val suggestText = text(a, TextStyle.BODY, pal.ink)
        var suggestKind: NudgeKind? = null
        var stopSuggestGlow: (() -> Unit)? = null
        val love = PrimaryButton(a, "❤️  I love you", null, pal.rose)
        val buttons = listOf(NudgeKind.WATER, NudgeKind.MEAL, NudgeKind.MOVE, NudgeKind.CHEER, NudgeKind.HUG).map { NudgeButton(a, it) }
        val recentRow = LinearLayout(a).apply { orientation = LinearLayout.HORIZONTAL }
        val recentScroll = HorizontalScrollView(a).apply { isHorizontalScrollBarEnabled = false; overScrollMode = View.OVER_SCROLL_NEVER; addView(recentRow) }
        var lastRecentKey = ""
        var first = true

        init {
            // header: their Pip + name + mini rings
            val head = LinearLayout(a).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            head.addView(pip, LinearLayout.LayoutParams(dp(a, 74), dp(a, 92)))
            val mid = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(a, 10), 0, dp(a, 6), 0) }
            mid.addView(text(a, TextStyle.LABEL, tint, "💞 YOUR PERSON"))
            mid.addView(title)
            mid.addView(kcalLine, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(a, 4) })
            mid.addView(waterLine); mid.addView(protLine)
            head.addView(mid, LinearLayout.LayoutParams(0, -2, 1f))
            head.addView(rings, LinearLayout.LayoutParams(dp(a, 74), dp(a, 74)))
            root.addView(head)
            root.addView(syncLine, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(a, 4) })
            fastLine.visibility = View.GONE
            root.addView(fastLine, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(a, 4) })

            // celebration line
            celebrate.orientation = LinearLayout.HORIZONTAL; celebrate.gravity = Gravity.CENTER_VERTICAL
            celebrate.background = GradientDrawable().apply { cornerRadius = dpf(a, 16f); setColor(blend(pal.surface, pal.sun, 0.16f)) }
            celebrate.setPadding(dp(a, 12), dp(a, 8), dp(a, 8), dp(a, 8))
            celebrate.addView(celebrateText.apply { maxLines = 2 }, LinearLayout.LayoutParams(0, -2, 1f))
            celebrateBtn.setPadding(dp(a, 12), dp(a, 8), dp(a, 12), dp(a, 8))
            celebrateBtn.background = GradientDrawable().apply { cornerRadius = dpf(a, 14f); setColor(withAlpha(pal.sun, 0.28f)) }
            celebrateBtn.pressable(0.92f) { send(a, NudgeKind.CHEER, celebrateBtn, pip) }
            celebrate.addView(celebrateBtn)
            celebrate.visibility = View.GONE
            root.addView(celebrate, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(a, 10) })

            // suggestion line
            suggest.orientation = LinearLayout.HORIZONTAL; suggest.gravity = Gravity.CENTER_VERTICAL
            suggest.background = suggestBg
            suggest.setPadding(dp(a, 12), dp(a, 10), dp(a, 12), dp(a, 10))
            suggest.addView(suggestText.apply { maxLines = 3 }, LinearLayout.LayoutParams(0, -2, 1f))
            suggest.addView(text(a, TextStyle.BODY_STRONG, tint, "Send →").apply { setPadding(dp(a, 8), 0, 0, 0) })
            suggest.pressable(0.97f) { suggestKind?.let { k -> send(a, k, suggest, pip) } }
            suggest.visibility = View.GONE
            root.addView(suggest, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(a, 10) })

            // the big love button + the small ones
            love.contentDescription = "Send $name I love you"
            love.onClick = { send(a, NudgeKind.LOVE, love, pip) }
            root.addView(love, LinearLayout.LayoutParams(-1, dp(a, 56)).apply { topMargin = dp(a, 14) })
            val row = LinearLayout(a).apply { orientation = LinearLayout.HORIZONTAL }
            buttons.forEachIndexed { i, b ->
                b.pressable(0.9f) { send(a, b.kind, b, pip) }
                row.addView(b, LinearLayout.LayoutParams(0, -2, 1f).apply { if (i > 0) leftMargin = dp(a, 6) })
            }
            root.addView(row, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(a, 10) })
            root.addView(recentScroll, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(a, 12) })

            // live updates while on screen
            val storeL: () -> Unit = { refresh() }
            val nudgeL: () -> Unit = { refresh() }
            val tick = object : Runnable { override fun run() { refresh(); root.postDelayed(this, 30_000L) } }
            root.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(v: View) {
                    runCatching { Store.addListener(storeL) }; runCatching { Nudges.addListener(nudgeL) }
                    refresh(); root.postDelayed(tick, 30_000L)
                }
                override fun onViewDetachedFromWindow(v: View) {
                    runCatching { Store.removeListener(storeL) }; runCatching { Nudges.removeListener(nudgeL) }
                    root.removeCallbacks(tick)   // glow pulses pause on detach by themselves
                }
            })
            refresh()
        }

        fun refresh() { runCatching { refreshData() }; runCatching { refreshCooldowns() }; runCatching { refreshSuggest() }; runCatching { refreshRecent() } }

        fun refreshData() {
            title.text = name
            val p = partner() ?: partner   // fresh: a sync replaces the partner's profile object
            val now = System.currentTimeMillis()
            val last = runCatching { Sync.lastReceived(a) }.getOrDefault(0L)
            syncLine.text = if (last <= 0L) "Waiting for $name's first sync…" else "Synced ${ago(now - last)}"
            if (p == null) {
                kcalLine.text = "No data yet"; waterLine.text = ""; protLine.text = ""
                pip.setMood(Mood.HAPPY); return
            }
            runCatching {
                val line = Fasting.partnerLine(p, now)
                if (line == null) fastLine.visibility = View.GONE
                else { fastLine.text = (if (Fasting.isOpen(p, now)) "🍽️ " else "⏳ ") + line; fastLine.visibility = View.VISIBLE }
            }.onFailure { fastLine.visibility = View.GONE }
            val t = Store.totalsFor(p.id, Dates.today())
            val kT = runCatching { Nutrition.targetKcal(p) }.getOrDefault(0).coerceAtLeast(1)
            val wT = runCatching { Nutrition.waterGoalMl(p) }.getOrDefault(2000).coerceAtLeast(1)
            val pT = runCatching { Nutrition.proteinTargetG(p) }.getOrDefault(0).coerceAtLeast(1)
            kcalLine.text = "🔥 ${Fmt.int(t.kcal.toFloat())} / ${Fmt.int(kT.toFloat())} kcal"
            waterLine.text = "💧 ${Fmt.one(t.waterMl / 1000f)} / ${Fmt.one(wT / 1000f)} L"
            protLine.text = "💪 ${Fmt.int(t.protein)} / $pT g protein"
            val anim = !first
            rings.setProgress(0, t.kcal / kT.toFloat(), anim)
            rings.setProgress(1, t.waterMl / wT.toFloat(), anim)
            rings.setProgress(2, t.protein / pT, anim)
            rings.contentDescription = "$name today: ${kcalLine.text}, ${waterLine.text}, ${protLine.text}"
            val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
            val waterHit = t.waterMl >= wT; val protHit = t.protein >= pT
            pip.setMood(when {
                hour >= 23 || hour < 5 -> Mood.SLEEPY
                waterHit || protHit -> Mood.PROUD
                hour >= 14 && t.waterMl < wT * 0.35f -> Mood.THIRSTY
                hour >= 13 && t.kcal < kT * 0.25f -> Mood.HUNGRY
                else -> Mood.HAPPY
            })
            // celebration
            val moved = runCatching { Store.workoutsFor(p.id, Dates.today()).isNotEmpty() }.getOrDefault(false)
            val goalDone = runCatching { Goals.forPerson(p.id).any { Goals.progress(it).done } }.getOrDefault(false)
            val what = when {
                waterHit -> "$name reached the water goal today 💧"
                protHit -> "$name hit the protein goal today 💪"
                moved -> "$name worked out today 🏃"
                goalDone -> "$name reached a goal ✨"
                else -> null
            }
            val wasGone = celebrate.visibility != View.VISIBLE
            if (what != null) {
                val start = runCatching { Dates.startMillis(Dates.today()) }.getOrDefault(now - 86_400_000L)
                val cheered = runCatching { Nudges.sent().any { it.kind == NudgeKind.CHEER && it.at >= start } }.getOrDefault(false)
                celebrateText.text = what
                celebrateBtn.text = if (cheered) "Cheered ✓" else "Send 🎉"
                celebrateBtn.isEnabled = !cheered; celebrateBtn.alpha = if (cheered) 0.6f else 1f
                celebrate.visibility = View.VISIBLE
                if (wasGone && !first) celebrate.popIn()
            } else celebrate.visibility = View.GONE
            if (first) { first = false; pip.postDelayed({ pip.wave() }, 500L) }
        }

        fun refreshCooldowns() {
            val now = System.currentTimeMillis()
            val left = runCatching { Nudges.cooldownLeft(NudgeKind.LOVE, now) }.getOrDefault(0L)
            love.label = if (left > 0) "❤️  Sent with love · again ${inLabel(left)}" else "❤️  I love you"
            love.alpha = if (left > 0) 0.6f else 1f
            buttons.forEach { b -> b.setCooling(runCatching { Nudges.cooldownLeft(b.kind, now) }.getOrDefault(0L)) }
        }

        fun refreshSuggest() {
            val k = runCatching { Nudges.suggested() }.getOrNull()?.takeIf { runCatching { Nudges.canSend(it) }.getOrDefault(true) }
            if (k == suggestKind) return
            suggestKind = k
            stopSuggestGlow?.invoke(); stopSuggestGlow = null
            buttons.forEach { it.glow(it.kind == k) }
            if (k == null) { suggest.visibility = View.GONE; return }
            val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
            val meal = when { hour < 11 -> "breakfast"; hour < 16 -> "lunch"; else -> "dinner" }
            suggestText.text = when (k) {
                NudgeKind.MEAL -> "$name hasn't had $meal yet. Send a nudge? 🍽️"
                NudgeKind.WATER -> "$name could use some water. Send a little 💧?"
                NudgeKind.MOVE -> "$name hasn't moved much today. A gentle 🏃?"
                NudgeKind.CHEER -> "$name is doing great today. Send a cheer? 🎉"
                NudgeKind.HUG -> "Maybe $name could use a hug right now 🤗"
                NudgeKind.LOVE -> "It's a good moment to say I love you ❤️"
            }
            suggestBg.setColor(blend(pal.surface, accent(a, k), 0.12f))
            suggest.visibility = View.VISIBLE
            if (!first) suggest.popIn()
            stopSuggestGlow = suggest.glowPulse(accent(a, k), suggestBg, 1.015f, 2200L)
        }

        fun refreshRecent() {
            val all = (runCatching { Nudges.received() }.getOrDefault(emptyList()) + runCatching { Nudges.sent() }.getOrDefault(emptyList()))
                .sortedByDescending { it.at }.take(4)
            val key = all.joinToString { it.id } + (System.currentTimeMillis() / 60_000)
            if (key == lastRecentKey) return
            lastRecentKey = key
            recentRow.removeAllViews()
            if (all.isEmpty()) {
                recentRow.addView(text(a, TextStyle.CAPTION, pal.inkSoft, "No nudges yet today. Say hi to $name 👋"))
                return
            }
            val now = System.currentTimeMillis()
            all.forEachIndexed { i, n -> recentRow.addView(pill(n, now), LinearLayout.LayoutParams(-2, -2).apply { if (i > 0) leftMargin = dp(a, 6) }) }
        }

        fun pill(n: Nudge, now: Long): View {
            val mine = n.from == Flavor.ME
            val who = if (mine) "You" else nameOf(n.from)
            val c = if (mine) pal.inkSoft else tint
            return text(a, TextStyle.CAPTION, if (mine) pal.inkSoft else pal.ink, "$who sent ${n.kind.emoji} · ${ago((now - n.at).coerceAtLeast(0L))}").apply {
                setPadding(dp(a, 10), dp(a, 6), dp(a, 10), dp(a, 6))
                background = GradientDrawable().apply { cornerRadius = dpf(a, 12f); setColor(withAlpha(c, 0.12f)) }
                maxLines = 1
            }
        }
    }
}
