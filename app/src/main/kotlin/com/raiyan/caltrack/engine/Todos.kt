package com.raiyan.caltrack.engine

import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/**
 * One to-do. [list] is "raiyan", "afra" (each person's own list, edited only on their phone and synced wholesale) or
 * [Todos.SHARED] ("Our day plan", edited on both phones and merged item by item, last writer wins by [updatedAt]).
 * A delete is a tombstone ([deleted]) so it syncs; tombstones are pruned after [Todos.TOMBSTONE_MS].
 */
data class TodoItem(
    val id: String = newId(),
    val list: String,
    val title: String,
    val note: String = "",
    val epochDay: Long? = null,
    /** Minutes after local midnight (0..1439), only meaningful with [epochDay]. */
    val timeMinutes: Int? = null,
    val done: Boolean = false,
    val doneBy: String? = null,
    /** Who added it ("raiyan" / "afra"). */
    val by: String = "",
    val updatedAt: Long = System.currentTimeMillis(),
    val deleted: Boolean = false,
    /** When it was first added; keeps the order on screen stable when it's ticked or edited (older data: [updatedAt]). */
    val createdAt: Long = updatedAt
) {
    fun toJson(): JSONObject = JSONObject().put("id", id).put("list", list).put("title", title).put("note", note)
        .put("day", epochDay ?: JSONObject.NULL).put("time", timeMinutes ?: JSONObject.NULL)
        .put("done", done).put("doneBy", doneBy ?: JSONObject.NULL).put("by", by)
        .put("upd", updatedAt).put("del", deleted).put("made", createdAt)

    companion object {
        /** Null for anything unusable; values are clamped to sane bounds (synced data is untrusted). */
        fun fromJson(o: JSONObject): TodoItem? {
            val id = o.optString("id", "").trim().take(80)
            val list = o.optString("list", "")
            if (id.isEmpty() || list !in Todos.LISTS) return null
            val deleted = o.optBoolean("del", false)
            val title = o.optString("title", "").trim().take(Todos.MAX_TITLE)
            if (title.isEmpty() && !deleted) return null
            val day = if (o.has("day") && !o.isNull("day")) o.optLong("day").takeIf { it in 0..200_000 } else null
            val time = if (day != null && o.has("time") && !o.isNull("time")) o.optInt("time", -1).takeIf { it in 0..1439 } else null
            val upd = o.optLong("upd", 0L).coerceAtLeast(0L)
            return TodoItem(
                id = id, list = list, title = title, note = o.optString("note", "").trim().take(Todos.MAX_NOTE),
                epochDay = day, timeMinutes = time, done = o.optBoolean("done", false),
                doneBy = o.optStringOrNull("doneBy")?.takeIf { it.isNotBlank() }?.take(20), by = o.optString("by", "").take(20),
                updatedAt = upd, deleted = deleted, createdAt = o.optLong("made", upd).takeIf { it > 0L } ?: upd
            )
        }
    }
}

/** Pure to-do logic: grouping, the next item, reminder times and the sync merge (JVM-testable). */
object Todos {
    const val SHARED = "shared"
    val LISTS = setOf("raiyan", "afra", SHARED)
    const val MAX_TITLE = 200
    const val MAX_NOTE = 1000
    const val TOMBSTONE_MS = 30L * 86_400_000L
    /** Done items stay this long after they were ticked, then go (keeps the file and snapshot small). */
    const val DONE_KEEP_MS = 60L * 86_400_000L
    const val MAX_ITEMS = 600
    /** Notification kind prefix: "todo:<id>". */
    const val KIND = "todo:"

    data class Group(val label: String, val items: List<TodoItem>)

    /** Live (not deleted) items of [list]. */
    fun visible(all: List<TodoItem>, list: String): List<TodoItem> = all.filter { it.list == list && !it.deleted }

    /** When [t] is due, or null without a day. An item with a day but no time counts at the end of that day. */
    fun dueAt(t: TodoItem, zone: ZoneId = ZoneId.systemDefault()): Long? {
        val d = t.epochDay ?: return null
        val m = t.timeMinutes ?: 1439
        return LocalDate.ofEpochDay(d).atTime(LocalTime.of(m / 60, m % 60)).atZone(zone).toInstant().toEpochMilli()
    }

    /** Open first, then by day and time (untimed last), then in the order they were added: a tick or an edit never reshuffles. */
    private val order = compareBy<TodoItem>({ it.done }, { it.epochDay ?: Long.MAX_VALUE }, { it.timeMinutes ?: 1440 }, { it.createdAt }, { it.id })

    /**
     * Groups for the screen: "Earlier" (past days: what's still open, plus what was ticked today so a tick can be undone),
     * "Today", "Tomorrow", "Later", "No date". Inside a group: open items first, then by day and time (untimed last).
     */
    fun groups(items: List<TodoItem>, today: Long, todayStartMillis: Long = Dates.startMillis(today)): List<Group> {
        val live = items.filter { !it.deleted }
        if (live.isEmpty()) return emptyList()
        val out = ArrayList<Group>()
        fun add(label: String, f: (TodoItem) -> Boolean) { val g = live.filter(f).sortedWith(order); if (g.isNotEmpty()) out.add(Group(label, g)) }
        add("Earlier") { it.epochDay != null && it.epochDay < today && (!it.done || it.updatedAt >= todayStartMillis) }
        add("Today") { it.epochDay == today }
        add("Tomorrow") { it.epochDay == today + 1 }
        add("Later") { it.epochDay != null && it.epochDay > today + 1 }
        add("No date") { it.epochDay == null }
        return out
    }

    /**
     * The next upcoming open item: the soonest one due from [graceMin] minutes ago on (so a just-due item still shows),
     * an untimed item counting at the end of its day. Items in the past or without a day are never "next".
     */
    fun next(items: List<TodoItem>, nowMillis: Long, zone: ZoneId = ZoneId.systemDefault(), graceMin: Int = 15): TodoItem? =
        items.asSequence().filter { !it.deleted && !it.done && it.epochDay != null }
            .mapNotNull { t -> dueAt(t, zone)?.let { t to it } }
            .filter { it.second >= nowMillis - graceMin * 60_000L }
            .minWithOrNull(compareBy<Pair<TodoItem, Long>> { it.second }.thenBy { it.first.timeMinutes == null })?.first

    /** Open items for [today]. */
    fun leftToday(items: List<TodoItem>, today: Long): Int = items.count { !it.deleted && !it.done && it.epochDay == today }

    /**
     * Reminder times after [nowMillis] for this phone's person [me]: their own list and the shared list, open items with
     * a day and a time. Quiet hours ([quiet], minute of day -> true) skip only shared items the partner added; what [me]
     * scheduled inside quiet hours was on purpose and still comes. Returns (time, "todo:<id>"), soonest first.
     */
    fun reminderTimes(items: List<TodoItem>, me: String, nowMillis: Long, zone: ZoneId = ZoneId.systemDefault(),
                      quiet: (Int) -> Boolean = { false }): List<Pair<Long, String>> =
        items.asSequence().filter { !it.deleted && !it.done && it.timeMinutes != null && it.epochDay != null && (it.list == me || it.list == SHARED) }
            .filter { !(it.list == SHARED && it.by.isNotEmpty() && it.by != me && quiet(it.timeMinutes!!)) }
            .mapNotNull { t -> dueAt(t, zone)?.let { it to KIND + t.id } }
            .filter { it.first > nowMillis }
            .sortedBy { it.first }.toList()

    /**
     * True when [a] beats [b] in the shared merge: the newer edit wins. An exact tie (same millisecond on both phones) is
     * settled the same way on both phones, so they never disagree: a delete, then a tick, then the text.
     */
    fun wins(a: TodoItem, b: TodoItem): Boolean = when {
        a.updatedAt != b.updatedAt -> a.updatedAt > b.updatedAt
        a.deleted != b.deleted -> a.deleted
        a.done != b.done -> a.done
        else -> a.toJson().toString() > b.toJson().toString()
    }

    /** Last writer wins per item (by updatedAt, see [wins]). Items only one side has are kept. Then [prune]. */
    fun mergeShared(ours: List<TodoItem>, theirs: List<TodoItem>, now: Long): List<TodoItem> {
        val byId = LinkedHashMap<String, TodoItem>()
        ours.filter { it.list == SHARED }.forEach { o -> val e = byId[o.id]; if (e == null || wins(o, e)) byId[o.id] = o }
        for (t in theirs) {
            if (t.list != SHARED) continue
            val o = byId[t.id]
            if (o == null || wins(t, o)) byId[t.id] = t
        }
        return prune(byId.values.toList(), now)
    }

    /** The partner's own list, taken wholesale from their phone (null = an older app that didn't send it: keep ours). */
    fun replacePartner(all: List<TodoItem>, partner: String, incoming: List<TodoItem>?): List<TodoItem> {
        if (incoming == null || partner == SHARED) return all
        return all.filter { it.list != partner } + incoming.filter { it.list == partner && !it.deleted }.distinctBy { it.id }
    }

    /**
     * Drops tombstones older than 30 days and done items ticked over 60 days ago; caps the total. Over the cap the oldest
     * tombstones go first, then the oldest done items, and open items only last.
     */
    fun prune(items: List<TodoItem>, now: Long): List<TodoItem> {
        val kept = items.filter { t ->
            when { t.deleted -> now - t.updatedAt < TOMBSTONE_MS; t.done -> now - t.updatedAt < DONE_KEEP_MS; else -> true }
        }
        if (kept.size <= MAX_ITEMS) return kept
        val drop = kept.sortedWith(compareBy<TodoItem>({ !it.deleted }, { !it.done }, { it.updatedAt })).take(kept.size - MAX_ITEMS).mapTo(HashSet()) { it.id to it.list }
        return kept.filter { (it.id to it.list) !in drop }
    }

    /**
     * Reminder notifications to take down: of the ones posted ([postedKeys], "todo:<id>@<due millis>"), the ids whose
     * item is now done, deleted or gone (ticked or removed on either phone after the reminder came).
     */
    fun staleNotified(postedKeys: List<String>, items: List<TodoItem>): List<String> {
        val live = items.filter { !it.deleted && !it.done }.mapTo(HashSet()) { it.id }
        return postedKeys.mapNotNull { k -> k.substringBefore('@').takeIf { it.startsWith(KIND) }?.removePrefix(KIND)?.takeIf { it.isNotEmpty() } }
            .distinct().filter { it !in live }
    }

    /** "6:00 PM", "Tomorrow 6:00 PM", "Mon 12 Jan" ... for a caption; empty without a day. */
    fun whenLabel(t: TodoItem, today: Long, use24h: Boolean): String {
        val d = t.epochDay ?: return ""
        val time = t.timeMinutes?.let { Dates.clock(it, use24h) }
        val day = when (d) {
            today -> if (time != null) "" else "Today"
            today + 1 -> "Tomorrow"
            today - 1 -> "Yesterday"
            else -> LocalDate.ofEpochDay(d).let { "${it.dayOfWeek.name.take(3).lowercase().replaceFirstChar { c -> c.uppercase() }} ${it.dayOfMonth} ${it.month.name.take(3).lowercase().replaceFirstChar { c -> c.uppercase() }}" }
        }
        return listOfNotNull(day.ifEmpty { null }, time).joinToString(" ")
    }

    /** The Today card line: "Next: Groceries at 6:00 PM · 3 left today" (null when nothing is planned). */
    fun summary(items: List<TodoItem>, nowMillis: Long, use24h: Boolean, zone: ZoneId = ZoneId.systemDefault()): String? {
        val today = Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate().toEpochDay()
        val n = next(items, nowMillis, zone)
        val left = leftToday(items, today)
        if (n == null && left == 0) return null
        val parts = ArrayList<String>()
        if (n != null) {
            val w = whenLabel(n, today, use24h)
            parts.add("Next: ${n.title}" + if (w.isEmpty()) "" else if (n.epochDay == today && n.timeMinutes != null) " at $w" else " · $w")
        }
        if (left > 0) parts.add("$left left today")
        return parts.joinToString(" · ")
    }
}
