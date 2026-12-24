package com.raiyan.caltrack.engine

import com.raiyan.caltrack.data.Ingredient
import com.raiyan.caltrack.data.MealType
import com.raiyan.caltrack.data.Recipe
import com.raiyan.caltrack.data.RecipeDb
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

class PlannerTest {
    private val monday = T.nextDow(1)
    @Before fun reset() = T.resetStore()

    private fun week(people: List<Person>, seed: Long = monday) = Planner.generateWeek(monday, people, 7000, seed)
    private fun recipe(s: PlanSlot) = RecipeDb.byId(s.recipeId)!!

    @Test fun plansEveryMealForTwoPeople() {
        val plan = week(listOf(T.raiyan(), T.afra()))
        assertEquals(7, plan.map { it.epochDay }.distinct().size)
        for (d in 0 until 7) for (m in MealType.values())
            assertTrue("missing ${m} on day $d", plan.any { it.epochDay == monday + d && it.meal == m })
        plan.forEach { assertNotNull("unknown recipe ${it.recipeId}", RecipeDb.byId(it.recipeId)) }
    }

    @Test fun mostSlotsAreCore() {
        for (seed in listOf(monday, 1L, 42L, 777L)) {
            val plan = week(listOf(T.raiyan(), T.afra()), seed)
            val core = plan.count { Planner.isCore(recipe(it)) }
            assertTrue("only $core of ${plan.size} slots are core (seed $seed)", core * 2 > plan.size)
        }
    }

    @Test fun noRecipeTwiceWithinThreeDays() {
        val plan = week(listOf(T.raiyan(), T.afra()))
        val clashes = plan.flatMap { x -> plan.filter { y -> y !== x && y.recipeId == x.recipeId && Math.abs(y.epochDay - x.epochDay) in 1..2 }.map { x.recipeId } }
        assertTrue("repeats within 3 days: $clashes", clashes.isEmpty())
    }

    @Test fun okraDislikeIsHonoured() {
        val r = T.raiyan()
        assertTrue("okra" in r.dislikes)
        val bhindi = Recipe("t_bhindi", "Bhindi bhaji", "🥘", setOf(MealType.LUNCH), 2, 300, 8f, 30f, 12f, 6f, 20, setOf("vegetarian"),
            listOf(Ingredient("Ladies finger", 300f, "g", 60, "Produce"), Ingredient("Onion", 1f, "pc", 10, "Produce")), emptyList())
        val dheros = bhindi.copy(id = "t_dheros", name = "Dherosh bhaji", ingredients = listOf(Ingredient("Okra (dherosh)", 300f, "g", 60, "Produce")))
        assertFalse(Diet.fitsRecipe(bhindi, r)); assertFalse(Diet.fitsRecipe(dheros, r))
        assertTrue("Afra has no okra dislike", Diet.fitsRecipe(bhindi, T.afra()))
        assertFalse("shared dish must suit both", Diet.fitsGroup(bhindi, listOf(r, T.afra())))
        val plan = week(listOf(r, T.afra()))
        plan.filter { "raiyan" in it.personIds }.forEach { assertFalse("${it.recipeId} has okra", Diet.dislikeHit(Diet.recipeText(recipe(it)), r)) }
        // A dislike of something the database does use is honoured too.
        val noEgg = T.raiyan().apply { dislikes = dislikes + "egg" }
        week(listOf(noEgg, T.afra())).filter { "raiyan" in it.personIds }
            .forEach { assertFalse("${it.recipeId} has egg", Diet.dislikeHit(Diet.recipeText(recipe(it)), noEgg)) }
    }

    @Test fun lactosePersonNeverGetsUnswappedDairy() {
        val afra = T.afra().apply { conditions = setOf(Person.LACTOSE) }
        val plan = week(listOf(T.raiyan(), afra))
        var dairySlots = 0
        plan.filter { "afra" in it.personIds }.forEach { s ->
            val r = recipe(s)
            val dairy = Lactose.dairyIngredients(r)
            if (dairy.isNotEmpty()) dairySlots++
            dairy.forEach { assertNotNull("${r.id}: no swap for ${it.name}", Swaps.lactoseFree(it.name)) }
            val swapped = Swaps.applyLactose(r.ingredients)
            assertTrue("${r.id} still has dairy after swaps: ${swapped.filter { Lactose.isDairy(it.name) }}", swapped.none { Lactose.isDairy(it.name) })
            assertTrue(Diet.fitsRecipe(r, afra))
        }
        // Somewhere in the DB there is dairy that can't be swapped (e.g. condensed milk), and it is excluded.
        val unswappable = RecipeDb.recipes.filter { r -> Lactose.dairyIngredients(r).any { Swaps.lactoseFree(it.name) == null } }
        unswappable.forEach { assertFalse("${it.id} should not fit", Diet.fitsRecipe(it, afra)) }
    }

    @Test fun fastingPersonGetsNoBreakfast() {
        val afra = T.afra().apply { fastEnabled = true; eatStartHour = 12; eatEndHour = 20 }
        assertEquals(listOf(MealType.LUNCH, MealType.SNACK, MealType.DINNER), Fasting.meals(afra))
        assertEquals(0f, Nutrition.mealShare(afra, MealType.BREAKFAST), 0f)
        val sum = MealType.values().sumOf { Nutrition.mealShare(afra, it).toDouble() }
        assertEquals(1.0, sum, 0.001)
        val plan = week(listOf(T.raiyan(), afra))
        assertTrue(plan.none { it.meal == MealType.BREAKFAST && "afra" in it.personIds })
        assertEquals(7, plan.count { it.meal == MealType.BREAKFAST && it.personIds == setOf("raiyan") })
        assertTrue(plan.filter { it.meal == MealType.DINNER }.all { "afra" in it.personIds })
    }

    @Test fun sharedFridayCheatDayGivesCookOffDinner() {
        val r = T.raiyan().apply { cheatDays = setOf(5) }; val a = T.afra().apply { cheatDays = setOf(5) }
        val friday = T.nextDow(5, monday)
        val plan = week(listOf(r, a))
        val dinner = plan.filter { it.epochDay == friday && it.meal == MealType.DINNER }
        assertEquals(1, dinner.size)
        assertTrue("Friday dinner should be a cook-off", dinner[0].cookOff)
        assertEquals(setOf("raiyan", "afra"), dinner[0].personIds)
        assertTrue("no other cook-offs", plan.filter { it.cookOff }.all { it.epochDay == friday && it.meal == MealType.DINNER })
        // Only one person's cheat day: no cook-off.
        val plan2 = week(listOf(r, T.afra()))
        assertTrue(plan2.none { it.cookOff })
    }

    @Test fun swapCyclesToAnotherFittingRecipe() {
        val people = listOf(T.raiyan(), T.afra().apply { conditions = setOf(Person.LACTOSE) })
        val plan = week(people)
        val slot = plan.first { it.meal == MealType.LUNCH && it.personIds.size == 2 }
        val next = Planner.swap(slot, people, plan)!!
        assertNotEquals(slot.recipeId, next.recipeId)
        assertEquals(slot.id, next.id)
        assertTrue(Diet.fitsGroup(RecipeDb.byId(next.recipeId)!!, people))
    }

    @Test fun deterministicForSeed() {
        val p = listOf(T.raiyan(), T.afra())
        assertEquals(week(p, 9L).map { it.recipeId }, week(p, 9L).map { it.recipeId })
    }
}
