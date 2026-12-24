package com.raiyan.caltrack.engine

import android.content.Context
import android.os.Handler
import android.os.Looper
import com.raiyan.caltrack.Flavor
import com.raiyan.caltrack.data.MealType
import org.json.JSONObject
import java.time.Instant
import java.time.ZoneId

// Shared with the screens and "together" agents: keep these signatures (members may be added, never removed or renamed).
enum class NudgeKind(val emoji: String, val title: String) {
    LOVE("❤️", "I love you"), WATER("💧", "Drink some water"), MEAL("🍽️", "Time to eat"),
    MOVE("🏃", "Let's move"), CHEER("🎉", "Proud of you"), HUG("🤗", "Sending a hug")
}

/** [seen]: shown to this person (received ones). [delivered]: reached the relay (sent ones). Both are local only. */
data class Nudge(val id: String, val from: String, val to: String, val kind: NudgeKind, val at: Long, var seen: Boolean = false,
                 var delivered: Boolean = true) {
    fun toJson(includeLocal: Boolean = true): JSONObject = JSONObject().put("id", id).put("from", from).put("to", to)
        .put("k", kind.name).put("at", at).also { if (includeLocal) it.put("seen", seen).put("delivered", delivered) }

    companion object {
        /** Null for anything malformed or a kind this version doesn't know (from a newer app). */
        fun fromJson(o: JSONObject): Nudge? = try {
            val id = o.optString("id", ""); val kind = NudgeKind.values().firstOrNull { it.name == o.optString("k") }
            val from = o.optString("from", ""); val to = o.optString("to", ""); val at = o.optLong("at", 0L)
            if (id.isBlank() || id.length > 64 || kind == null || from.isBlank() || to.isBlank() || at <= 0L) null
            else Nudge(id, from, to, kind, at, o.optBoolean("seen", false), o.optBoolean("delivered", true))
        } catch (_: Throwable) { null }
    }
}

object Nudges {
    /** Intent extra set on the activity intent when a nudge notification is tapped. Value: nudge id. */
    const val EXTRA_NUDGE = "com.raiyan.caltrack.NUDGE_ID"
    const val KEEP = 60
    const val MAX_AGE_MS = 24 * 60 * 60 * 1000L
    const val DAILY_MAX = 12

    /** Gentle per-kind cooldowns, so a nudge always feels like a treat, never nagging. */
    fun cooldownMs(kind: NudgeKind): Long = 60_000L * when (kind) {
        NudgeKind.LOVE, NudgeKind.HUG -> 10; NudgeKind.CHEER -> 30; NudgeKind.WATER -> 60; NudgeKind.MEAL -> 90; NudgeKind.MOVE -> 120
    }

    /** Pure rate limit: per-kind cooldown plus at most [DAILY_MAX] a (local) day. [sent] = this phone's sent nudges. */
    class Limiter(private val clock: () -> Long = { System.currentTimeMillis() }, private val zone: ZoneId = ZoneId.systemDefault()) {
        fun cooldownLeft(kind: NudgeKind, sent: List<Nudge>, now: Long = clock()): Long {
            val last = sent.filter { it.kind == kind }.maxOfOrNull { it.at }
            val perKind = if (last == null) 0L else (last + cooldownMs(kind) - now).coerceIn(0L, cooldownMs(kind))
            val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
            val count = sent.count { Instant.ofEpochMilli(it.at).atZone(zone).toLocalDate() == today }
            val daily = if (count >= DAILY_MAX) (today.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli() - now).coerceAtLeast(1L) else 0L
            return maxOf(perKind, daily)
        }
        fun canSend(kind: NudgeKind, sent: List<Nudge>, now: Long = clock()): Boolean = cooldownLeft(kind, sent, now) == 0L
        fun sentToday(sent: List<Nudge>, now: Long = clock()): Int {
            val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
            return sent.count { Instant.ofEpochMilli(it.at).atZone(zone).toLocalDate() == today }
        }
    }

    private val limiter = Limiter()
    private val listeners = ArrayList<() -> Unit>()
    private val main by lazy { Handler(Looper.getMainLooper()) }

    /** Gentle rate limit: false while this kind is cooling down (or today's nudges are used up). */
    fun canSend(kind: NudgeKind, now: Long = System.currentTimeMillis()): Boolean = cooldownLeft(kind, now) == 0L
    /** Milliseconds until [kind] can be sent again (0 when it can). */
    fun cooldownLeft(kind: NudgeKind, now: Long = System.currentTimeMillis()): Long =
        try { limiter.cooldownLeft(kind, sent(), now) } catch (_: Throwable) { 0L }
    /** How many more nudges can go out today. */
    fun leftToday(now: Long = System.currentTimeMillis()): Int = try { (DAILY_MAX - limiter.sentToday(sent(), now)).coerceAtLeast(0) } catch (_: Throwable) { 0 }

    private fun partnerName(): String = try { Store.people.firstOrNull { it.id == Flavor.PARTNER }?.name?.takeIf { it.isNotBlank() } } catch (_: Throwable) { null }
        ?: Flavor.PARTNER.replaceFirstChar { it.uppercase() }

    /** Short, kind line for a nudge that has to wait. */
    fun waitMessage(kind: NudgeKind, leftMs: Long, partner: String = partnerName()): String {
        val min = ((leftMs + 59_999) / 60_000).coerceAtLeast(1)
        return if (leftMs > cooldownMs(kind)) "That's a lot of love today! Pip will save the rest for tomorrow 💛"
        else "$partner just got one ${kind.emoji} Pip says try again in $min min"
    }

    /** Sends a nudge to the partner over sync. [done] runs on the main thread with (sent, short message). Never throws. */
    fun send(ctx: Context, kind: NudgeKind, done: ((Boolean, String) -> Unit)? = null) {
        if (Looper.myLooper() != Looper.getMainLooper()) { try { main.post { send(ctx, kind, done) } } catch (_: Throwable) {}; return }
        fun reply(ok: Boolean, msg: String) { if (done != null) try { done(ok, msg) } catch (_: Throwable) {} }
        try {
            val now = System.currentTimeMillis(); val name = partnerName()
            val left = cooldownLeft(kind, now)
            if (left > 0) { reply(false, waitMessage(kind, left, name)); return }
            val n = Nudge(newId(), Flavor.ME, Flavor.PARTNER, kind, now, seen = true, delivered = false)
            Store.addNudges(listOf(n))
            notifyListeners()
            Sync.sendNudge(ctx, n) { ok ->
                if (ok) markDelivered(n.id)
                reply(ok, if (ok) "Sent to $name ${kind.emoji}" else "Saved! It'll fly to $name as soon as you're online 💌")
            }
        } catch (_: Throwable) { reply(false, "Couldn't send that nudge just now") }
    }

    internal fun markDelivered(id: String) {
        val n = Store.nudges.firstOrNull { it.id == id } ?: return
        if (!n.delivered) { n.delivered = true; Store.changed(); notifyListeners() }
    }

    /** Nudges received from the partner, newest first. */
    fun received(): List<Nudge> = try { Store.nudges.filter { it.from == Flavor.PARTNER && it.to == Flavor.ME }.sortedByDescending { it.at } } catch (_: Throwable) { emptyList() }
    /** Nudges this phone sent, newest first. */
    fun sent(): List<Nudge> = try { Store.nudges.filter { it.from == Flavor.ME }.sortedByDescending { it.at } } catch (_: Throwable) { emptyList() }
    fun unseen(): List<Nudge> = received().filter { !it.seen }
    fun byId(id: String?): Nudge? = if (id == null) null else Store.nudges.firstOrNull { it.id == id }

    fun markSeen(id: String) {
        try {
            val n = Store.nudges.firstOrNull { it.id == id } ?: return
            if (!n.seen) { n.seen = true; Store.changed(); notifyListeners() }
            Store.appContextOrNull()?.let { Reminders.cancelNudge(it, id) }
        } catch (_: Throwable) {}
    }
    fun markAllSeen() { try { unseen().forEach { markSeen(it.id) } } catch (_: Throwable) {} }

    /** New nudges from the partner (main thread): dedupe, keep, tell listeners, notify. */
    internal fun ingest(ctx: Context?, incoming: List<Nudge>) {
        try {
            val now = System.currentTimeMillis()
            val known = Store.nudges.map { it.id }.toHashSet()
            val fresh = incoming.filter { it.id !in known && it.from == Flavor.PARTNER && it.to == Flavor.ME && now - it.at <= MAX_AGE_MS && it.at <= now + 10 * 60_000L }
                .distinctBy { it.id }.map { it.copy(seen = false, delivered = true) }
            if (fresh.isEmpty()) return
            Store.addNudges(fresh)
            notifyListeners()
            if (ctx != null) fresh.sortedBy { it.at }.takeLast(3).forEach { try { Reminders.notifyNudge(ctx, it) } catch (_: Throwable) {} }
        } catch (_: Throwable) {}
    }

    /** A kind worth suggesting right now, from the partner's day (missed meal, low water), or null. */
    fun suggested(now: Long = System.currentTimeMillis()): NudgeKind? = try {
        val p = Store.people.firstOrNull { it.id == Flavor.PARTNER }
        if (p == null) null else {
            val day = Dates.epochDay(now)
            val entries = Store.entriesFor(p.id, day)
            val water = Store.waterFor(p.id, day).sumOf { it.ml }
            val fresh = entries.isNotEmpty() || water > 0 || now - Sync.lastReceivedAt() < 3 * 60 * 60 * 1000L
            suggestFor(p, entries.map { it.meal }.toSet(), water, Nutrition.waterGoalMl(p), now, ZoneId.systemDefault(), fresh)
        }
    } catch (_: Throwable) { null }

    /**
     * Pure core of [suggested]: MEAL when a main meal is 90+ min past its usual time with nothing logged (only while
     * the eating window is open, if they fast); else WATER when it's after 3 PM and under 40 % of the water goal.
     */
    fun suggestFor(p: Person, loggedMeals: Set<MealType>, waterMl: Int, waterGoalMl: Int, now: Long,
                   zone: ZoneId = ZoneId.systemDefault(), dataFresh: Boolean = true): NudgeKind? {
        if (!dataFresh) return null
        val t = Instant.ofEpochMilli(now).atZone(zone); val minute = t.hour * 60 + t.minute
        val open = Fasting.window(p)?.contains(minute) ?: true
        if (open) {
            val missed = Fasting.meals(p).filter { it != MealType.SNACK }.any { m ->
                val at = Reminders.mealMinute(p, m)
                m !in loggedMeals && at != null && minute >= at + 90
            }
            if (missed) return NudgeKind.MEAL
        }
        if (minute >= 15 * 60 && waterGoalMl > 0 && waterMl < waterGoalMl * 0.4) return NudgeKind.WATER
        return null
    }

    /** Called on the main thread whenever a nudge arrives or is sent. */
    fun addListener(l: () -> Unit) { if (l !in listeners) listeners.add(l) }
    fun removeListener(l: () -> Unit) { listeners.remove(l) }
    private fun notifyListeners() {
        if (Looper.myLooper() != Looper.getMainLooper()) { try { main.post { notifyListeners() } } catch (_: Throwable) {}; return }
        listeners.toList().forEach { try { it() } catch (_: Throwable) {} }
    }
}
