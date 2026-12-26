package com.raiyan.caltrack.engine

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import com.raiyan.caltrack.Flavor
import com.raiyan.caltrack.R
import com.raiyan.caltrack.data.MealType
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId

// Shared with the screens agent: keep these signatures (members may be added, never removed or renamed).
data class ReminderPrefs(
    var enabled: Boolean = true,
    var meals: Boolean = true,          // breakfast/lunch/dinner/snack at the meal times (inside the eating window when fasting)
    var water: Boolean = true,
    var waterEveryMin: Int = 120,       // 60..240
    var move: Boolean = true,
    var moveHour: Int = 18,             // 0..23
    var quietStart: Int = 22,           // no reminders from quietStart..quietEnd (wraps midnight)
    var quietEnd: Int = 8,
    var partnerNudges: Boolean = true,  // show a notification when the partner sends a nudge
    var fasting: Boolean = true,        // fast start/end and eating-window reminders (when fasting is on)
    var todos: Boolean = true           // "Next on your list" at the time of a to-do (own list and the shared day plan)
)

/**
 * Gentle local reminders in Pip's voice: meals at the person's meal times (skipped once logged), water every so often
 * outside quiet hours (until the day's goal is met), and a move reminder (skipped after a workout). One inexact alarm
 * at a time (no exact-alarm permission); the receiver posts and re-arms the next one.
 */
object Reminders {
    /** Activity extra on a reminder tap: "water", "log", "move", "fast", "todo" or "todo:shared". */
    const val EXTRA_OPEN = "com.raiyan.caltrack.OPEN"
    const val CH_REMINDERS = "reminders"
    const val CH_NUDGES = "nudges"
    const val ACTION_ALARM = "com.raiyan.caltrack.REMINDER"
    private const val PREFS = "caltrack_reminders"
    private const val STATE = "caltrack_reminders_state"
    private const val ALARM_REQ = 7201
    private const val NOTIF_REMINDER = 4100
    private const val NOTIF_FAST = 4101
    private const val PERM = "android.permission.POST_NOTIFICATIONS"

    fun prefs(ctx: Context): ReminderPrefs = try {
        val s = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE); val d = ReminderPrefs()
        ReminderPrefs(
            enabled = s.getBoolean("enabled", d.enabled), meals = s.getBoolean("meals", d.meals), water = s.getBoolean("water", d.water),
            waterEveryMin = s.getInt("waterEveryMin", d.waterEveryMin).coerceIn(60, 240), move = s.getBoolean("move", d.move),
            moveHour = s.getInt("moveHour", d.moveHour).coerceIn(0, 23), quietStart = s.getInt("quietStart", d.quietStart).coerceIn(0, 23),
            quietEnd = s.getInt("quietEnd", d.quietEnd).coerceIn(0, 23), partnerNudges = s.getBoolean("partnerNudges", d.partnerNudges),
            fasting = s.getBoolean("fasting", d.fasting), todos = s.getBoolean("todos", d.todos)
        )
    } catch (_: Throwable) { ReminderPrefs() }

    /** Saves and reschedules. */
    fun save(ctx: Context, p: ReminderPrefs) {
        try {
            ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putBoolean("enabled", p.enabled).putBoolean("meals", p.meals).putBoolean("water", p.water)
                .putInt("waterEveryMin", p.waterEveryMin.coerceIn(60, 240)).putBoolean("move", p.move)
                .putInt("moveHour", p.moveHour.coerceIn(0, 23)).putInt("quietStart", p.quietStart.coerceIn(0, 23))
                .putInt("quietEnd", p.quietEnd.coerceIn(0, 23)).putBoolean("partnerNudges", p.partnerNudges)
                .putBoolean("fasting", p.fasting).putBoolean("todos", p.todos).apply()
        } catch (_: Throwable) {}
        reschedule(ctx)
    }

    /** Re-arms the next alarm (call on app start, after settings change, after boot). Never throws. */
    fun reschedule(ctx: Context) {
        try {
            val app = ctx.applicationContext ?: ctx
            ensureChannels(app)
            val am = app.getSystemService(AlarmManager::class.java) ?: return
            val pi = alarmIntent(app)
            am.cancel(pi)
            val pr = prefs(app)
            Store.init(app)
            try { clearStaleTodoNotifications(app) } catch (_: Throwable) {}
            if (!pr.enabled) return
            val now = System.currentTimeMillis()
            val st = dayState(now)
            val next = nextTimes(pr, Store.person(Flavor.ME), now, ZoneId.systemDefault(), st.first, st.second, st.third)
                .firstOrNull { it.first > now + 30_000 }
            val todo = todoTimes(pr, now).firstOrNull { it.first > now + 30_000 }
            val at = listOfNotNull(next?.first, todo?.first).minOrNull() ?: return
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        } catch (_: Throwable) {}
    }

    /** True on Android 13+ when POST_NOTIFICATIONS isn't granted yet. */
    fun needsPermission(ctx: Context): Boolean = try {
        Build.VERSION.SDK_INT >= 33 && ctx.checkSelfPermission(PERM) != PackageManager.PERMISSION_GRANTED
    } catch (_: Throwable) { false }

    /** Notifications can be shown right now. */
    fun canPost(ctx: Context): Boolean = try {
        !needsPermission(ctx) && (ctx.getSystemService(NotificationManager::class.java)?.areNotificationsEnabled() ?: false)
    } catch (_: Throwable) { false }

    /** Posts a test reminder now, so the person can see what it looks like. */
    fun test(ctx: Context) {
        try {
            val app = ctx.applicationContext ?: ctx
            ensureChannels(app)
            val (title, text) = phrase("water", System.currentTimeMillis())
            post(app, CH_REMINDERS, NOTIF_REMINDER, title, text, "water", null)
        } catch (_: Throwable) {}
    }

    // ---------- pure scheduling (JVM-testable) ----------

    /** True when [minuteOfDay] is inside quiet hours (quietStart..quietEnd, wrapping midnight; equal hours = none). */
    fun isQuiet(p: ReminderPrefs, minuteOfDay: Int): Boolean {
        val m = ((minuteOfDay % 1440) + 1440) % 1440
        val s = p.quietStart.coerceIn(0, 23) * 60; val e = p.quietEnd.coerceIn(0, 23) * 60
        return when { s == e -> false; s < e -> m in s until e; else -> m >= s || m < e }
    }

    /**
     * When [p] usually has [meal] (minute of day), or null when they don't (fasting leaves it out). With fasting on, a
     * meal whose usual hour falls outside the eating window moves just inside it.
     */
    fun mealMinute(p: Person, meal: MealType): Int? {
        val base = meal.hour * 60
        val w = Fasting.window(p) ?: return base
        if (meal !in Fasting.meals(p)) return null
        if (w.contains(base)) return base
        val early = meal == MealType.BREAKFAST || meal == MealType.LUNCH
        val cand = if (early) w.startHour * 60 + 30 else ((w.endHour * 60 - 60) + 1440) % 1440
        return if (w.contains(cand)) cand else null
    }

    /** Water reminder minutes of the day: every [ReminderPrefs.waterEveryMin] from quiet hours' end, outside quiet hours. */
    fun waterMinutes(p: ReminderPrefs): List<Int> {
        val every = p.waterEveryMin.coerceIn(60, 240)
        val start = if (p.quietStart == p.quietEnd) 8 * 60 else p.quietEnd.coerceIn(0, 23) * 60
        return (1..(1440 / every)).map { (start + it * every) % 1440 }.filter { !isQuiet(p, it) }.distinct().sorted()
    }

    /**
     * The coming reminders after [nowMillis] (today and tomorrow), soonest first: (time, kind) with kind "meal:LUNCH",
     * "water" or "move". Today's logged meals, a met water goal or a workout drop today's matching reminders.
     */
    fun nextTimes(prefs: ReminderPrefs, person: Person, nowMillis: Long, zone: ZoneId = ZoneId.systemDefault(),
                  loggedMeals: Set<MealType> = emptySet(), waterMet: Boolean = false, movedToday: Boolean = false): List<Pair<Long, String>> {
        if (!prefs.enabled) return emptyList()
        val out = ArrayList<Pair<Long, String>>()
        val today = Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate()
        for (d in 0..1) {
            val date = today.plusDays(d.toLong()); val isToday = d == 0
            fun at(min: Int): Long = date.atTime(LocalTime.of(min / 60, min % 60)).atZone(zone).toInstant().toEpochMilli()
            val fixed = ArrayList<Int>()
            if (prefs.meals) for (m in Nutrition.meals(person)) {
                val mm = mealMinute(person, m) ?: continue
                if (isQuiet(prefs, mm) || (isToday && m in loggedMeals)) continue
                out.add(at(mm) to "meal:${m.name}"); fixed.add(mm)
            }
            if (prefs.move && !(isToday && movedToday)) {
                val mm = prefs.moveHour.coerceIn(0, 23) * 60
                if (!isQuiet(prefs, mm)) { out.add(at(mm) to "move"); fixed.add(mm) }
            }
            if (prefs.fasting) for ((mm, kind) in fastMinutes(person)) {
                val t = at(mm)
                // The window opening is the one reminder that comes through quiet hours.
                if (kind != FAST_OPEN && isQuiet(prefs, mm)) continue
                if (fastSkipped(person, nowMillis, kind, t)) continue
                out.add(t to kind); fixed.add(mm)
            }
            // Water stays out of the way of a meal or move reminder (20 min either side).
            if (prefs.water && !(isToday && waterMet)) for (mm in waterMinutes(prefs))
                if (fixed.none { kotlin.math.abs(it - mm) < 20 }) out.add(at(mm) to "water")
        }
        return out.filter { it.first > nowMillis }.sortedWith(compareBy<Pair<Long, String>> { it.first }.thenBy { priority(it.second) * -1 })
    }

    /** To-do reminder times for this phone's person (empty when reminders or the to-do toggle are off). */
    fun todoTimes(prefs: ReminderPrefs, nowMillis: Long, zone: ZoneId = ZoneId.systemDefault()): List<Pair<Long, String>> =
        if (!prefs.enabled || !prefs.todos) emptyList()
        else runCatching { Todos.reminderTimes(Store.todos, Flavor.ME, nowMillis, zone) { isQuiet(prefs, it) } }.getOrDefault(emptyList())

    /** Words for a to-do reminder: (title, text). */
    fun todoPhrase(t: TodoItem, use24h: Boolean): Pair<String, String> {
        val shared = t.list == Todos.SHARED
        val time = t.timeMinutes?.let { " at " + Dates.clock(it, use24h) } ?: ""
        val title = if (shared) "Next on your day plan 💞" else "Next on your list 📝"
        val text = (if (shared) "Next on your day plan: " else "Next on your list: ") + t.title + time + if (t.note.isNotBlank()) "\n" + t.note.take(200) else ""
        return title to text
    }

    private fun priority(kind: String) = when { kind.startsWith("fast:") -> 4; kind.startsWith("meal:") -> 3; kind == "move" -> 2; else -> 1 }

    const val FAST_OPEN_SOON = "fast:open30"
    const val FAST_OPEN = "fast:open"
    const val FAST_CLOSE_SOON = "fast:close30"
    const val FAST_CLOSED = "fast:closed"

    /** Fasting reminders as (minute of day, kind): 30 min before the window opens, at opening, 30 min before it closes, at closing. */
    fun fastMinutes(person: Person): List<Pair<Int, String>> {
        val w = Fasting.window(person) ?: return emptyList()
        if (w.hours >= 24) return emptyList()
        val s = w.startHour * 60; val e = w.endHour * 60
        val out = arrayListOf(s to FAST_OPEN, e to FAST_CLOSED)
        if (w.hours * 60 > 60) out.add(((e - 30) + 1440) % 1440 to FAST_CLOSE_SOON)
        if ((24 - w.hours) * 60 > 60) out.add(((s - 30) + 1440) % 1440 to FAST_OPEN_SOON)
        return out
    }

    /** A planned fasting reminder that a "Start fast now" / "End fast now" tap already made moot. */
    private fun fastSkipped(person: Person, now: Long, kind: String, t: Long): Boolean {
        val st = runCatching { Fasting.state(person, now) }.getOrNull() ?: return false
        if (!st.manual || t > st.until) return false
        return if (st.fasting) kind == FAST_CLOSE_SOON || kind == FAST_CLOSED else kind == FAST_OPEN_SOON || kind == FAST_OPEN
    }

    /** Pip's words for a reminder of [kind] ("water", "move", "meal:LUNCH"): (title, text). */
    fun phrase(kind: String, seed: Long): Pair<String, String> {
        val i = ((seed / 60_000) % 5).toInt().let { if (it < 0) -it else it }
        return when {
            kind == FAST_OPEN_SOON -> "Almost there ⏳" to listOf(
                "30 minutes until your eating window opens. Pip is cheering you on 🌟", "Half an hour to go! A glass of water helps 💧",
                "30 more minutes, superstar. Pip is setting the table 🍽️", "Nearly done! Your eating window opens in 30 minutes ✨",
                "You've got this. 30 minutes until you can eat 🐾")[i]
            kind == FAST_OPEN -> "Eating window is open 🍽️" to listOf(
                "Eating window is open! Break your fast with protein and vegetables 🥗", "You did it! Pip suggests protein and veggies first 🥚🥦",
                "Time to eat. Start gentle: protein and vegetables 🍲", "Fast complete, so proud of you! Protein and veggies first 💪",
                "Your window is open. A warm plate of protein and greens? 🥬")[i]
            kind == FAST_CLOSE_SOON -> "30 minutes left to eat 🕰️" to listOf(
                "30 minutes left in your eating window. Anything you'd like before the fast? 🍽️", "Pip's reminder: 30 minutes left to eat 🥢",
                "Half an hour of eating left. Something filling with protein? 🍗", "Eating window closes in 30 minutes. Pip packed a snack idea: yogurt or eggs 🥚",
                "30 minutes to go before your fast. Drink some water too 💧")[i]
            kind == FAST_CLOSED -> "Your fast begins 🌙" to listOf(
                "Eating window closed, your fast begins. Water, black tea and coffee are fine 💧", "Fast mode on! Pip will keep you company 🌙",
                "Eating window closed. Rest your tummy, Pip's proud of you ✨", "Your fast begins. Sip water whenever you like 💦",
                "Window closed for today. See you on the other side, superstar 🌟")[i]
            kind == "water" -> "Water time 💧" to listOf(
                "Pip thinks a glass of water would feel nice 💧", "Sip, sip, hooray! A little water break? 🥤",
                "Pip is watering the plants… and you? 🌱💧", "A few sips now and Pip does a happy wiggle 💦",
                "Hydration hug incoming! Grab a glass of water 💧")[i]
            kind == "move" -> "Let's move 🏃" to listOf(
                "Pip wants to stretch together 🤸", "A little walk? Pip's already wiggling 🐾",
                "Ten minutes of moving makes Pip so proud 🏃", "Shake it out! Pip is doing a tiny dance 💃",
                "Your legs miss you! A gentle stroll? 🌤️")[i]
            else -> {
                val m = MealType.values().firstOrNull { "meal:${it.name}" == kind } ?: MealType.LUNCH
                val name = m.label.lowercase()
                "${m.label} time ${m.emoji}" to listOf(
                    "Pip's tummy rumbled. Time for $name? 🍽️", "${m.label} o'clock! Pip saved you a seat 🥢",
                    "A cozy $name would be lovely right now 🍲", "Pip packed a little reminder: $name! 🧺",
                    "Fuel up, superstar. It's $name time ✨")[i]
            }
        }
    }

    // ---------- alarm + notifications ----------

    /** (meals logged today, water goal met, worked out today) for this phone's person. */
    private fun dayState(now: Long): Triple<Set<MealType>, Boolean, Boolean> = try {
        val me = Store.person(Flavor.ME); val day = Dates.epochDay(now)
        val water = Store.waterFor(me.id, day).sumOf { it.ml }
        Triple(Store.entriesFor(me.id, day).map { it.meal }.toSet(), water >= Nutrition.waterGoalMl(me), Store.workoutsFor(me.id, day).isNotEmpty())
    } catch (_: Throwable) { Triple(emptySet(), false, false) }

    private fun alarmIntent(ctx: Context): PendingIntent = PendingIntent.getBroadcast(ctx, ALARM_REQ,
        Intent(ctx, ReminderReceiver::class.java).setAction(ACTION_ALARM), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

    /** The alarm fired: post what's due (at most one), then re-arm. */
    internal fun onAlarm(ctx: Context) {
        val app = ctx.applicationContext ?: ctx
        try {
            Store.init(app)
            try { val me = Store.person(Flavor.ME); if (Fasting.settle(me)) Store.updatePerson(me) } catch (_: Throwable) {}
            val pr = prefs(app)
            if (pr.enabled) {
                val now = System.currentTimeMillis()
                val st = dayState(now)
                val me = Store.person(Flavor.ME)
                val sp = app.getSharedPreferences(STATE, Context.MODE_PRIVATE)
                val posted = (sp.getString("posted", "") ?: "").split(",").filter { it.isNotBlank() }
                val due = nextTimes(pr, me, now - 20 * 60_000L, ZoneId.systemDefault(), st.first, st.second, st.third)
                    .filter { it.first <= now + 2 * 60_000L && "${it.second}@${it.first}" !in posted }
                val pick = due.maxWithOrNull(compareBy<Pair<Long, String>> { priority(it.second) }.thenBy { it.first })
                if (pick != null) {
                    val lastWater = Store.waterFor(me.id, Dates.epochDay(now)).maxOfOrNull { it.timeMillis } ?: 0L
                    val skip = pick.second == "water" && now - lastWater < pr.waterEveryMin * 60_000L / 2
                    if (!skip && canPost(app)) {
                        val (title, text) = phrase(pick.second, pick.first)
                        val open = when { pick.second == "water" -> "water"; pick.second == "move" -> "move"; pick.second.startsWith("fast:") -> "fast"; else -> "log" }
                        post(app, CH_REMINDERS, if (open == "fast") NOTIF_FAST else NOTIF_REMINDER, title, text, open, null)
                    }
                    sp.edit().putString("posted", (posted + due.map { "${it.second}@${it.first}" }).takeLast(12).joinToString(",")).apply()
                }
                // To-dos come on their own (several can be due at once), each once per due time.
                try { postDueTodos(app, pr, now, sp) } catch (_: Throwable) {}
            }
        } catch (_: Throwable) {}
        try { Store.refreshWidget() } catch (_: Throwable) {}   // e.g. the widget's "Fasting · ends 12 PM" line
        reschedule(app)
    }

    private fun todoNotifId(id: String) = 6000 + (id.hashCode() and 0xfff)

    /** Takes down a to-do reminder once its item is ticked or deleted (here, or on the partner's phone via sync). */
    private fun clearStaleTodoNotifications(app: Context) {
        val sp = app.getSharedPreferences(STATE, Context.MODE_PRIVATE)
        val posted = (sp.getString("todoPosted", "") ?: "").split(",").filter { it.isNotBlank() }
        if (posted.isEmpty()) return
        val nm = app.getSystemService(NotificationManager::class.java) ?: return
        for (id in Todos.staleNotified(posted, Store.todos)) runCatching { nm.cancel(todoNotifId(id)) }
    }

    private fun postDueTodos(app: Context, pr: ReminderPrefs, now: Long, sp: android.content.SharedPreferences) {
        val posted = (sp.getString("todoPosted", "") ?: "").split(",").filter { it.isNotBlank() }
        val due = todoTimes(pr, now - 20 * 60_000L).filter { it.first <= now + 2 * 60_000L && "${it.second}@${it.first}" !in posted }.take(4)
        if (due.isEmpty()) return
        if (canPost(app)) for ((_, kind) in due) {
            val t = Store.todo(kind.removePrefix(Todos.KIND)) ?: continue
            val (title, text) = todoPhrase(t, Store.settings.use24h)
            post(app, CH_REMINDERS, todoNotifId(t.id), title, text, if (t.list == Todos.SHARED) OPEN_TODO_SHARED else OPEN_TODO, null)
        }
        sp.edit().putString("todoPosted", (posted + due.map { "${it.second}@${it.first}" }).takeLast(40).joinToString(",")).apply()
    }

    /** [EXTRA_OPEN] values for to-do taps: the to-do screen on "Mine" / on "Together". */
    const val OPEN_TODO = "todo"
    const val OPEN_TODO_SHARED = "todo:shared"

    /** Right after "Start fast now": "Your fast has started" (respects the toggles, not quiet hours: it's their own tap). */
    fun fastStarted(ctx: Context, endsAt: Long) {
        try {
            val app = ctx.applicationContext ?: ctx
            val pr = prefs(app)
            if (!pr.enabled || !pr.fasting || !canPost(app)) return
            ensureChannels(app)
            val ends = Dates.clock(Dates.minuteOfDay(endsAt), Store.settings.use24h)
            post(app, CH_REMINDERS, NOTIF_FAST, "Your fast has started ⏳", "Pip's timer is running. Your eating window opens at $ends. Water is always fine 💧", "fast", null)
        } catch (_: Throwable) {}
    }

    /** Clears a fasting notification (e.g. after "End fast now"). */
    fun cancelFast(ctx: Context) { try { ctx.getSystemService(NotificationManager::class.java)?.cancel(NOTIF_FAST) } catch (_: Throwable) {} }

    /** A nudge arrived: "Raiyan sent you ❤️" / "I love you". */
    internal fun notifyNudge(ctx: Context, n: Nudge) {
        try {
            if (!prefs(ctx).partnerNudges || !canPost(ctx)) return
            ensureChannels(ctx)
            val name = Store.people.firstOrNull { it.id == n.from }?.name?.takeIf { it.isNotBlank() } ?: n.from.replaceFirstChar { it.uppercase() }
            post(ctx, CH_NUDGES, nudgeNotifId(n.id), "$name sent you ${n.kind.emoji}", n.kind.title, null, n.id)
        } catch (_: Throwable) {}
    }

    internal fun cancelNudge(ctx: Context, id: String) {
        try { ctx.getSystemService(NotificationManager::class.java)?.cancel(nudgeNotifId(id)) } catch (_: Throwable) {}
    }

    private fun nudgeNotifId(id: String) = 5000 + (id.hashCode() and 0xfff)

    fun ensureChannels(ctx: Context) {
        try {
            val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
            if (nm.getNotificationChannel(CH_REMINDERS) == null)
                nm.createNotificationChannel(NotificationChannel(CH_REMINDERS, "Gentle reminders", NotificationManager.IMPORTANCE_DEFAULT)
                    .apply { description = "Meals, water and a little movement, in Pip's words" })
            if (nm.getNotificationChannel(CH_NUDGES) == null)
                nm.createNotificationChannel(NotificationChannel(CH_NUDGES, "Nudges from your partner", NotificationManager.IMPORTANCE_HIGH)
                    .apply { description = "Love notes, hugs and little reminders from your partner's app" })
        } catch (_: Throwable) {}
    }

    private fun post(ctx: Context, channel: String, id: Int, title: String, text: String, open: String?, nudgeId: String?) {
        try {
            val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
            val launch = (ctx.packageManager.getLaunchIntentForPackage(ctx.packageName) ?: return)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            if (open != null) launch.putExtra(EXTRA_OPEN, open)
            if (nudgeId != null) launch.putExtra(Nudges.EXTRA_NUDGE, nudgeId)
            val pi = PendingIntent.getActivity(ctx, id, launch, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            val nb = Notification.Builder(ctx, channel).setSmallIcon(R.drawable.ic_notify).setContentTitle(title).setContentText(text)
                .setStyle(Notification.BigTextStyle().bigText(text)).setContentIntent(pi).setAutoCancel(true)
                .setColor(0xFFFF7A90.toInt()).setShowWhen(true)
            nm.notify(id, nb.build())
        } catch (_: Throwable) {}
    }
}

/** The reminder alarm: posts what's due and re-arms. */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent?) {
        try {
            val pending = goAsync()
            try { Reminders.onAlarm(ctx) } finally { try { pending.finish() } catch (_: Throwable) {} }
        } catch (_: Throwable) { try { Reminders.reschedule(ctx) } catch (_: Throwable) {} }
    }
}

/** After a reboot, an app update or a clock/time-zone change: re-arm reminders and the sync jobs. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent?) {
        try {
            val app = ctx.applicationContext ?: ctx
            try { Store.init(app) } catch (_: Throwable) {}
            Reminders.reschedule(app)
            Sync.schedule(app)
        } catch (_: Throwable) {}
    }
}
