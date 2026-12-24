package com.raiyan.caltrack.screens

import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import com.raiyan.caltrack.Flavor
import com.raiyan.caltrack.MainActivity
import com.raiyan.caltrack.engine.*
import com.raiyan.caltrack.ui.*

/** First run: hello from Pip, your body and goal, your food needs, then pairing. About a minute. */
object Onboarding {
    fun build(a: MainActivity, done: () -> Unit): View {
        val p = a.pal
        val me = Store.person(Flavor.ME); val partner = Store.person(Flavor.PARTNER)
        val root = FrameLayout(a).apply { setBackgroundColor(p.bg) }
        val col = vcol(a)
        root.addView(col, FrameLayout.LayoutParams(-1, -1))
        EdgeToEdge.applyInsets(col, top = true, bottom = true)

        fun page(title: String, sub: String, fill: (LinearLayout) -> Unit): View {
            val sv = SpringScrollView(a).apply { isVerticalScrollBarEnabled = false; clipToPadding = false }
            val c = vcol(a).apply { setPadding(dp(a, 20), dp(a, 24), dp(a, 20), dp(a, 24)) }
            c.add(text(a, TextStyle.HEADLINE, p.ink, title))
            c.add(text(a, TextStyle.BODY, p.inkSoft, sub), 6)
            fill(c)
            sv.addView(c, FrameLayout.LayoutParams(-1, -2))
            return sv
        }
        val hello = vcol(a).apply { gravity = Gravity.CENTER; setPadding(dp(a, 24), 0, dp(a, 24), 0) }
        val pip = MascotView(a)
        hello.addView(pip, LinearLayout.LayoutParams(dp(a, 180), dp(a, 180)))
        hello.addView(text(a, TextStyle.HEADLINE, p.ink, "Hi ${me.name}, I'm Pip").apply { gravity = Gravity.CENTER }, lpMatch(16, a))
        hello.addView(text(a, TextStyle.BODY, p.inkSoft, "I'll help you eat well, drink enough and move a little every day, alongside ${partner.name}. Setup takes about a minute.").apply { gravity = Gravity.CENTER }, lpMatch(8, a))
        hello.post { pip.wave(); pip.say("Hello!") }

        val body = page("About you", "This sets your daily calories, protein and water. You can change it any time in Profiles.") { ProfileScreen.personCard(a, it, me) }
        val pair = page("You and ${partner.name}", "Your two apps sync on their own, no pairing needed. You'll see each other's progress, send little nudges and share the meal plan and grocery list.") { ProfileScreen.syncCard(a, it) }

        val pager = StepPager(a, listOf(hello, body, pair)).apply { accent = p.coral }
        col.addView(pager, LinearLayout.LayoutParams(-1, 0, 1f))
        val btns = hrow(a).apply { setPadding(dp(a, 20), dp(a, 8), dp(a, 20), dp(a, 16)) }
        val back = PrimaryButton(a, "Back", null, p.ink, tonal = true)
        val next = PrimaryButton(a, "Next", IconKind.CHEVRON_RIGHT, p.coral)
        btns.addView(back, LinearLayout.LayoutParams(0, dp(a, 54), 1f).apply { marginEnd = dp(a, 8) })
        btns.addView(next, LinearLayout.LayoutParams(0, dp(a, 54), 2f))
        col.addView(btns, LinearLayout.LayoutParams(-1, -2))
        fun sync(i: Int) {
            back.visibility = if (i == 0) View.INVISIBLE else View.VISIBLE
            next.label = if (i == 2) "Start" else "Next"; next.invalidate()
        }
        pager.onPageChanged = { sync(it) }
        back.onClick = { pager.prev() }
        next.onClick = {
            if (pager.current < 2) pager.next() else {
                Store.settings.onboarded = true; Store.updateSettings(Store.settings)
                next.hapticSuccess(); done()
            }
        }
        sync(0)
        return root
    }
}
