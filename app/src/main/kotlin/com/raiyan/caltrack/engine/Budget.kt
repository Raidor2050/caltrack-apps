package com.raiyan.caltrack.engine

import com.raiyan.caltrack.data.Food
import com.raiyan.caltrack.data.FoodDb
import kotlin.math.max
import kotlin.math.roundToInt

data class DayStat(val epochDay: Long, val kcal: Int, val spendBdt: Int, val waterMl: Int, val workoutKcal: Int, val protein: Float)
data class BudgetStatus(
    val weekly: Int, val spent: Int, val planned: Int, val remaining: Int,
    /** spent + plan groceries not bought yet. */
    val projected: Int, val onTrack: Boolean
)
data class ProteinValue(val food: Food, val proteinPerTaka: Float, val takaPer10gProtein: Float)

/** Money side. Reads Store's in-memory lists (no Android calls). */
object Budget {

    fun planCost(slots: List<PlanSlot>, people: List<Person>): Int = slots.sumOf { Planner.slotCost(it, people) }

    /** Log entries that cost money on their own (eating out, snacks bought) — plan meals come from groceries. */
    fun countsAsSpend(e: LogEntry) = e.source != "plan" && e.bought && e.priceBdt > 0

    private fun inRange(millis: Long, from: Long, toExclusive: Long): Boolean {
        val d = Dates.epochDay(millis); return d in from until toExclusive
    }

    fun weekSpend(epochDayStart: Long): Int = spendBetween(epochDayStart, epochDayStart + 7)

    fun spendBetween(fromDay: Long, toDayExclusive: Long): Int =
        Store.expenses.filter { inRange(it.timeMillis, fromDay, toDayExclusive) }.sumOf { it.amountBdt } +
            Store.log.filter { countsAsSpend(it) && inRange(it.timeMillis, fromDay, toDayExclusive) }.sumOf { it.priceBdt }

    /**
     * One row per day in [fromDay]..[toDay] inclusive. personId null = household.
     * For one person, shared Expenses are split evenly across the household.
     */
    fun dailyStats(personId: String?, fromDay: Long, toDay: Long): List<DayStat> {
        val n = max(1, Store.people.size)
        val log = Store.log.groupBy { Dates.epochDay(it.timeMillis) }
        val water = Store.water.groupBy { Dates.epochDay(it.timeMillis) }
        val work = Store.workouts.groupBy { Dates.epochDay(it.timeMillis) }
        val exp = Store.expenses.groupBy { Dates.epochDay(it.timeMillis) }
        val mine = { pid: String -> personId == null || pid == personId }
        return (fromDay..toDay).map { d ->
            val l = log[d].orEmpty().filter { mine(it.personId) }
            val expense = exp[d].orEmpty().sumOf { it.amountBdt }
            DayStat(
                epochDay = d,
                kcal = l.sumOf { it.kcal },
                spendBdt = l.filter { countsAsSpend(it) }.sumOf { it.priceBdt } + if (personId == null) expense else (expense.toDouble() / n).roundToInt(),
                waterMl = water[d].orEmpty().filter { mine(it.personId) }.sumOf { it.ml },
                workoutKcal = work[d].orEmpty().filter { mine(it.personId) }.sumOf { it.kcal },
                protein = l.fold(0f) { a, e -> a + e.protein }
            )
        }
    }

    fun kcalPerTaka(stats: List<DayStat>): Float {
        val spend = stats.sumOf { it.spendBdt }; return if (spend <= 0) 0f else stats.sumOf { it.kcal }.toFloat() / spend
    }

    fun takaPer100Kcal(stats: List<DayStat>): Float {
        val kcal = stats.sumOf { it.kcal }; return if (kcal <= 0) 0f else stats.sumOf { it.spendBdt } * 100f / kcal
    }

    /** Best-value protein foods (≥5 g protein and ≥15 % of kcal from protein), optionally only what [person] can eat. */
    fun cheapestProtein(limit: Int = 10, person: Person? = null): List<ProteinValue> =
        FoodDb.foods.filter { it.protein >= 5f && it.priceBdt > 0 && it.kcal > 0 && it.protein * 4f / it.kcal >= 0.15f && (person == null || Diet.fitsFood(it, person)) }
            .map { ProteinValue(it, it.protein / it.priceBdt, it.priceBdt * 10f / it.protein) }
            .sortedByDescending { it.proteinPerTaka }
            .take(limit)

    /** This week's money picture. [weekStart] defaults to the current budget week. */
    fun budgetStatus(weekly: Int = Store.settings.weeklyFoodBudget, weekStart: Long = Dates.weekStart(Dates.today(), Store.settings.weekStartsOn)): BudgetStatus {
        val spent = weekSpend(weekStart)
        val slots = Store.plan.filter { it.epochDay in weekStart until weekStart + 7 }
        val planned = planCost(slots, Store.people)
        val groceriesBought = Store.expenses.filter { it.category == "groceries" && inRange(it.timeMillis, weekStart, weekStart + 7) }.sumOf { it.amountBdt }
        val projected = spent + max(0, planned - groceriesBought)
        return BudgetStatus(weekly, spent, planned, weekly - spent, projected, projected <= weekly)
    }
}
