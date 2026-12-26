package com.raiyan.caltrack.screens

import android.os.Build
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import com.raiyan.caltrack.MainActivity
import com.raiyan.caltrack.engine.*
import com.raiyan.caltrack.ui.*

/** Step-by-step check of the Samsung Health / Google Fit → Health Connect → CalTrack chain, with a fix for each step. */
object HealthGuide {
    fun show(a: MainActivity) {
        val p = a.pal
        val col = vcol(a)
        col.addView(text(a, TextStyle.BODY, p.inkSoft,
            "CalTrack reads from Health Connect, Android's health hub. Samsung Health and Google Fit have to write into it first. Each step below is checked live.").apply { gravity = Gravity.CENTER })
        val steps = vcol(a)
        col.addView(steps, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(a, 8) })
        val refresh = PrimaryButton(a, "Check again", IconKind.SWAP, p.plum, tonal = true)
        col.addView(refresh, LinearLayout.LayoutParams(-1, dp(a, 52)).apply { topMargin = dp(a, 14) })
        val h = Sheet.show(a, col, "Connect your health data")

        fun link(label: String, act: () -> Unit): View = text(a, TextStyle.BODY_STRONG, p.plum, "$label →").apply {
            setPadding(dp(a, 52), dp(a, 2), 0, dp(a, 8)); pressable(0.96f) { runCatching(act) } }
        fun step(ok: Boolean?, title: String, caption: String) =
            steps.addView(listRow(a, when (ok) { true -> "✅"; false -> "⚠️"; null -> "⏳" }, title, caption, if (ok == true) p.mint else p.sun))

        /** Galaxy Fit3 (or a Galaxy Watch): band → Galaxy Wearable → Samsung Health → Health Connect → CalTrack. */
        fun fit3() {
            steps.addView(text(a, TextStyle.LABEL, p.inkSoft, "WEARING A GALAXY FIT3?"), LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(a, 16) })
            steps.addView(text(a, TextStyle.CAPTION, p.inkSoft,
                "The band can't talk to other apps directly: its data goes band → Galaxy Wearable → Samsung Health → Health Connect → CalTrack. Check each hop:"),
                LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(a, 4) })
            listOf(
                Triple("⌚", "Band connected", "Open Galaxy Wearable: the Fit3 should say Connected. Keep Bluetooth on and the band near the phone."),
                Triple("🔄", "Band synced to Samsung Health", "Open Samsung Health and pull down on Home to sync. Today's steps from the band should show there first."),
                Triple("🔗", "Samsung Health shares to Health Connect", "Health Connect → App permissions → Samsung Health → Allow all, and in Samsung Health → Settings → Health Connect, sharing on."),
                Triple("✅", "CalTrack reads it", "Come back here and tap Check again. The first sync can take a few minutes.")
            ).forEach { (e, t, c) -> steps.addView(listRow(a, e, t, c, p.sky)) }
            steps.addView(link("Open Galaxy Wearable") { if (!Health.openGalaxyWearable(a)) Snack.show(a, "Galaxy Wearable isn't on this phone. Install it from Galaxy Store or Play Store to pair the band.", "⌚") })
            steps.addView(link("Open Samsung Health") { if (!Health.openSamsungHealth(a)) Snack.show(a, "Samsung Health isn't on this phone", "⌚") })
        }

        fun render(diag: Map<String, Map<String, Int>>?, err: String?) {
            steps.removeAllViews()
            // 1. Android version
            val sdkOk = Health.sdkOk()
            step(sdkOk, "1. Android 14 or newer",
                if (sdkOk) "This phone runs Android ${Build.VERSION.RELEASE}." else
                "This phone runs Android ${Build.VERSION.RELEASE}. Reading Samsung Health needs Android 14 (One UI 6) or newer: Settings → Software update. Logging sleep by hand still works.")
            if (!sdkOk) { fit3(); return }
            // 2. Health Connect
            val avail = Health.available(a)
            step(avail, "2. Health Connect is on this phone",
                if (avail) "It's built into Android here." else "It isn't answering. Restart the phone, or check Settings → Health Connect.")
            if (!avail) return
            steps.addView(link("Open Health Connect") { if (!Health.openHome(a)) Health.openSettings(a) })
            // 3. CalTrack's access
            val n = Health.granted(a).size
            step(n == 5, "3. CalTrack may read your data", "$n of 5 kinds allowed (sleep, steps, workouts, weight, heart rate)." +
                if (n < 5) " Tap Allow, or turn them on in Health Connect → App permissions → CalTrack." else "")
            if (n < 5) {
                steps.addView(link("Allow access") { h.dismiss(); if (!Health.request(a)) Health.openSettings(a) })
                steps.addView(link("CalTrack's page in Health Connect") { Health.openSettings(a) })
            }
            if (n == 0) return
            // 4. Which apps wrote data
            val apps = diag.orEmpty().values.flatMap { it.keys }.toSortedSet()
            val samsung = "Samsung Health" in apps
            val detail = diag.orEmpty().filterValues { it.isNotEmpty() }.entries.joinToString("\n") { (type, m) ->
                "$type: " + m.entries.joinToString { (app, c) -> "$app ($c)" } }
            step(when { diag == null -> null; apps.isNotEmpty() -> true; else -> false }, "4. Apps sharing into Health Connect (last 7 days)",
                when {
                    diag == null && err == null -> "Checking…"
                    apps.isEmpty() -> "Nothing yet." + (if (err != null) " Health Connect said: $err" else "")
                    else -> detail
                })
            // 5. Samsung Health
            if (diag != null && !samsung) {
                step(false, "5. Let Samsung Health write to Health Connect",
                    "Samsung Health hasn't shared anything yet. Open Health Connect → App permissions → Samsung Health → Allow all. " +
                    "Then in Samsung Health: ☰ or ⋮ → Settings → Health Connect, and turn sharing on. New data can take a few minutes to appear.")
                steps.addView(link("Open Samsung Health") { if (!Health.openSamsungHealth(a)) Snack.show(a, "Samsung Health isn't on this phone", "⌚") })
                steps.addView(link("Open Health Connect") { if (!Health.openHome(a)) Health.openSettings(a) })
            } else if (samsung) {
                step(true, "5. Samsung Health is sharing", "Tap Check again any time. CalTrack also reads every 5 minutes while it's open.")
            }
            fit3()
        }

        render(null, null)
        fun check() {
            refresh.setLoading(true)
            Health.refresh(a, force = true) { _ ->
                Health.diagnose(a) { d, e -> refresh.setLoading(false); if (col.isAttachedToWindow) render(d, e) }
            }
        }
        refresh.onClick = { check() }
        // What Health Connect actually sent: raw records of the last 2 days, with a Copy button to send to whoever helps.
        val rawBox = vcol(a)
        val rawBtn = text(a, TextStyle.BODY_STRONG, p.inkSoft, "Details ▾").apply { setPadding(0, dp(a, 14), 0, dp(a, 6)) }
        col.addView(rawBtn); col.addView(rawBox)
        rawBtn.pressable(0.96f) {
            if (rawBox.childCount > 0) { rawBox.removeAllViews(); rawBtn.text = "Details ▾"; return@pressable }
            rawBtn.text = "Details ▴"
            rawBox.removeAllViews()
            rawBox.addView(text(a, TextStyle.CAPTION, p.inkSoft, "Reading…"))
            Health.rawLines(a, 2) { lines ->
                if (!col.isAttachedToWindow) return@rawLines
                rawBox.removeAllViews()
                val all = (lines + listOf("", "Recent reads:") + Health.log(a)).joinToString("\n")
                rawBox.addView(text(a, TextStyle.CAPTION, p.ink, all.ifEmpty { "Nothing came back." }).apply { setTextIsSelectable(true) })
                val copy = text(a, TextStyle.BODY_STRONG, p.plum, "Share details →").apply { setPadding(0, dp(a, 10), 0, dp(a, 4)) }
                copy.pressable(0.96f) {
                    runCatching {
                        a.startActivity(android.content.Intent.createChooser(android.content.Intent(android.content.Intent.ACTION_SEND)
                            .setType("text/plain").putExtra(android.content.Intent.EXTRA_TEXT, all), "Share health details"))
                    }.onFailure {
                        val cm = a.getSystemService(android.content.ClipboardManager::class.java)
                        cm?.setPrimaryClip(android.content.ClipData.newPlainText("CalTrack health details", all))
                        Snack.show(a, "Copied. Paste it in a message.", "📋")
                    }
                }
                rawBox.addView(copy)
            }
        }
        if (Health.sdkOk() && Health.available(a) && Health.granted(a).isNotEmpty()) check()
    }
}
