package com.raiyan.caltrack.screens

import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import com.raiyan.caltrack.Flavor
import com.raiyan.caltrack.MainActivity
import com.raiyan.caltrack.engine.*
import com.raiyan.caltrack.ui.*

/**
 * First run: hello from Pip, then (optionally) your body and goal. About a minute, no network, nothing to set up:
 * every step can be skipped, and Finish always completes with sensible defaults.
 */
object Onboarding {
    fun build(a: MainActivity, done: () -> Unit): View {
        val p = a.pal
        val me = guard("me") { Store.person(Flavor.ME) } ?: Person.defaults().first { it.id == Flavor.ME }
        val partnerName = guard("partner") { Store.person(Flavor.PARTNER).name.takeIf { it.isNotBlank() } } ?: Flavor.PARTNER.replaceFirstChar { it.uppercase() }
        val root = FrameLayout(a).apply { setBackgroundColor(p.bg) }
        val col = vcol(a)
        root.addView(col, FrameLayout.LayoutParams(-1, -1))
        EdgeToEdge.applyInsets(col, top = true, bottom = true)

        var finished = false
        fun finish(v: View) {
            if (finished) return
            finished = true
            // Whatever was typed, keep it inside sane bounds (empty or odd input falls back to defaults).
            guard("tidy profile") { Store.updatePerson(Sync.Merge.sanitizePerson(Store.person(Flavor.ME))) }
            try { Store.settings.onboarded = true } catch (_: Throwable) {}
            guard("save onboarded") { Store.updateSettings(Store.settings) }
            guard("flush") { Store.flushNow() }
            guard("haptic") { v.hapticSuccess() }
            try { done() } catch (e: Throwable) { android.util.Log.w("CalTrack", "after onboarding", e) }
        }

        // Top bar: Skip finishes right away with the defaults.
        val top = hrow(a).apply { setPadding(dp(a, 20), dp(a, 8), dp(a, 12), 0) }
        top.spacer()
        val skip = text(a, TextStyle.BODY_STRONG, p.inkSoft, "Skip").apply { setPadding(dp(a, 12), dp(a, 8), dp(a, 12), dp(a, 8)); contentDescription = "Skip setup" }
        skip.pressable(0.94f) { finish(it) }
        top.addView(skip)
        col.addView(top, LinearLayout.LayoutParams(-1, -2))

        fun page(title: String, sub: String, fill: (LinearLayout) -> Unit): View {
            val sv = SpringScrollView(a).apply { isVerticalScrollBarEnabled = false; clipToPadding = false }
            val c = vcol(a).apply { setPadding(dp(a, 20), dp(a, 12), dp(a, 20), dp(a, 24)) }
            c.add(text(a, TextStyle.HEADLINE, p.ink, title))
            c.add(text(a, TextStyle.BODY, p.inkSoft, sub), 6)
            if (guard("page content") { fill(c); true } != true)
                c.add(text(a, TextStyle.BODY, p.inkSoft, "You can fill this in later in Profiles."), 12)
            sv.addView(c, FrameLayout.LayoutParams(-1, -2))
            return sv
        }
        val hello = vcol(a).apply { gravity = Gravity.CENTER; setPadding(dp(a, 24), 0, dp(a, 24), 0) }
        val pip = MascotView(a)
        hello.addView(pip, LinearLayout.LayoutParams(dp(a, 180), dp(a, 180)))
        hello.addView(text(a, TextStyle.HEADLINE, p.ink, "Hi ${me.name}, I'm Pip").apply { gravity = Gravity.CENTER }, lpMatch(16, a))
        hello.addView(text(a, TextStyle.BODY, p.inkSoft, "I'll help you eat well, drink enough and move a little every day, alongside $partnerName. Your two apps are already connected.").apply { gravity = Gravity.CENTER }, lpMatch(8, a))
        hello.post { guard("pip hello") { pip.wave(); pip.say("Hello!") } }

        val body = page("About you", "This sets your daily calories, protein and water. Skip it to start with the defaults; you can change it any time in Profiles.") {
            ProfileScreen.personCard(a, it, me)
        }

        val pages = listOf(hello, body)
        val last = pages.size - 1
        val pager = StepPager(a, pages).apply { accent = p.coral }
        col.addView(pager, LinearLayout.LayoutParams(-1, 0, 1f))
        val btns = hrow(a).apply { setPadding(dp(a, 20), dp(a, 8), dp(a, 20), dp(a, 16)) }
        val back = PrimaryButton(a, "Back", null, p.ink, tonal = true)
        val next = PrimaryButton(a, "Next", IconKind.CHEVRON_RIGHT, p.coral)
        btns.addView(back, LinearLayout.LayoutParams(0, dp(a, 54), 1f).apply { marginEnd = dp(a, 8) })
        btns.addView(next, LinearLayout.LayoutParams(0, dp(a, 54), 2f))
        col.addView(btns, LinearLayout.LayoutParams(-1, -2))
        fun sync(i: Int) {
            back.visibility = if (i == 0) View.INVISIBLE else View.VISIBLE
            next.label = if (i >= last) "Start" else "Next"; next.invalidate()
        }
        pager.onPageChanged = { guard("page") { sync(it) } }
        back.onClick = { guard("back") { pager.prev() } }
        next.onClick = {
            val cur = guard("current") { pager.current } ?: last
            if (cur < last && guard("next") { pager.next(); true } == true) Unit else finish(next)
        }
        sync(0)
        return root
    }
}
