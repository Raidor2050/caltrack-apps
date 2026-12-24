package com.raiyan.caltrack.engine

import com.raiyan.caltrack.data.MealType
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

class NudgesRemindersTest {
    private val zone = ZoneId.of("Asia/Dhaka")
    private val day = java.time.LocalDate.of(2026, 12, 24)
    private fun at(h: Int, m: Int = 0, plusDays: Long = 0) = day.plusDays(plusDays).atTime(h, m).atZone(zone).toInstant().toEpochMilli()
    private fun hm(t: Long) = Instant.ofEpochMilli(t).atZone(zone).let { "%02d:%02d".format(it.hour, it.minute) + if (it.toLocalDate() != day) "+1" else "" }
    @Before fun reset() = T.resetStore()

    private fun sent(kind: NudgeKind, t: Long, id: String = "s$t$kind") = Nudge(id, "raiyan", "afra", kind, t)

    @Test fun limiterCooldownPerKind() {
        val L = Nudges.Limiter({ at(12) }, zone)
        assertTrue(L.canSend(NudgeKind.LOVE, emptyList()))
        val list = listOf(sent(NudgeKind.LOVE, at(11, 55)))
        assertFalse(L.canSend(NudgeKind.LOVE, list))
        assertEquals(5 * 60_000L, L.cooldownLeft(NudgeKind.LOVE, list))
        assertTrue("other kinds aren't blocked", L.canSend(NudgeKind.WATER, list))
        assertTrue(L.canSend(NudgeKind.LOVE, list, at(12, 6)))
        // A clock that went backwards never gives more than one cooldown.
        assertEquals(Nudges.cooldownMs(NudgeKind.LOVE), L.cooldownLeft(NudgeKind.LOVE, listOf(sent(NudgeKind.LOVE, at(18)))))
        assertEquals(120 * 60_000L, Nudges.cooldownMs(NudgeKind.MOVE))
    }

    @Test fun limiterDailyCap() {
        val L = Nudges.Limiter({ at(20) }, zone)
        val many = (0 until Nudges.DAILY_MAX).map { sent(NudgeKind.values()[it % 6], at(8) + it * 3_600_000L / 2) }
        assertEquals(Nudges.DAILY_MAX, L.sentToday(many))
        assertFalse(L.canSend(NudgeKind.HUG, many))
        assertEquals(at(0, 0, 1) - at(20), L.cooldownLeft(NudgeKind.HUG, many))   // until midnight
        assertTrue("new day, new nudges", L.canSend(NudgeKind.HUG, many, at(0, 1, 1)))
        val yesterday = many.map { it.copy(at = it.at - 86_400_000L) }
        assertTrue(L.canSend(NudgeKind.HUG, yesterday))
    }

    @Test fun nudgeJsonAndDecode() {
        val now = at(12)
        val n = Nudge("id1", "afra", "raiyan", NudgeKind.LOVE, now - 60_000)
        assertEquals(n.copy(seen = false), Nudge.fromJson(n.toJson()))
        assertFalse(n.toJson(includeLocal = false).has("seen"))
        assertNotNull(Sync.Merge.decodeNudge(n.toJson().toString(), "afra", "raiyan", now))
        assertNull("not for me", Sync.Merge.decodeNudge(n.toJson().toString(), "afra", "afra", now))
        assertNull("too old", Sync.Merge.decodeNudge(n.copy(at = now - 2 * 86_400_000L).toJson().toString(), "afra", "raiyan", now))
        assertNull("from the future", Sync.Merge.decodeNudge(n.copy(at = now + 3_600_000L).toJson().toString(), "afra", "raiyan", now))
        assertNull("unknown kind from a newer app", Nudge.fromJson(n.toJson().put("k", "KISS")))
        assertNull(Nudge.fromJson(org.json.JSONObject("{}")))
        // Through the nudge envelope
        val k = Sync.Codec.deriveAuto("k")
        val wire = Sync.Codec.sealNudge(k.enc, n.toJson(false).toString())
        assertTrue(wire.startsWith(Sync.Codec.NUDGE_PREFIX))
        assertEquals(n.id, Nudge.fromJson(org.json.JSONObject(Sync.Codec.openNudge(k.enc, wire)!!))!!.id)
    }

    @Test fun storeKeepsNewestNudgesOnly() {
        Store.addNudges((1..(Nudges.KEEP + 15)).map { sent(NudgeKind.LOVE, at(0) + it * 1000L, "n$it") })
        assertEquals(Nudges.KEEP, Store.nudges.size); assertEquals("n${Nudges.KEEP + 15}", Store.nudges.last().id)
        Store.addNudges(listOf(sent(NudgeKind.HUG, at(1), "n70")))   // same id replaces
        assertEquals(Nudges.KEEP, Store.nudges.size)
    }

    @Test fun suggestions() {
        val p = T.afra()
        assertEquals(NudgeKind.MEAL, Nudges.suggestFor(p, emptySet(), 2000, 2000, at(15, 0), zone))          // lunch 13:00 + 90 min
        assertNull(Nudges.suggestFor(p, setOf(MealType.BREAKFAST, MealType.LUNCH), 2000, 2000, at(15, 0), zone))
        assertEquals(NudgeKind.WATER, Nudges.suggestFor(p, setOf(MealType.BREAKFAST, MealType.LUNCH), 300, 2000, at(16), zone))
        assertNull("stale data: don't nag", Nudges.suggestFor(p, emptySet(), 0, 2000, at(16), zone, dataFresh = false))
        val faster = T.afra().apply { fastEnabled = true; eatStartHour = 12; eatEndHour = 20 }
        assertNull("no breakfast nudge while fasting", Nudges.suggestFor(faster, emptySet(), 2000, 2000, at(11), zone))
    }

    @Test fun quietHours() {
        val p = ReminderPrefs(quietStart = 22, quietEnd = 8)
        assertTrue(Reminders.isQuiet(p, 23 * 60)); assertTrue(Reminders.isQuiet(p, 0)); assertTrue(Reminders.isQuiet(p, 7 * 60 + 59))
        assertFalse(Reminders.isQuiet(p, 8 * 60)); assertFalse(Reminders.isQuiet(p, 21 * 60 + 59))
        assertFalse(Reminders.isQuiet(ReminderPrefs(quietStart = 9, quietEnd = 9), 9 * 60))
        assertTrue(Reminders.isQuiet(ReminderPrefs(quietStart = 1, quietEnd = 6), 3 * 60))
    }

    @Test fun nextTimesRespectQuietHoursAndOrder() {
        val prefs = ReminderPrefs()
        val list = Reminders.nextTimes(prefs, T.raiyan(), at(7), zone)
        assertTrue(list.isNotEmpty())
        assertEquals(list.map { it.first }.sorted(), list.map { it.first })
        assertTrue(list.all { it.first > at(7) && it.first < at(0, 0, 2) })
        list.forEach { (t, kind) -> val m = Instant.ofEpochMilli(t).atZone(zone).let { it.hour * 60 + it.minute }; assertFalse("$kind at ${hm(t)} is in quiet hours", Reminders.isQuiet(prefs, m)) }
        val today = list.filter { it.first < at(0, 0, 1) }.map { hm(it.first) to it.second }
        assertTrue(today.toString(), ("08:00" to "meal:BREAKFAST") in today && ("13:00" to "meal:LUNCH") in today && ("20:00" to "meal:DINNER") in today)
        assertTrue(today.toString(), ("18:00" to "move") in today)
        assertTrue(today.any { it.second == "water" })
        // nothing within 20 min of a meal / move
        val fixed = today.filter { it.second != "water" }.map { it.first }
        assertTrue(today.filter { it.second == "water" }.none { w -> fixed.any { f -> Math.abs(mins(f) - mins(w.first)) < 20 } })
        assertTrue(Reminders.nextTimes(ReminderPrefs(enabled = false), T.raiyan(), at(7), zone).isEmpty())
    }
    private fun mins(s: String) = s.substring(0, 2).toInt() * 60 + s.substring(3, 5).toInt()

    @Test fun loggedMealsWaterAndWorkoutDropTodaysReminders() {
        val list = Reminders.nextTimes(ReminderPrefs(), T.raiyan(), at(7), zone, loggedMeals = setOf(MealType.BREAKFAST, MealType.LUNCH), waterMet = true, movedToday = true)
        val today = list.filter { it.first < at(0, 0, 1) }.map { it.second }
        assertFalse(today.contains("meal:BREAKFAST")); assertFalse(today.contains("meal:LUNCH")); assertTrue(today.contains("meal:DINNER"))
        assertFalse(today.contains("water")); assertFalse(today.contains("move"))
        val tomorrow = list.filter { it.first >= at(0, 0, 1) }.map { it.second }
        assertTrue("tomorrow is a fresh day", tomorrow.contains("meal:BREAKFAST") && tomorrow.contains("water") && tomorrow.contains("move"))
    }

    @Test fun eatingWindowMovesAndDropsMealReminders() {
        val p = T.afra().apply { fastEnabled = true; eatStartHour = 12; eatEndHour = 20 }
        assertNull(Reminders.mealMinute(p, MealType.BREAKFAST))
        assertEquals(13 * 60, Reminders.mealMinute(p, MealType.LUNCH))
        assertEquals(19 * 60, Reminders.mealMinute(p, MealType.DINNER))      // 20:00 is when the window closes
        val list = Reminders.nextTimes(ReminderPrefs(), p, at(6), zone)
        list.filter { it.second.startsWith("meal:") }.forEach { (t, kind) ->
            val m = Instant.ofEpochMilli(t).atZone(zone).let { it.hour * 60 + it.minute }
            assertTrue("$kind at ${hm(t)} is outside the eating window", Fasting.window(p)!!.contains(m))
        }
        assertFalse(list.any { it.second == "meal:BREAKFAST" })
        // window across midnight 18-02
        val night = T.afra().apply { fastEnabled = true; eatStartHour = 18; eatEndHour = 2 }
        Reminders.nextTimes(ReminderPrefs(), night, at(6), zone).filter { it.second.startsWith("meal:") }.forEach { (t, kind) ->
            val m = Instant.ofEpochMilli(t).atZone(zone).let { it.hour * 60 + it.minute }
            assertTrue("$kind at ${hm(t)}", Fasting.window(night)!!.contains(m))
        }
    }

    @Test fun waterMinutesAreSaneForAllSettings() {
        for (every in listOf(30, 60, 90, 120, 240, 999)) for (qs in 0..23) for (qe in listOf(0, 6, 8, 23)) {
            val p = ReminderPrefs(waterEveryMin = every, quietStart = qs, quietEnd = qe)
            val w = Reminders.waterMinutes(p)
            assertTrue(w.all { it in 0 until 1440 && !Reminders.isQuiet(p, it) })
            assertEquals(w.sorted().distinct(), w)
        }
    }

    @Test fun phrasesExistForEveryKind() {
        for (kind in listOf("meal:BREAKFAST", "meal:LUNCH", "meal:SNACK", "meal:DINNER", "water", "move", "unknown"))
            for (seed in 0L..5L) { val (title, text) = Reminders.phrase(kind, seed); assertTrue("$kind", title.isNotBlank() && text.isNotBlank()) }
    }
}
