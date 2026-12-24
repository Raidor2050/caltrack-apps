package com.raiyan.caltrack.engine

import org.json.JSONObject
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** One sleep: bed time to wake time. [quality] 1..5, 0 = not rated. [source] "manual" | "health" (Health Connect). */
data class SleepEntry(
    var id: String = newId(), var personId: String, var startMillis: Long, var endMillis: Long,
    var quality: Int = 0, var source: String = "manual"
) {
    fun toJson(): JSONObject = JSONObject().put("id", id).put("personId", personId).put("start", startMillis).put("end", endMillis)
        .put("q", quality).put("src", source)
    companion object {
        fun fromJson(o: JSONObject) = SleepEntry(o.getString("id"), o.getString("personId"), o.getLong("start"), o.getLong("end"),
            o.optInt("q", 0).coerceIn(0, 5), if (o.optString("src") == "health") "health" else "manual")
    }
}

/** Steps (and the day's average heart rate, 0 = unknown) for one person on one day, from Health Connect. */
data class StepsDay(var personId: String, var epochDay: Long, var steps: Int, var avgHeartRate: Int = 0) {
    fun toJson(): JSONObject = JSONObject().put("personId", personId).put("day", epochDay).put("steps", steps).put("hr", avgHeartRate)
    companion object {
        fun fromJson(o: JSONObject) = StepsDay(o.getString("personId"), o.getLong("day"), o.optInt("steps").coerceIn(0, 200_000), o.optInt("hr").coerceIn(0, 250))
    }
}

/** Pure sleep maths. A night belongs to the day you woke up (Tuesday's night = Monday 23:00 → Tuesday 07:00). */
object Sleep {
    const val DEFAULT_GOAL_MIN = 480
    const val MAX_MS = 20 * 3_600_000L
    private const val MIN_MS = 60_000L

    fun valid(startMillis: Long, endMillis: Long): Boolean = endMillis - startMillis in MIN_MS..MAX_MS
    fun minutes(e: SleepEntry): Int = if (valid(e.startMillis, e.endMillis)) ((e.endMillis - e.startMillis) / 60_000L).toInt() else 0
    fun nightOf(e: SleepEntry): Long = Dates.epochDay(e.endMillis)

    /** Bed and wake times for the night that ends on [wakeDay]. A bed time later than the wake time is the evening before. */
    fun bedWake(wakeDay: Long, bedMinute: Int, wakeMinute: Int): Pair<Long, Long> {
        val wake = Dates.at(wakeDay, wakeMinute / 60, wakeMinute % 60)
        val bedDay = if (bedMinute >= wakeMinute) wakeDay - 1 else wakeDay
        return Dates.at(bedDay, bedMinute / 60, bedMinute % 60) to wake
    }

    /** Minutes asleep per night for [personId]. Overlapping sessions (a phone and a watch, or manual + imported) count once. */
    fun minutesByNight(entries: List<SleepEntry>, personId: String): Map<Long, Int> {
        val byNight = HashMap<Long, MutableList<SleepEntry>>()
        for (e in entries) if (e.personId == personId && valid(e.startMillis, e.endMillis)) byNight.getOrPut(nightOf(e)) { ArrayList() }.add(e)
        val out = HashMap<Long, Int>()
        for ((night, list) in byNight) {
            list.sortBy { it.startMillis }
            var total = 0L; var s = list[0].startMillis; var en = list[0].endMillis
            for (i in 1 until list.size) {
                val x = list[i]
                if (x.startMillis <= en) en = max(en, x.endMillis) else { total += en - s; s = x.startMillis; en = x.endMillis }
            }
            total += en - s
            out[night] = (total / 60_000L).toInt()
        }
        return out
    }

    /** Last night (woke today), else the night before; null if neither has any sleep. */
    fun lastNight(entries: List<SleepEntry>, personId: String, today: Long = Dates.today()): Pair<Long, Int>? {
        val m = minutesByNight(entries, personId)
        return m[today]?.let { today to it } ?: m[today - 1]?.let { (today - 1) to it }
    }

    /** Hours per night for the [days] nights ending [today], oldest first (0 = nothing logged). */
    fun hoursSeries(entries: List<SleepEntry>, personId: String, today: Long = Dates.today(), days: Int = 7): List<Float> {
        val m = minutesByNight(entries, personId)
        return (days - 1 downTo 0).map { (m[today - it] ?: 0) / 60f }
    }

    /** Average minutes over the nights with any sleep among the [days] nights ending [today]; null if none. */
    fun averageMinutes(entries: List<SleepEntry>, personId: String, today: Long = Dates.today(), days: Int = 7): Int? {
        val m = minutesByNight(entries, personId)
        val vals = (0 until days).mapNotNull { m[today - it] }
        return if (vals.isEmpty()) null else vals.average().roundToInt()
    }

    /** How much of the shorter of two sessions they share (0..1). */
    fun overlapShare(a: SleepEntry, b: SleepEntry): Float {
        val shared = min(a.endMillis, b.endMillis) - max(a.startMillis, b.startMillis)
        if (shared <= 0) return 0f
        val shorter = min(a.endMillis - a.startMillis, b.endMillis - b.startMillis).coerceAtLeast(1L)
        return shared.toFloat() / shorter
    }

    /**
     * Imported sessions that are new: not already stored (same id, the same start/end within a minute, or mostly
     * overlapping a session already there, e.g. one logged by hand) and not duplicated within [incoming] itself.
     */
    fun newImports(existing: List<SleepEntry>, incoming: List<SleepEntry>): List<SleepEntry> {
        val out = ArrayList<SleepEntry>()
        val ids = existing.mapTo(HashSet()) { it.id }
        for (e in incoming.sortedBy { it.startMillis }) {
            if (!valid(e.startMillis, e.endMillis) || e.id in ids) continue
            fun dup(x: SleepEntry) = x.personId == e.personId &&
                ((kotlin.math.abs(x.startMillis - e.startMillis) < 60_000L && kotlin.math.abs(x.endMillis - e.endMillis) < 60_000L) || overlapShare(x, e) > 0.5f)
            if (existing.any(::dup) || out.any(::dup)) continue
            out.add(e); ids.add(e.id)
        }
        return out
    }

    /** "7 h 30 m", "45 m". */
    fun label(minutes: Int): String {
        val m = minutes.coerceAtLeast(0)
        return if (m < 60) "$m m" else if (m % 60 == 0) "${m / 60} h" else "${m / 60} h ${m % 60} m"
    }

    /** A short, kind line about last night against the goal. */
    fun verdict(minutes: Int?, goalMin: Int): String = when {
        minutes == null -> "No sleep logged for last night yet."
        minutes >= goalMin -> "Goal reached. Well rested! 🌙"
        minutes >= goalMin - 60 -> "Nearly there, ${label(goalMin - minutes)} short of your goal."
        minutes >= 300 -> "A short night. Go easy on yourself today, and try an earlier bedtime."
        else -> "Very little sleep. Drink water, eat regular meals and rest when you can."
    }

    /** Partner merge: per-person rows from [fromMillis] on are replaced by what their phone sent. */
    fun replaceFor(list: MutableList<SleepEntry>, personId: String, fromMillis: Long, incoming: List<SleepEntry>) {
        list.removeAll { it.personId == personId && it.endMillis >= fromMillis }
        list.addAll(incoming.filter { it.personId == personId && it.endMillis >= fromMillis && valid(it.startMillis, it.endMillis) }.distinctBy { it.id })
        list.sortBy { it.startMillis }
    }

    fun replaceSteps(list: MutableList<StepsDay>, personId: String, fromDay: Long, incoming: List<StepsDay>) {
        list.removeAll { it.personId == personId && it.epochDay >= fromDay }
        list.addAll(incoming.filter { it.personId == personId && it.epochDay >= fromDay }.distinctBy { it.epochDay })
        list.sortBy { it.epochDay }
    }

    /** Sets one person's days from an import; a day with 0 steps and no heart rate is left as it was. */
    fun upsertSteps(list: MutableList<StepsDay>, incoming: List<StepsDay>) {
        for (s in incoming) {
            if (s.steps <= 0 && s.avgHeartRate <= 0) continue
            val i = list.indexOfFirst { it.personId == s.personId && it.epochDay == s.epochDay }
            if (i >= 0) list[i] = s else list.add(s)
        }
        list.sortBy { it.epochDay }
    }
}
