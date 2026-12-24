package com.raiyan.caltrack.engine

import com.raiyan.caltrack.data.MealType
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

class GoalsFastingTest {
    @Before fun reset() = T.resetStore()
    private val todayDow get() = Cheat.dayOfWeek(Dates.today())

    private fun bigMealToday(id: String) = Store.addLog(LogEntry(personId = id, timeMillis = System.currentTimeMillis(), meal = MealType.DINNER,
        foodId = null, name = "Feast", emoji = "🍗", grams = 900, kcal = 5000))

    @Test fun cheatDayShrinksCalorieGoalAndIsntCounted() {
        val goal = Goal(id = "raiyan:k", personId = "raiyan", kind = GoalKind.KCAL_DAYS, target = 5f)
        Store.addGoal(goal)
        val plain = Goals.progress(goal)
        assertTrue(plain.headline, plain.headline.endsWith("of 5 this week"))
        Store.updatePerson(Store.person("raiyan").copy(cheatDays = setOf(todayDow)))
        bigMealToday("raiyan")
        val p = Goals.progress(goal)
        assertTrue(p.headline, p.headline.endsWith("of 4 this week"))
        assertTrue(p.detail, p.detail.contains("1 cheat day off (target 4)"))
        assertTrue("today's feast is on a cheat day, so it neither counts nor breaks the goal", p.headline.startsWith("0 of"))
        assertFalse(p.done)
    }

    @Test fun waterGoalIgnoresCheatDays() {
        Store.updatePerson(Store.person("afra").copy(cheatDays = setOf(todayDow)))
        val g = Goal(id = "afra:w", personId = "afra", kind = GoalKind.WATER_DAYS, target = 5f)
        Store.addGoal(g)
        Store.addWater("afra", Nutrition.waterGoalMl(Store.person("afra")))
        val p = Goals.progress(g)
        assertEquals("1 of 5 this week", p.headline)
        assertFalse(p.detail.contains("cheat"))
    }

    @Test fun allWeekCheatDaysNeverDivideByZero() {
        Store.updatePerson(Store.person("raiyan").copy(cheatDays = (1..7).toSet()))
        val g = Goal(id = "raiyan:p", personId = "raiyan", kind = GoalKind.PROTEIN_DAYS, target = 5f)
        val p = Goals.progress(g)
        assertFalse(p.fraction.isNaN()); assertTrue(p.headline.endsWith("of 1 this week"))
    }

    private fun faster(start: Int = 12, end: Int = 20) = T.afra().apply { fastEnabled = true; eatStartHour = start; eatEndHour = end }

    @Test fun fastingStatus() {
        val p = faster()
        assertEquals("Window open until 8:00 PM", Fasting.status(p, T.at(14), use24h = false))
        assertEquals("Window open until 20:00", Fasting.status(p, T.at(14), use24h = true))
        assertEquals("Eating window opens at 12:00 PM", Fasting.status(p, T.at(10, 30), false))
        assertEquals("Fasting · 6 h so far", Fasting.status(p, T.at(2), false))
        assertEquals("Fasting · window just closed", Fasting.status(p, T.at(20, 30), false))
        assertEquals("", Fasting.status(T.afra(), T.at(2), false))
        assertTrue(Fasting.isOpen(p, T.at(12))); assertFalse(Fasting.isOpen(p, T.at(20)))   // end hour is exclusive
        assertEquals(6, Fasting.hoursFasted(p, T.at(2))); assertEquals(0, Fasting.hoursFasted(p, T.at(13)))
    }

    @Test fun fastingProgress() {
        val p = faster()
        assertEquals(0.5f, Fasting.progress(p, T.at(16)), 0.01f)          // half-way through the 8 h window
        assertEquals(0.375f, Fasting.progress(p, T.at(2)), 0.01f)         // 6 of 16 h fasted
        assertEquals(0f, Fasting.progress(T.afra(), T.at(2)), 0f)
        for (h in 0..23) { val v = Fasting.progress(p, T.at(h)); assertTrue("h=$h $v", v in 0f..1f) }
        // A window over midnight (18–02).
        val night = faster(18, 2)
        assertTrue(Fasting.isOpen(night, T.at(1))); assertFalse(Fasting.isOpen(night, T.at(3)))
        assertEquals("Window open until 2:00 AM", Fasting.status(night, T.at(23), false))
        for (h in 0..23) { val v = Fasting.progress(night, T.at(h)); assertTrue("h=$h $v", v in 0f..1f) }
        assertTrue(Fasting.meals(night).isNotEmpty())
    }

    @Test fun cookOffWinnerAndScoreboard() {
        val d = Dates.today()
        CookOffs.setDish(d, "raiyan", "Kacchi"); CookOffs.setDish(d, "afra", "Lasagne")
        assertNull("nobody rated yet", CookOffs.winner(CookOffs.forDay(d)!!))
        CookOffs.rate(d, "raiyan", 5)            // Raiyan gives Afra's dish 5
        assertNull("one rating only", CookOffs.winner(CookOffs.forDay(d)!!))
        CookOffs.rate(d, "afra", 3)              // Afra gives Raiyan's dish 3
        val c = CookOffs.forDay(d)!!
        assertEquals(5, CookOffs.received(c, "afra")); assertEquals(3, CookOffs.received(c, "raiyan"))
        assertEquals("afra", CookOffs.winner(c))
        CookOffs.setDish(d - 7, "raiyan", "Tehari"); CookOffs.setDish(d - 7, "afra", "Ramen")
        CookOffs.rate(d - 7, "raiyan", 4); CookOffs.rate(d - 7, "afra", 4)    // tie
        CookOffs.setDish(d - 14, "raiyan", "Bhuna"); CookOffs.setDish(d - 14, "afra", "Salad")
        CookOffs.rate(d - 14, "raiyan", 2); CookOffs.rate(d - 14, "afra", 5)  // Raiyan wins
        assertNull(CookOffs.winner(CookOffs.forDay(d - 7)!!))
        assertEquals(mapOf("raiyan" to 1, "afra" to 1), CookOffs.scoreboard())
        assertEquals(listOf("raiyan", "afra"), CookOffs.scoreboard().keys.toList())
        CookOffs.rate(d, "raiyan", 0)            // clearing a rating
        assertNull(CookOffs.winner(CookOffs.forDay(d)!!))
        assertEquals(3, CookOffs.all().size)
        assertEquals(mapOf("raiyan" to 0, "afra" to 0), CookOffs.scoreboard(emptyList()))
    }

    @Test fun cheatHelpers() {
        val fri = T.nextDow(5)
        val r = T.raiyan().apply { cheatDays = setOf(5) }; val a = T.afra().apply { cheatDays = setOf(5, 6) }
        assertTrue(Cheat.isSharedCheatDay(listOf(r, a), fri)); assertFalse(Cheat.isSharedCheatDay(listOf(r, a), fri + 1))
        assertFalse("one person is no household", Cheat.isSharedCheatDay(listOf(r), fri))
        assertEquals(2, Cheat.count(a, fri..fri + 6)); assertEquals("Friday", Cheat.dayName(5))
    }
}
