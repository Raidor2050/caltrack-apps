package com.raiyan.caltrack

import android.app.Activity
import android.os.Bundle
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.ScrollView
import com.raiyan.caltrack.screens.*
import com.raiyan.caltrack.ui.*

/**
 * Health Connect opens this (VIEW_PERMISSION_USAGE / HEALTH_PERMISSIONS) when someone asks why CalTrack wants
 * health data: what is read, why, and where it goes.
 */
class HealthRationaleActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        runCatching {
            val p = Theme.c(this)
            window.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(p.bg))
            val col = vcol(this).apply { setPadding(dp(this@HealthRationaleActivity, 24), dp(this@HealthRationaleActivity, 48), dp(this@HealthRationaleActivity, 24), dp(this@HealthRationaleActivity, 32)) }
            col.addView(text(this, TextStyle.TITLE, p.ink, "How CalTrack uses health data"))
            val items = listOf(
                "What's read" to "Sleep sessions, daily steps, workouts, weight and heart rate from the last two weeks, from Health Connect (where Samsung Health and Google Fit share their data). CalTrack never writes to Health Connect.",
                "Why" to "To show your sleep next to your meals and water, count workouts toward the day's calories, and keep your weight trend up to date without typing it in.",
                "Where it goes" to "It stays on this phone. Only your sleep and steps are shared, encrypted, with your partner's CalTrack app, the same way your meals and water already are. Nothing is sold or used for ads.",
                "Your choice" to "Turn any of it off in Health Connect at any time. Logging sleep by hand works without it.")
            for ((t, b) in items) {
                col.addView(text(this, TextStyle.BODY_STRONG, p.ink, t), lpMatch(18, this))
                col.addView(text(this, TextStyle.BODY, p.inkSoft, b), lpMatch(4, this))
            }
            val done = PrimaryButton(this, "Got it", null, p.plum)
            done.onClick = { finish() }
            col.addView(done, LinearLayout.LayoutParams(-1, dp(this, 54)).apply { topMargin = dp(this@HealthRationaleActivity, 24); gravity = Gravity.CENTER_HORIZONTAL })
            setContentView(ScrollView(this).apply { addView(col) })
        }.onFailure { finish() }
    }
}
