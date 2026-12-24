package com.raiyan.caltrack.engine

import com.raiyan.caltrack.data.MealType
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

class StoreTest {
    @Before fun reset() = T.resetStore()

    @Test fun saveLoadRoundTrip() {
        val now = T.at(13)
        val today = Dates.today()
        Store.updatePerson(T.raiyan().apply { weightKg = 81.5f; conditions = setOf(Person.IBS); fastEnabled = true; eatStartHour = 11; eatEndHour = 19; cheatDays = setOf(5) })
        Store.addLog(LogEntry(personId = "raiyan", timeMillis = now, meal = MealType.LUNCH, foodId = null, name = "Khichuri", emoji = "🍲", grams = 350, kcal = 520, protein = 18f, priceBdt = 120))
        Store.addWater("afra", 250, now)
        Store.addGoal(Goal(id = "raiyan:g1", personId = "raiyan", kind = GoalKind.WATER_DAYS, target = 5f))
        Store.updateCookOff(CookOff(today, mutableMapOf("raiyan" to "Biryani", "afra" to "Pasta"), mutableMapOf("raiyan" to 4, "afra" to 5)))
        Store.setPlan(Planner.generateWeek(today, Store.people, 7000))
        Store.settings.weeklyFoodBudget = 6500; Store.settings.onboarded = true
        val json = Store.toJson().toString()
        T.resetStore(listOf(T.afra()))                       // wipe
        assertTrue(Store.log.isEmpty())
        T.loadStore(JSONObject(json))
        assertEquals(json, Store.toJson().toString())        // byte-identical second save
        val r = Store.person("raiyan")
        assertEquals(81.5f, r.weightKg, 0.001f); assertEquals(setOf(Person.IBS), r.conditions)
        assertTrue(r.fastEnabled); assertEquals(11, r.eatStartHour); assertEquals(setOf(5), r.cheatDays)
        assertEquals("Khichuri", Store.log.single().name)
        assertEquals(250, Store.totalsFor("afra", today).waterMl)
        assertEquals(1, Store.goals.size); assertEquals(1, Store.cookOffs.size)
        assertEquals(28, Store.plan.size.coerceAtMost(28)); assertTrue(Store.plan.isNotEmpty())
        assertEquals(6500, Store.settings.weeklyFoodBudget); assertTrue(Store.settings.onboarded)
    }

    /** A file written by CalTrack 1.2.1: no fasting / cheat-day / cook-off / nudge fields. */
    @Test fun loadsVersion121File() {
        val day = Dates.today()
        val t = T.at(9)
        val old = """{"v":1,"migratedV2":true,
          "settings":{"currencySymbol":"৳","currencyCode":"BDT","weeklyFoodBudget":8000,"activePersonId":"afra","wakeHour":7,"sleepHour":23,"aiEnabled":false,"aiModel":"claude-sonnet-4-5","onboarded":true,"weekStartsOn":6,"use24h":false},
          "people":[
            {"id":"raiyan","name":"Raiyan","sex":"male","ageYears":30,"heightCm":175.0,"weightKg":80.0,"goalWeightKg":75.0,"activity":1.375,"avoidTags":[],"diet":"any","likes":["biryani"],"dislikes":["okra","ladies finger"],"waterGoalMl":null,"kcalTargetOverride":null,"colorIndex":0,"fitnessLevel":2,"conditions":[]},
            {"id":"afra","name":"Afra","sex":"female","ageYears":27,"heightCm":160.0,"weightKg":58.0,"goalWeightKg":56.0,"activity":1.375,"avoidTags":["beef"],"diet":"any","likes":[],"dislikes":[],"waterGoalMl":2200,"kcalTargetOverride":null,"colorIndex":1,"fitnessLevel":1,"conditions":["lactose"]}],
          "log":[{"id":"L1","personId":"afra","t":$t,"meal":"BREAKFAST","foodId":null,"name":"Paratha","emoji":"🫓","grams":120,"kcal":330,"kcalLow":300,"kcalHigh":360,"protein":6.0,"carbs":40.0,"fat":15.0,"fiber":2.0,"priceBdt":30,"photos":[],"source":"pick","bought":true}],
          "water":[{"id":"W1","personId":"afra","t":$t,"ml":500}],
          "workouts":[],"weights":[{"id":"K1","personId":"raiyan","t":$t,"kg":79.6}],
          "expenses":[],
          "plan":[{"id":"$day-LUNCH-afra+raiyan","day":$day,"meal":"LUNCH","recipeId":"x_unknown","personIds":["afra","raiyan"],"cooked":false}],
          "groceries":[],
          "goals":[{"id":"afra:g1","p":"afra","k":"WATER_DAYS","t":5.0,"s":0.0,"c":$t}]}"""
        T.loadStore(JSONObject(old))
        val a = Store.person("afra")
        assertEquals(2200, a.waterGoalMl); assertEquals(setOf("lactose"), a.conditions)
        assertFalse(a.fastEnabled); assertEquals(12, a.eatStartHour); assertEquals(20, a.eatEndHour); assertTrue(a.cheatDays.isEmpty())
        assertEquals(setOf("okra", "ladies finger"), Store.person("raiyan").dislikes)
        assertEquals(330, Store.totalsFor("afra", day).kcal); assertEquals(500, Store.totalsFor("afra", day).waterMl)
        assertFalse(Store.plan.single().cookOff)
        assertTrue(Store.cookOffs.isEmpty())
        assertEquals("afra", Store.settings.activePersonId); assertTrue(Store.settings.onboarded)
        assertEquals(1, Store.goals.size)
        // Everything that reads the store copes with the old data (unknown recipe id included).
        Planner.slotCost(Store.plan.single(), Store.people)
        Goals.progress(Store.goals.single())
        CookOffs.scoreboard()
        assertFalse(Store.toJson().toString().isEmpty())
    }

    @Test fun garbageFieldsDontCrashLoad() {
        T.loadStore(JSONObject("""{"people":[{"id":"raiyan","cheatDays":[0,9,"x",5],"eatStartHour":99}],"log":[{"bad":1}],"cookOffs":[{"day":"x"}]}"""))
        val r = Store.person("raiyan")
        assertEquals(setOf(5), r.cheatDays); assertEquals(23, r.eatStartHour)
    }

    @Test fun partnerMergeLeavesOwnDataAlone() {
        val today = Dates.today(); val t = T.at(12)
        Store.addLog(LogEntry(personId = "raiyan", timeMillis = t, meal = MealType.LUNCH, foodId = null, name = "Mine", emoji = "🍛", grams = 300, kcal = 600))
        Store.addWater("raiyan", 300, t)
        Store.addGoal(Goal(id = "raiyan:g", personId = "raiyan", kind = GoalKind.WATER_DAYS, target = 5f))
        val myJson = Store.person("raiyan").toJson().toString()
        val theirs = T.afra().apply { weightKg = 55f }
        Store.replacePartnerData("afra", today - 29,
            listOf(LogEntry(personId = "afra", timeMillis = t, meal = MealType.LUNCH, foodId = null, name = "Hers", emoji = "🥗", grams = 200, kcal = 350)),
            listOf(WaterEntry(personId = "afra", timeMillis = t, ml = 750)), emptyList(), emptyList(), theirs,
            listOf(Goal(id = "afra:g", personId = "afra", kind = GoalKind.KCAL_DAYS, target = 4f)), emptyList(), "afra:")
        assertEquals(600, Store.totalsFor("raiyan", today).kcal); assertEquals(300, Store.totalsFor("raiyan", today).waterMl)
        assertEquals(350, Store.totalsFor("afra", today).kcal); assertEquals(750, Store.totalsFor("afra", today).waterMl)
        assertEquals(myJson, Store.person("raiyan").toJson().toString())
        assertEquals(55f, Store.person("afra").weightKg, 0.01f)
        assertEquals(setOf("raiyan:g", "afra:g"), Store.goals.map { it.id }.toSet())
        // A second snapshot replaces (not duplicates) the partner's window.
        Store.replacePartnerData("afra", today - 29, emptyList(), listOf(WaterEntry(personId = "afra", timeMillis = t, ml = 100)),
            emptyList(), emptyList(), null, emptyList(), emptyList(), "afra:")
        assertEquals(100, Store.totalsFor("afra", today).waterMl); assertEquals(0, Store.totalsFor("afra", today).kcal)
        assertEquals(600, Store.totalsFor("raiyan", today).kcal)
        assertEquals(setOf("raiyan:g"), Store.goals.map { it.id }.toSet())
    }
}
