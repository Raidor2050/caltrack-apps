package com.raiyan.caltrack.screens

import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import com.raiyan.caltrack.Flavor
import com.raiyan.caltrack.MainActivity
import com.raiyan.caltrack.engine.Nudge
import com.raiyan.caltrack.engine.NudgeKind
import com.raiyan.caltrack.engine.Nudges
import com.raiyan.caltrack.ui.*

/**
 * Full-screen "you got a nudge" moment: floating hearts / drops / stars, Pip reacting in the sender's colour,
 * big friendly text, "Send one back". Tap anywhere (or back) to close. Several unseen nudges queue up.
 */
object NudgeOverlay {
    private val queue = ArrayList<Nudge>()
    private var current: Shown? = null
    private val shownIds = HashSet<String>()

    val isShowing: Boolean get() = current != null

    private class Shown(val a: MainActivity, val root: FrameLayout, val id: String) {
        var backCb: Any? = null
        var closing = false
    }

    /** Shows every unseen nudge from the partner (newest last, at most 4). Safe to call often. */
    fun showUnseen(a: MainActivity) {
        val list = runCatching { Nudges.unseen() }.getOrDefault(emptyList())
            .filter { it.from != Flavor.ME }.sortedBy { it.at }.takeLast(4)
        // older unseen ones beyond the last four are just marked seen
        runCatching { Nudges.unseen().filter { it.from != Flavor.ME && list.none { n -> n.id == it.id } }.forEach { Nudges.markSeen(it.id) } }
        list.forEach { enqueue(a, it) }
    }

    /** Shows one nudge by id (from a notification tap). */
    fun showById(a: MainActivity, id: String?) {
        if (id.isNullOrBlank()) { showUnseen(a); return }
        val n = runCatching { Nudges.received().firstOrNull { it.id == id } }.getOrNull()
        if (n != null) enqueue(a, n) else showUnseen(a)
    }

    private fun enqueue(a: MainActivity, n: Nudge) {
        current?.let { if (it.a !== a || !it.root.isAttachedToWindow && it.closing) current = null }
        if (n.id in shownIds || queue.any { it.id == n.id } || current?.id == n.id) return
        queue.add(n)
        if (current == null) next(a)
    }

    private fun next(a: MainActivity) {
        if (a.isFinishing || (Build.VERSION.SDK_INT >= 17 && a.isDestroyed)) { queue.clear(); return }
        val n = if (queue.isEmpty()) return else queue.removeAt(0)
        runCatching { show(a, n) }.onFailure { current = null; runCatching { Nudges.markSeen(n.id) } }
    }

    /** Close the overlay if one is up (for the activity's back handling). */
    fun handleBack(a: MainActivity): Boolean {
        val c = current ?: return false
        if (c.a !== a) return false
        dismiss(c); return true
    }

    private fun title(name: String, k: NudgeKind): String = when (k) {
        NudgeKind.LOVE -> "$name says\nI love you ❤️"
        NudgeKind.WATER -> "$name says\ndrink some water 💧"
        NudgeKind.MEAL -> "$name says\ntime to eat 🍽️"
        NudgeKind.MOVE -> "$name says\nlet's move 🏃"
        NudgeKind.CHEER -> "$name is\nproud of you 🎉"
        NudgeKind.HUG -> "$name sent you\na big hug 🤗"
    }

    private fun sub(k: NudgeKind): String = when (k) {
        NudgeKind.LOVE -> "Just a little reminder that you're loved."
        NudgeKind.WATER -> "A few sips now will feel nice."
        NudgeKind.MEAL -> "Your body will thank you for a good meal."
        NudgeKind.MOVE -> "Even a short walk counts."
        NudgeKind.CHEER -> "You're doing so well today."
        NudgeKind.HUG -> "Squeeeeze. Feel better?"
    }

    private fun show(a: MainActivity, n: Nudge) {
        Motion.sync(a)
        val pal = Theme.c(a)
        shownIds.add(n.id)
        runCatching { Nudges.markSeen(n.id) }
        val k = n.kind
        val senderName = Together.nameOf(n.from)
        val sender = runCatching { com.raiyan.caltrack.engine.Store.people.firstOrNull { it.id == n.from } }.getOrNull()
        val tint = Together.colorOf(a, sender)
        val accent = Together.accent(a, k)

        val root = FrameLayout(a).apply {
            background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(blend(pal.bg, accent, if (pal.isDark) 0.28f else 0.22f), blend(pal.bg, tint, 0.1f), pal.bg))
            isClickable = true; isFocusable = true
            alpha = 0f
        }
        val shown = Shown(a, root, n.id)
        current = shown
        val hearts = HeartsView(a)
        root.addView(hearts, FrameLayout.LayoutParams(-1, -1))

        val col = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; setPadding(dp(a, 28), 0, dp(a, 28), 0) }
        val pip = MascotView(a).apply { setTint(tint); contentDescription = "$senderName's Pip" }
        col.addView(pip, LinearLayout.LayoutParams(dp(a, 190), dp(a, 230)))
        val head = text(a, TextStyle.HEADLINE, pal.ink, title(senderName, k)).apply { gravity = Gravity.CENTER }
        col.addView(head, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(a, 8) })
        val subT = text(a, TextStyle.BODY, pal.inkSoft, sub(k)).apply { gravity = Gravity.CENTER }
        col.addView(subT, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(a, 8) })
        val ago = text(a, TextStyle.CAPTION, pal.inkSoft, Together.ago((System.currentTimeMillis() - n.at).coerceAtLeast(0L))).apply { gravity = Gravity.CENTER }
        col.addView(ago, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(a, 4) })

        val back = if (k == NudgeKind.HUG) NudgeKind.HUG else NudgeKind.LOVE
        val sendBack = PrimaryButton(a, if (back == NudgeKind.HUG) "🤗  Hug back" else "❤️  Send love back", null, pal.rose)
        sendBack.onClick = {
            Together.send(a, back, sendBack, pip) { ok -> if (ok) root.postDelayed({ dismiss(shown) }, 900L) }
        }
        col.addView(sendBack, LinearLayout.LayoutParams(-1, dp(a, 56)).apply { topMargin = dp(a, 22) })

        // a handy action for care nudges
        val action: Pair<String, () -> Unit>? = when (k) {
            NudgeKind.WATER -> "💧  Log a glass" to { a.openWater() }
            NudgeKind.MEAL -> "🍽️  Log a meal" to { LogFlow.openChooser(a) }
            NudgeKind.MOVE -> "🏃  Open Move" to { a.showTab(3) }
            else -> null
        }
        if (action != null) {
            val b = PrimaryButton(a, action.first, null, accent, tonal = true)
            b.onClick = { dismiss(shown); root.post { runCatching { action.second() } } }
            col.addView(b, LinearLayout.LayoutParams(-1, dp(a, 52)).apply { topMargin = dp(a, 10) })
        }
        val hint = text(a, TextStyle.CAPTION, pal.inkSoft, if (queue.isEmpty()) "Tap anywhere to close" else "Tap for the next one (${queue.size} more)").apply { gravity = Gravity.CENTER }
        col.addView(hint, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(a, 16) })
        root.addView(col, FrameLayout.LayoutParams(-1, -2, Gravity.CENTER))
        root.setOnClickListener { dismiss(shown) }
        root.contentDescription = title(senderName, k).replace('\n', ' ')

        val decor = a.window.decorView as ViewGroup
        decor.addView(root, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        if (Build.VERSION.SDK_INT >= 33) runCatching {
            val cb = android.window.OnBackInvokedCallback { dismiss(shown) }
            a.onBackInvokedDispatcher.registerOnBackInvokedCallback(android.window.OnBackInvokedDispatcher.PRIORITY_OVERLAY, cb)
            shown.backCb = cb
        }

        // entrance
        if (Motion.reduced) root.alpha = 1f
        else root.animate().alpha(1f).setDuration(260L).start()
        pip.popIn(60L, 30f); head.popIn(180L); subT.popIn(240L); ago.popIn(280L); sendBack.popIn(340L); hint.popIn(420L)
        root.hapticSuccess()
        root.announceForAccessibility(root.contentDescription)
        root.postDelayed({
            if (shown.closing) return@postDelayed
            Together.react(pip, k)
            hearts.rain(Together.particle(k), Together.colors(a, k), 5200L, if (k == NudgeKind.LOVE) 9f else 7f)
            val loc = IntArray(2); pip.getLocationInWindow(loc); val rl = IntArray(2); root.getLocationInWindow(rl)
            hearts.burst(loc[0] - rl[0] + pip.width / 2f, loc[1] - rl[1] + pip.height * 0.45f, Together.particle(k), Together.colors(a, k), 16)
            if (k == NudgeKind.CHEER) ConfettiView.burstFrom(a, pip, 70)
        }, 320L)
    }

    private fun dismiss(s: Shown) {
        if (s.closing) return
        s.closing = true
        val a = s.a
        if (Build.VERSION.SDK_INT >= 33) runCatching {
            (s.backCb as? android.window.OnBackInvokedCallback)?.let { a.onBackInvokedDispatcher.unregisterOnBackInvokedCallback(it) }
        }
        val done = Runnable {
            runCatching { (s.root.parent as? ViewGroup)?.removeView(s.root) }
            if (current === s) current = null
            runCatching { next(a) }
        }
        if (Motion.reduced) done.run()
        else s.root.animate().alpha(0f).scaleX(1.04f).scaleY(1.04f).setDuration(200L).withEndAction(done).start()
    }
}
