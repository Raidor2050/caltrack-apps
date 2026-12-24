package com.raiyan.caltrack.engine

import android.content.Context

// CONTRACT STUB (owner: sync agent). Signatures shared with the screens agent: keep them.
data class ReminderPrefs(
    var enabled: Boolean = true,
    var meals: Boolean = true,          // breakfast/lunch/dinner/snack at the meal times (inside the eating window when fasting)
    var water: Boolean = true,
    var waterEveryMin: Int = 120,       // 60..240
    var move: Boolean = true,
    var moveHour: Int = 18,             // 0..23
    var quietStart: Int = 22,           // no reminders from quietStart..quietEnd (wraps midnight)
    var quietEnd: Int = 8,
    var partnerNudges: Boolean = true   // show a notification when the partner sends a nudge
)

object Reminders {
    fun prefs(ctx: Context): ReminderPrefs = ReminderPrefs()
    /** Saves and reschedules. */
    fun save(ctx: Context, p: ReminderPrefs) {}
    /** Re-arms the next alarms (call on app start, after settings change, after boot). Never throws. */
    fun reschedule(ctx: Context) {}
    /** True on Android 13+ when POST_NOTIFICATIONS isn't granted yet. */
    fun needsPermission(ctx: Context): Boolean = false
    /** Posts a test reminder now, so the person can see what it looks like. */
    fun test(ctx: Context) {}
}
