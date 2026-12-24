package com.raiyan.caltrack.engine

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

class SleepTest {
    @Before fun reset() = T.resetStore()

    private val today = Dates.today()
    private fun night(wakeDay: Long, bed: Int, wake: Int, person: String = "raiyan", id: String = newId(), src: String = "manual"): SleepEntry {
        val (s, e) = Sleep.bedWake(wakeDay, bed, wake)
        return SleepEntry(id = id, personId = person, startMillis = s, endMillis = e, source = src)
    }

    @Test fun nightAcrossMidnightCountsForTheWakeDay() {
        val e = night(today, 23 * 60, 7 * 60)
        assertEquals(480, Sleep.minutes(e))
        assertEquals(today, Sleep.nightOf(e))
        assertEquals(today - 1, Dates.epochDay(e.startMillis))
        // A bed time after midnight stays on the wake day
        val late = night(today, 60 + 30, 8 * 60)
        assertEquals(today, Dates.epochDay(late.startMillis))
        assertEquals(390, Sleep.minutes(late))
        assertEquals(today to 480, Sleep.lastNight(listOf(e), "raiyan", today))
        assertNull(Sleep.lastNight(listOf(e), "afra", today))
    }

    @Test fun overlapsCountOnceAndNapsAdd() {
        val main = night(today, 23 * 60, 7 * 60)
        val watch = night(today, 23 * 60 + 30, 7 * 60 + 30)        // overlaps: union is 23:00–07:30
        val nap = SleepEntry(personId = "raiyan", startMillis = Dates.at(today, 14), endMillis = Dates.at(today, 14, 30))
        assertEquals(510 + 30, Sleep.minutesByNight(listOf(main, watch, nap), "raiyan")[today])
    }

    @Test fun seriesAndAverage() {
        val list = listOf(night(today, 23 * 60, 7 * 60), night(today - 1, 0, 6 * 60), night(today - 3, 22 * 60, 6 * 60))
        val s = Sleep.hoursSeries(list, "raiyan", today)
        assertEquals(7, s.size)
        assertEquals(8f, s[6], 0.01f); assertEquals(6f, s[5], 0.01f); assertEquals(0f, s[4], 0.01f); assertEquals(8f, s[3], 0.01f)
        assertEquals((480 + 360 + 480) / 3, Sleep.averageMinutes(list, "raiyan", today))
        assertNull(Sleep.averageMinutes(emptyList(), "raiyan", today))
        assertEquals("7 h 30 m", Sleep.label(450)); assertEquals("8 h", Sleep.label(480)); assertEquals("45 m", Sleep.label(45))
    }

    @Test fun invalidSessionsAreIgnored() {
        val bad = SleepEntry(personId = "raiyan", startMillis = Dates.at(today, 8), endMillis = Dates.at(today, 7))
        assertEquals(0, Sleep.minutes(bad))
        Store.addSleep(bad)
        assertTrue(Store.sleep.isEmpty())
        val tooLong = SleepEntry(personId = "raiyan", startMillis = Dates.at(today - 2, 0), endMillis = Dates.at(today, 0))
        assertFalse(Sleep.valid(tooLong.startMillis, tooLong.endMillis))
    }

    @Test fun importDedupe() {
        val manual = night(today, 23 * 60, 7 * 60)
        Store.addSleep(manual)
        val hc1 = night(today, 23 * 60 + 10, 6 * 60 + 50, id = "hc:a", src = "health")        // mostly the same night: skipped
        val hc2 = night(today - 1, 23 * 60, 6 * 60, id = "hc:b", src = "health")
        val hc2again = night(today - 1, 23 * 60, 6 * 60, id = "hc:b2", src = "health")      // the same session from a second app
        assertEquals(1, Store.importSleep(listOf(hc1, hc2, hc2again)))
        assertEquals(0, Store.importSleep(listOf(hc2)))                                     // same id again
        assertEquals(2, Store.sleep.size)
        assertEquals(setOf(manual.id, "hc:b"), Store.sleep.map { it.id }.toSet())
    }

    @Test fun importedWorkoutsWeightAndSteps() {
        val w = WorkoutEntry(id = "hc:w1", personId = "raiyan", timeMillis = Dates.at(today, 6), exerciseId = "Running", minutes = 30f, kcal = 300)
        assertEquals(1, Store.importWorkouts(listOf(w, w)))
        assertEquals(0, Store.importWorkouts(listOf(w)))
        Store.addWeight(WeightEntry(personId = "raiyan", timeMillis = Dates.at(today, 7), kg = 80f))
        assertFalse(Store.importWeight(WeightEntry(id = "hc:old", personId = "raiyan", timeMillis = Dates.at(today - 1, 7), kg = 81f)))
        assertTrue(Store.importWeight(WeightEntry(id = "hc:new", personId = "raiyan", timeMillis = Dates.at(today, 9), kg = 79.4f)))
        assertEquals(79.4f, Store.person("raiyan").weightKg, 0.01f)
        Store.importSteps(listOf(StepsDay("raiyan", today, 4200, 72), StepsDay("raiyan", today - 1, 0, 0)))
        Store.importSteps(listOf(StepsDay("raiyan", today, 5100, 70)))
        assertEquals(5100, Store.stepsFor("raiyan", today)!!.steps)
        assertNull(Store.stepsFor("raiyan", today - 1))
    }

    @Test fun saveLoadKeepsSleepStepsAndGoal() {
        Store.addSleep(night(today, 23 * 60, 7 * 60).copy(quality = 4))
        Store.importSteps(listOf(StepsDay("raiyan", today, 3000)))
        Store.setSleepGoal(450)
        val json = Store.toJson().toString()
        T.resetStore()
        assertTrue(Store.sleep.isEmpty())
        T.loadStore(JSONObject(json))
        assertEquals(4, Store.sleep.single().quality)
        assertEquals(3000, Store.stepsFor("raiyan", today)!!.steps)
        assertEquals(450, Store.sleepGoalMin)
        assertEquals(json, Store.toJson().toString())
    }

    @Test fun partnerSleepMergesLikeOtherLists() {
        val mine = night(today, 23 * 60, 7 * 60)
        val theirsOld = night(today - 30, 23 * 60, 7 * 60, person = "afra")
        val theirsStale = night(today - 1, 23 * 60, 7 * 60, person = "afra")
        Store.addSleep(mine); Store.addSleep(theirsOld); Store.addSleep(theirsStale)
        val now = System.currentTimeMillis()
        val fresh = night(today, 22 * 60, 6 * 60, person = "afra", id = "f1")
        val sneaky = night(today, 22 * 60, 6 * 60, person = "raiyan", id = "x")           // claims to be mine: dropped
        val o = JSONObject().put("from", "afra").put("at", now).put("fromDay", today - 13)
            .put("sleep", JSONArray().put(fresh.toJson()).put(sneaky.toJson()))
            .put("steps", JSONArray().put(StepsDay("afra", today, 6000).toJson()).put(StepsDay("raiyan", today, 1).toJson()))
        val s = Sync.Merge.decode(o.toString(), "afra", "raiyan", null, now)!!
        assertEquals(listOf("f1"), s.sleep!!.map { it.id })
        assertEquals(1, s.steps!!.size)
        Store.replacePartnerHealth("afra", s.fromDay, s.sleep, s.steps)
        val ids = Store.sleep.map { it.id }.toSet()
        assertEquals(setOf(mine.id, theirsOld.id, "f1"), ids)                             // older than fromDay kept, stale replaced
        assertEquals(6000, Store.stepsFor("afra", today)!!.steps)
        // An older partner app sends no sleep: ours is kept
        val old = Sync.Merge.decode(JSONObject().put("from", "afra").put("at", now + 1).toString(), "afra", "raiyan", null, now)!!
        assertNull(old.sleep)
        Store.replacePartnerHealth("afra", old.fromDay, old.sleep, old.steps)
        assertEquals(3, Store.sleep.size)
    }
}
