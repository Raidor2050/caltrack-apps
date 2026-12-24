package com.raiyan.caltrack.engine

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import java.time.ZoneId

class FastTimerTest {
    @Before fun reset() = T.resetStore()
    private val H = 3_600_000L
    private fun faster(start: Int = 12, end: Int = 20) = T.afra().apply { fastEnabled = true; eatStartHour = start; eatEndHour = end }

    @Test fun plannedStateFollowsTheWindow() {
        val p = faster()
        val f = Fasting.state(p, T.at(2))!!
        assertTrue(f.fasting); assertFalse(f.manual)
        assertEquals(T.at(20, 0, Dates.today() - 1), f.since); assertEquals(T.at(12), f.until)
        assertEquals(16, f.goalHours)
        val e = Fasting.state(p, T.at(15))!!
        assertFalse(e.fasting); assertEquals(T.at(12), e.since); assertEquals(T.at(20), e.until)
        assertNull(Fasting.state(T.afra(), T.at(2)))
    }

    @Test fun endingEarlyOpensEatingUntilThePlannedClose() {
        val p = faster()
        val rec = Fasting.endNow(p, T.at(10))!!
        assertEquals(14f, rec.hours, 0.01f); assertFalse(rec.met)
        val st = Fasting.state(p, T.at(10, 30))!!
        assertFalse(st.fasting); assertTrue(st.manual); assertEquals(T.at(20), st.until)
        assertTrue(Fasting.isOpen(p, T.at(11)))
        assertTrue(Fasting.state(p, T.at(21))!!.fasting)          // back on the plan after the close
        assertEquals(1, p.fastLog.size)
    }

    @Test fun startingLateRunsToTheNextOpening() {
        val p = faster()
        Fasting.startNow(p, T.at(21))
        val st = Fasting.state(p, T.at(23))!!
        assertTrue(st.fasting); assertTrue(st.manual)
        assertEquals(T.at(21), st.since); assertEquals(T.at(12, 0, Dates.today() + 1), st.until)
        assertEquals("Fasting · 2 h so far", Fasting.status(p, T.at(23), false))
        // Started early, inside the window: the 20:00 close doesn't restart it.
        val q = faster(); Fasting.startNow(q, T.at(18))
        assertEquals(T.at(18), Fasting.state(q, T.at(20, 30))!!.since)
        assertEquals("Fasting · just started", Fasting.status(q, T.at(18, 10), false))
    }

    @Test fun lateBreakfastAtNightGetsAWindowOfUsualLength() {
        val p = faster()
        Fasting.endNow(p, T.at(21))
        val st = Fasting.state(p, T.at(22))!!
        assertFalse(st.fasting); assertEquals(T.at(21) + 8 * H, st.until)
    }

    @Test fun settleRecordsAFastThatRanToTheOpening() {
        val p = faster()
        Fasting.startNow(p, T.at(20, 0, Dates.today() - 1))
        assertTrue(Fasting.settle(p, T.at(13)))
        assertEquals(1, p.fastLog.size); assertTrue(p.fastLog[0].met)
        assertEquals(T.at(12), p.fastEndedAt)
        assertFalse("only once", Fasting.settle(p, T.at(14)))
        assertFalse(Fasting.state(p, T.at(13))!!.fasting)
    }

    @Test fun streakAndHistory() {
        val p = faster()
        val d = Dates.today()
        for (k in 4 downTo 1) { Fasting.startNow(p, T.at(20, 0, d - k)); Fasting.endNow(p, T.at(12, 30, d - k + 1)) }
        assertEquals(4, p.fastLog.size)
        assertEquals(4, Fasting.streak(p, T.at(13)))
        Fasting.startNow(p, T.at(20)); Fasting.endNow(p, T.at(20, 0, d) + 10 * H)   // a 10 h fast breaks it
        assertEquals(0, Fasting.streak(p, T.at(20, 0, d) + 11 * H))
        assertEquals(5, Fasting.recent(p, 7).size)
        assertEquals(p.fastLog.maxOf { it.end }, Fasting.recent(p, 7).first().end)
        // Overlapping records replace each other; at most KEEP are kept.
        val r = FastRecord(T.at(20, 0, d - 1), T.at(12), 16)
        assertEquals(1, Fasting.addRecord(listOf(r.copy(end = T.at(10))), r).size)
        var many = emptyList<FastRecord>()
        for (i in 0 until 40) many = Fasting.addRecord(many, FastRecord(i * 30 * H + H, i * 30 * H + 17 * H, 16))
        assertEquals(FastRecord.KEEP, many.size)
    }

    @Test fun fastFieldsRoundTripAndOldDataLoads() {
        val p = faster().apply { fastStartedAt = 111L; fastEndedAt = 222L; fastLog = listOf(FastRecord(1_000L, 1_000L + 16 * H, 16)) }
        val back = Person.fromJson(JSONObject(p.toJson().toString()))
        assertEquals(111L, back.fastStartedAt); assertEquals(222L, back.fastEndedAt); assertEquals(p.fastLog, back.fastLog)
        val old = JSONObject(T.afra().toJson().toString()).apply { remove("fastStartedAt"); remove("fastEndedAt"); remove("fastLog") }
        val o = Person.fromJson(old)
        assertEquals(0L, o.fastStartedAt); assertTrue(o.fastLog.isEmpty())
        // Junk records are dropped, not fatal.
        val junk = JSONObject(p.toJson().toString()).put("fastLog", org.json.JSONArray().put(JSONObject().put("s", 5).put("e", 1)).put("x"))
        assertTrue(Person.fromJson(junk).fastLog.isEmpty())
    }

    @Test fun partnerSnapshotCarriesFastingAndOlderAppsKeepIt() {
        val now = System.currentTimeMillis()
        val afra = faster().apply { fastStartedAt = now - 3 * H; fastLog = listOf(FastRecord(now - 30 * H, now - 14 * H, 16)) }
        val snap = JSONObject().put("from", "afra").put("at", now).put("person", afra.toJson()).toString()
        val got = Sync.Merge.decode(snap, "afra", "raiyan", null, now)!!.person!!
        assertEquals(afra.fastStartedAt, got.fastStartedAt); assertEquals(1, got.fastLog.size)
        assertNotNull(Fasting.partnerLine(got, now))
        val oldJson = JSONObject(afra.toJson().toString()).apply { remove("fastStartedAt"); remove("fastEndedAt"); remove("fastLog") }
        val old = JSONObject().put("from", "afra").put("at", now).put("person", oldJson).toString()
        val kept = Sync.Merge.decode(old, "afra", "raiyan", afra, now)!!.person!!
        assertEquals(afra.fastStartedAt, kept.fastStartedAt); assertEquals(1, kept.fastLog.size)
    }

    @Test fun fastingRemindersAndQuietHours() {
        val zone = ZoneId.systemDefault()
        val p = faster()
        val list = Reminders.nextTimes(ReminderPrefs(), p, T.at(6), zone)
        val kinds = list.filter { Dates.epochDay(it.first) == Dates.today() }.map { it.second }
        assertTrue(kinds.containsAll(listOf(Reminders.FAST_OPEN_SOON, Reminders.FAST_OPEN, Reminders.FAST_CLOSE_SOON, Reminders.FAST_CLOSED)))
        assertTrue(list.any { it.second == Reminders.FAST_OPEN && it.first == T.at(12) })
        assertTrue(list.any { it.second == Reminders.FAST_CLOSE_SOON && it.first == T.at(19, 30) })
        assertTrue(Reminders.nextTimes(ReminderPrefs(fasting = false), p, T.at(6), zone).none { it.second.startsWith("fast:") })
        // A window opening at 7 AM comes through quiet hours (until 8); the 6:30 "30 minutes" one doesn't.
        val early = faster(7, 15)
        val e = Reminders.nextTimes(ReminderPrefs(), early, T.at(5), zone).filter { Dates.epochDay(it.first) == Dates.today() }.map { it.second }
        assertTrue(Reminders.FAST_OPEN in e); assertFalse(Reminders.FAST_OPEN_SOON in e)
        // After "End fast now" at 10, today's opening reminders are moot.
        Fasting.endNow(p, T.at(10))
        val after = Reminders.nextTimes(ReminderPrefs(), p, T.at(10, 5), zone).filter { Dates.epochDay(it.first) == Dates.today() }.map { it.second }
        assertFalse(Reminders.FAST_OPEN in after); assertTrue(Reminders.FAST_CLOSED in after)
        for (k in listOf(Reminders.FAST_OPEN_SOON, Reminders.FAST_OPEN, Reminders.FAST_CLOSE_SOON, Reminders.FAST_CLOSED))
            assertTrue(Reminders.phrase(k, 0L).first.isNotBlank())
    }

    @Test fun timerText() {
        assertEquals("14:32:10", Fasting.hms(14 * H + 32 * 60_000L + 10_000L))
        assertEquals("0:00:00", Fasting.hms(-5))
        assertEquals("3 h 10 min", Fasting.span(3 * H + 10 * 60_000L))
        assertEquals("45 min", Fasting.span(45 * 60_000L))
    }
}
