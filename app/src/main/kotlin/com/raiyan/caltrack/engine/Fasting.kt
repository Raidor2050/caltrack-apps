package com.raiyan.caltrack.engine

import com.raiyan.caltrack.data.MealType
import java.time.LocalDate

/** An eating window in local hours; [endHour] before [startHour] means it runs past midnight. */
data class EatWindow(val startHour: Int, val endHour: Int) {
    /** Length in hours (1..24). */
    val hours: Int get() = ((endHour - startHour + 24) % 24).let { if (it == 0) 24 else it }
    fun contains(minuteOfDay: Int): Boolean {
        val m = ((minuteOfDay % 1440) + 1440) % 1440
        val s = startHour * 60
        return ((m - s + 1440) % 1440) < hours * 60
    }
    /** Minutes from [minuteOfDay] until the window next opens (0 if open now). */
    fun minutesUntilOpen(minuteOfDay: Int): Int = if (contains(minuteOfDay)) 0 else ((startHour * 60 - minuteOfDay) % 1440 + 1440) % 1440
    /** Minutes since the window last closed (0 if open now). */
    fun minutesSinceClose(minuteOfDay: Int): Int = if (contains(minuteOfDay)) 0 else ((minuteOfDay - endHour * 60) % 1440 + 1440) % 1440
}

/**
 * Where a person is in their fasting cycle: fasting (or eating) since [since], until [until] (millis).
 * [manual] = it follows a "Start fast now" / "End fast now" tap rather than the planned window.
 */
data class FastState(val fasting: Boolean, val since: Long, val until: Long, val goalHours: Int, val manual: Boolean) {
    fun progress(now: Long): Float = if (until <= since) 0f else ((now - since).toFloat() / (until - since)).coerceIn(0f, 1f)
    fun leftMs(now: Long): Long = (until - now).coerceAtLeast(0L)
    fun elapsedMs(now: Long): Long = (now - since).coerceAtLeast(0L)
}

/** Intermittent fasting helpers (time-restricted eating). General guidance, not medical advice. */
object Fasting {
    private const val MIN = 60_000L
    private const val HOUR = 3_600_000L
    /** A tap older than this no longer steers the timer. */
    private const val MAX_MANUAL = 48 * HOUR

    fun enabled(p: Person) = p.fastEnabled

    /** The person's eating window, or null when fasting is off. */
    fun window(p: Person): EatWindow? = if (!p.fastEnabled) null else EatWindow(p.eatStartHour.coerceIn(0, 23), p.eatEndHour.coerceIn(0, 23))

    /** Planned fast length in hours (at least 1). */
    fun goalHours(p: Person): Int = window(p)?.let { (24 - it.hours).coerceIn(1, 23) } ?: 16

    private fun fmod(a: Long, b: Long): Long = ((a % b) + b) % b
    private fun fmod(a: Int, b: Int): Int = ((a % b) + b) % b
    private fun floorMin(t: Long) = t - fmod(t, MIN)
    /** The first moment after [t] when the local clock reads [hour]:00. */
    private fun nextAt(hour: Int, t: Long): Long {
        val d = fmod(hour * 60 - Dates.minuteOfDay(t), 1440).let { if (it == 0) 1440 else it }
        return floorMin(t) + d * MIN
    }
    fun nextOpenAfter(w: EatWindow, t: Long): Long = nextAt(w.startHour, t)
    fun nextCloseAfter(w: EatWindow, t: Long): Long = nextAt(w.endHour, t)

    /** The cycle from the planned window alone. */
    fun planned(p: Person, now: Long): FastState? {
        val w = window(p) ?: return null
        val m = Dates.minuteOfDay(now); val base = floorMin(now); val g = goalHours(p)
        return if (w.contains(m)) {
            val since = base - fmod(m - w.startHour * 60, 1440) * MIN
            FastState(false, since, since + w.hours * HOUR, g, false)
        } else FastState(true, base - w.minutesSinceClose(m) * MIN, base + w.minutesUntilOpen(m) * MIN, g, false)
    }

    /**
     * The cycle as it really is: a "Start fast now" tap runs until the next planned window opening, an "End fast now"
     * tap until the next planned close; after that (or with no taps) the planned window rules. Null with fasting off.
     */
    fun state(p: Person, now: Long = System.currentTimeMillis()): FastState? {
        val w = window(p) ?: return null
        val s = p.fastStartedAt; val e = p.fastEndedAt; val g = goalHours(p)
        if (s > 0L && s > e && now >= s && now - s < MAX_MANUAL) {
            val until = nextOpenAfter(w, s)
            if (now < until) return FastState(true, s, until, g, true)
        }
        if (e > 0L && e >= s && now >= e && now - e < MAX_MANUAL) {
            // Broke the fast far from the plan (e.g. late at night): a window of the usual length, then back to the plan.
            val until = nextCloseAfter(w, e).let { c -> if (c - e > (w.hours + 4) * HOUR) e + w.hours * HOUR else c }
            if (now < until) return FastState(false, e, until, g, true)
        }
        return planned(p, now)
    }

    /** True when [p] may eat now (always true with fasting off). */
    fun isOpen(p: Person, nowMillis: Long = System.currentTimeMillis()): Boolean = state(p, nowMillis)?.fasting != true

    /** Is [meal] (at its usual hour) inside the window? Always true with fasting off. */
    fun mealOpen(p: Person, meal: MealType): Boolean = meal in meals(p)

    /**
     * Meals that fit the window: breakfast only if the window opens before 11, lunch if it overlaps 11–16,
     * a snack if it's open at 4–5 PM, dinner if it's open at 5, 7 or 8 PM. Never empty.
     */
    fun meals(p: Person): List<MealType> {
        val w = window(p) ?: return MealType.values().toList()
        if (w.hours >= 20) return MealType.values().toList()
        val overlapsLunch = (11 * 60 until 16 * 60 step 30).any { w.contains(it) }
        val out = MealType.values().filter { m ->
            when (m) {
                MealType.BREAKFAST -> w.startHour < 11 && w.contains(w.startHour * 60)
                MealType.LUNCH -> overlapsLunch
                MealType.SNACK -> w.contains(16 * 60) || w.contains(17 * 60)
                MealType.DINNER -> w.contains(17 * 60) || w.contains(19 * 60) || w.contains(20 * 60)
            }
        }
        return out.ifEmpty { listOf(MealType.LUNCH) }
    }

    /** "Eating window opens at 12 PM" / "Window open until 8 PM" / "Fasting · 14 h so far"; "" when fasting is off. */
    fun status(p: Person, now: Long = System.currentTimeMillis(), use24h: Boolean = Store.settings.use24h): String {
        val st = state(p, now) ?: return ""
        if (!st.fasting) return "Window open until ${Dates.clock(Dates.minuteOfDay(st.until), use24h)}"
        if (st.until - now <= 120 * MIN) return "Eating window opens at ${Dates.clock(Dates.minuteOfDay(st.until), use24h)}"
        val h = st.elapsedMs(now) / HOUR
        return if (h < 1) (if (st.manual) "Fasting · just started" else "Fasting · window just closed") else "Fasting · $h h so far"
    }

    /** Hours fasted so far (0 while the window is open). */
    fun hoursFasted(p: Person, now: Long = System.currentTimeMillis()): Int =
        state(p, now)?.takeIf { it.fasting }?.let { (it.elapsedMs(now) / HOUR).toInt() } ?: 0

    /** 0..1 progress through the current fast (or through the open window), for a ring. */
    fun progress(p: Person, now: Long = System.currentTimeMillis()): Float = state(p, now)?.progress(now) ?: 0f

    // ---------- taps (mutate [p]; the caller saves it with Store.updatePerson) ----------

    /** "Start fast now": the fast counts from [now]. */
    fun startNow(p: Person, now: Long = System.currentTimeMillis()) {
        settle(p, now)
        p.fastStartedAt = now
    }

    /** "End fast now": records the fast that's running (if it lasted at least an hour) and opens eating from [now]. */
    fun endNow(p: Person, now: Long = System.currentTimeMillis()): FastRecord? {
        settle(p, now)
        val st = state(p, now)
        var rec: FastRecord? = null
        if (st != null && st.fasting && now - st.since >= HOUR) {
            rec = FastRecord(st.since, now, st.goalHours)
            p.fastLog = addRecord(p.fastLog, rec)
        }
        if (p.fastStartedAt >= now) p.fastStartedAt = now - 1
        p.fastEndedAt = now
        return rec
    }

    /** A fast that was started with a tap and ran to the planned opening without an "End" tap: records it. True if [p] changed. */
    fun settle(p: Person, now: Long = System.currentTimeMillis()): Boolean {
        val w = window(p) ?: return false
        val s = p.fastStartedAt
        if (s <= 0L || s <= p.fastEndedAt || now - s >= MAX_MANUAL * 2) return false
        val until = nextOpenAfter(w, s)
        if (now < until) return false
        p.fastLog = addRecord(p.fastLog, FastRecord(s, until, goalHours(p)))
        p.fastEndedAt = until
        return true
    }

    /** [list] with [r] added (replacing any record it overlaps), oldest first, at most [FastRecord.KEEP]. */
    fun addRecord(list: List<FastRecord>, r: FastRecord): List<FastRecord> =
        (list.filter { it.end <= r.start || it.start >= r.end } + r).sortedBy { it.start }.takeLast(FastRecord.KEEP)

    /** The newest [n] fasts, newest first. */
    fun recent(p: Person, n: Int = 7): List<FastRecord> = p.fastLog.sortedByDescending { it.end }.take(n)

    /** Fasts in a row that met their goal, newest backwards (a gap of more than 36 h between fasts breaks it). */
    fun streak(p: Person, now: Long = System.currentTimeMillis()): Int {
        val list = p.fastLog.sortedByDescending { it.end }
        if (list.isEmpty() || now - list[0].end > 48 * HOUR) return 0
        var n = 0; var prevStart = Long.MAX_VALUE
        for (r in list) {
            if (!r.met || (prevStart != Long.MAX_VALUE && prevStart - r.end > 36 * HOUR)) break
            n++; prevStart = r.start
        }
        return n
    }

    /** "14:32:10" (h:mm:ss) for a timer. */
    fun hms(ms: Long): String {
        val t = (ms.coerceAtLeast(0L) / 1000)
        val h = t / 3600; val m = (t / 60) % 60; val sec = t % 60
        return "$h:" + (if (m < 10) "0" else "") + m + ":" + (if (sec < 10) "0" else "") + sec
    }

    /** "3 h 10 min" / "45 min". */
    fun span(ms: Long): String {
        val mins = (ms.coerceAtLeast(0L) + 59_999L) / MIN
        val h = mins / 60; val m = mins % 60
        return when { h == 0L -> "$m min"; m == 0L -> "$h h"; else -> "$h h $m min" }
    }

    /** "Afra is fasting · 3 h left" / "Afra's eating window · 2 h left"; null with fasting off. */
    fun partnerLine(p: Person, now: Long = System.currentTimeMillis()): String? {
        val st = state(p, now) ?: return null
        val left = span(st.leftMs(now))
        return if (st.fasting) "${p.name} is fasting · $left left" else "${p.name}'s eating window · $left left"
    }
}

/** Cheat days (per person, by weekday). */
object Cheat {
    fun dayOfWeek(epochDay: Long): Int = LocalDate.ofEpochDay(epochDay).dayOfWeek.value
    fun isCheatDay(p: Person, epochDay: Long): Boolean = dayOfWeek(epochDay) in p.cheatDays
    fun isCheatMealDay(p: Person, epochDay: Long): Boolean = dayOfWeek(epochDay) in p.cheatMealDays && !isCheatDay(p, epochDay)
    /** A household cheat day: a cheat day for everyone in [people] (and at least two people). */
    fun isSharedCheatDay(people: Collection<Person>, epochDay: Long): Boolean =
        people.size > 1 && people.all { isCheatDay(it, epochDay) }
    /** Cheat days of [p] within [days]. */
    fun count(p: Person, days: LongRange): Int = days.count { isCheatDay(p, it) }
    fun dayName(dow: Int): String = java.time.DayOfWeek.of(dow.coerceIn(1, 7)).getDisplayName(java.time.format.TextStyle.FULL, java.util.Locale.ENGLISH)
}

/** Cheat-day cook-offs: each person cooks a dish and rates the other's 1–5 stars. */
object CookOffs {

    fun all(): List<CookOff> = Store.cookOffs.sortedByDescending { it.epochDay }
    fun forDay(epochDay: Long): CookOff? = Store.cookOffs.firstOrNull { it.epochDay == epochDay }
    fun today(): CookOff? = forDay(Dates.today())

    /** Today's cook-off, created (unsaved) if there isn't one yet. */
    fun todayOrNew(): CookOff = today() ?: CookOff(Dates.today())

    fun setDish(epochDay: Long, personId: String, dish: String) {
        val c = forDay(epochDay) ?: CookOff(epochDay)
        if (dish.isBlank()) c.dishes.remove(personId) else c.dishes[personId] = dish.trim()
        Store.updateCookOff(c)
    }

    /** [raterId] gives [stars] (1..5) to the other person's dish. */
    fun rate(epochDay: Long, raterId: String, stars: Int) {
        val c = forDay(epochDay) ?: CookOff(epochDay)
        if (stars in 1..5) c.ratings[raterId] = stars else c.ratings.remove(raterId)
        Store.updateCookOff(c)
    }

    /** Stars [personId] received that day (the other person's rating), or null. */
    fun received(c: CookOff, personId: String): Int? {
        val others = c.ratings.filterKeys { it != personId }.values
        return if (others.isEmpty()) null else others.maxOrNull()
    }

    /** The winner of [c], or null for a tie or while someone hasn't rated yet. */
    fun winner(c: CookOff): String? {
        val ids = (c.dishes.keys + c.ratings.keys).toSet()
        if (ids.size < 2 || c.ratings.size < 2) return null
        val got = ids.associateWith { received(c, it) ?: return null }
        val best = got.values.maxOrNull() ?: return null
        val top = got.filterValues { it == best }.keys
        return if (top.size == 1) top.first() else null
    }

    /** Wins per person over all cook-offs (ties count for neither). Everyone in Store.people is listed. */
    fun scoreboard(list: Collection<CookOff> = Store.cookOffs): Map<String, Int> {
        val out = LinkedHashMap<String, Int>()
        Store.people.forEach { out[it.id] = 0 }
        for (c in list) winner(c)?.let { out[it] = (out[it] ?: 0) + 1 }
        return out
    }
}
