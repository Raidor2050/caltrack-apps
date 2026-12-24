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

/** Intermittent fasting helpers (time-restricted eating). General guidance, not medical advice. */
object Fasting {

    fun enabled(p: Person) = p.fastEnabled

    /** The person's eating window, or null when fasting is off. */
    fun window(p: Person): EatWindow? = if (!p.fastEnabled) null else EatWindow(p.eatStartHour.coerceIn(0, 23), p.eatEndHour.coerceIn(0, 23))

    /** True when [p] may eat now (always true with fasting off). */
    fun isOpen(p: Person, nowMillis: Long = System.currentTimeMillis()): Boolean =
        window(p)?.contains(Dates.minuteOfDay(nowMillis)) ?: true

    /** Is [meal] (at its usual hour) inside the window? Always true with fasting off. */
    fun mealOpen(p: Person, meal: MealType): Boolean = meal in meals(p)

    /**
     * Meals that fit the window: breakfast only if the window opens before 11, lunch if it overlaps 11–16,
     * a snack if it's at least 6 h long, dinner if it closes after 4 PM. Never empty.
     */
    fun meals(p: Person): List<MealType> {
        val w = window(p) ?: return MealType.values().toList()
        if (w.hours >= 20) return MealType.values().toList()
        val overlapsLunch = (11 * 60 until 16 * 60 step 30).any { w.contains(it) }
        val out = MealType.values().filter { m ->
            when (m) {
                MealType.BREAKFAST -> w.startHour < 11 && w.contains(w.startHour * 60)
                MealType.LUNCH -> overlapsLunch
                MealType.SNACK -> w.hours >= 6
                MealType.DINNER -> w.contains(17 * 60) || w.contains(19 * 60) || w.contains(20 * 60)
            }
        }
        return out.ifEmpty { listOf(MealType.LUNCH) }
    }

    /** "Eating window opens at 12 PM" / "Window open until 8 PM" / "Fasting · 14 h so far"; "" when fasting is off. */
    fun status(p: Person, now: Long = System.currentTimeMillis(), use24h: Boolean = Store.settings.use24h): String {
        val w = window(p) ?: return ""
        val m = Dates.minuteOfDay(now)
        if (w.contains(m)) return "Window open until ${Dates.clock(w.endHour * 60, use24h)}"
        val toOpen = w.minutesUntilOpen(m)
        if (toOpen <= 120) return "Eating window opens at ${Dates.clock(w.startHour * 60, use24h)}"
        val h = w.minutesSinceClose(m) / 60
        return if (h < 1) "Fasting · window just closed" else "Fasting · $h h so far"
    }

    /** Hours fasted so far (0 while the window is open). */
    fun hoursFasted(p: Person, now: Long = System.currentTimeMillis()): Int =
        window(p)?.minutesSinceClose(Dates.minuteOfDay(now))?.div(60) ?: 0

    /** 0..1 progress through the current fast (or through the open window), for a ring. */
    fun progress(p: Person, now: Long = System.currentTimeMillis()): Float {
        val w = window(p) ?: return 0f
        val m = Dates.minuteOfDay(now)
        return if (w.contains(m)) (((m - w.startHour * 60 + 1440) % 1440) / (w.hours * 60f)).coerceIn(0f, 1f)
        else (w.minutesSinceClose(m) / ((24 - w.hours) * 60f)).coerceIn(0f, 1f)
    }
}

/** Cheat days (per person, by weekday). */
object Cheat {
    fun dayOfWeek(epochDay: Long): Int = LocalDate.ofEpochDay(epochDay).dayOfWeek.value
    fun isCheatDay(p: Person, epochDay: Long): Boolean = dayOfWeek(epochDay) in p.cheatDays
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
