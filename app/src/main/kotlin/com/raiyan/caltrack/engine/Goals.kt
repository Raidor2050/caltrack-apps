package com.raiyan.caltrack.engine

import com.raiyan.caltrack.Flavor
import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Kinds of goal. Weekly kinds count days (or sessions) in the current budget week. */
enum class GoalKind(val emoji: String, val title: String, val unit: String, val defaultTarget: Float, val weekly: Boolean) {
    WEIGHT("⚖️", "Reach a weight", "kg", 0f, false),
    KCAL_DAYS("🎯", "Stay within calories", "days a week", 5f, true),
    PROTEIN_DAYS("💪", "Hit protein", "days a week", 4f, true),
    WATER_DAYS("💧", "Drink my water goal", "days a week", 5f, true),
    WORKOUTS("🏃", "Work out", "times a week", 3f, true),
    STREAK("🔥", "Log meals every day", "days in a row", 7f, false),
    BUDGET("🛒", "Stay within the food budget", "this week", 1f, true)
}

/** A goal. personId "both" means a shared household goal. */
data class Goal(
    var id: String = Flavor.ME + ":" + newId(),
    var personId: String,
    var kind: GoalKind,
    var target: Float,
    var startValue: Float = 0f,
    var createdMillis: Long = System.currentTimeMillis()
) {
    fun toJson(): JSONObject = JSONObject().put("id", id).put("p", personId).put("k", kind.name)
        .put("t", target.toDouble()).put("s", startValue.toDouble()).put("c", createdMillis)
    companion object {
        fun fromJson(o: JSONObject): Goal? = runCatching {
            Goal(o.getString("id"), o.getString("p"), GoalKind.valueOf(o.getString("k")), o.optDouble("t", 0.0).toFloat(),
                o.optDouble("s", 0.0).toFloat(), o.optLong("c", 0L))
        }.getOrNull()
    }
}

data class GoalProgress(val fraction: Float, val headline: String, val detail: String, val done: Boolean)

object Goals {
    fun title(g: Goal): String = when (g.kind) {
        GoalKind.WEIGHT -> "Reach ${fmt1(g.target)} kg"
        GoalKind.STREAK -> "Log meals ${g.target.toInt()} days in a row"
        GoalKind.BUDGET -> "Stay within the food budget"
        else -> "${g.kind.title} ${g.target.toInt()} ${g.kind.unit}"
    }

    private fun fmt1(v: Float) = ((v * 10).roundToInt() / 10f).let { if (it % 1f == 0f) it.toInt().toString() else it.toString() }

    /** Days of the current budget week up to today. */
    private fun weekDays(): LongRange {
        val today = Dates.today()
        return Dates.weekStart(today, Store.settings.weekStartsOn)..today
    }

    fun progress(g: Goal): GoalProgress {
        val p = if (g.personId == "both") null else Store.people.firstOrNull { it.id == g.personId }
        return when (g.kind) {
            GoalKind.WEIGHT -> {
                val pr = p ?: return GoalProgress(0f, "—", "", false)
                val now = Store.weightsFor(pr.id).lastOrNull()?.kg ?: pr.weightKg
                val start = if (g.startValue > 0f) g.startValue else now
                val total = abs(start - g.target)
                val doneSoFar = if (start >= g.target) start - now else now - start
                val f = if (total < 0.05f) 1f else (doneSoFar / total).coerceIn(0f, 1f)
                val left = abs(now - g.target)
                GoalProgress(f, if (f >= 1f) "Reached" else "${fmt1(left)} kg to go", "Now ${fmt1(now)} kg · started at ${fmt1(start)} kg", f >= 1f)
            }
            GoalKind.STREAK -> {
                val pr = p ?: return GoalProgress(0f, "—", "", false)
                val s = Store.streak(pr.id)
                GoalProgress(min(1f, s / max(1f, g.target)), "$s of ${g.target.toInt()} days", if (s == 0) "Log a meal today to start" else "Keep it going today", s >= g.target)
            }
            GoalKind.BUDGET -> {
                val b = Budget.budgetStatus()
                val f = if (b.weekly > 0) (b.spent / b.weekly.toFloat()) else 0f
                GoalProgress(min(1f, f), "${Store.settings.currencySymbol}${b.spent} of ${b.weekly}",
                    if (b.onTrack) "On track for the week" else "Projected over by ${Store.settings.currencySymbol}${b.projected - b.weekly}", false)
            }
            else -> {
                val pr = p ?: return GoalProgress(0f, "—", "", false)
                // Cheat days don't count against calorie and protein goals: skip them and shrink the target.
                val cheatAware = g.kind == GoalKind.KCAL_DAYS || g.kind == GoalKind.PROTEIN_DAYS
                val weekStart = Dates.weekStart(Dates.today(), Store.settings.weekStartsOn)
                val cheats = if (cheatAware) Cheat.count(pr, weekStart..weekStart + 6) else 0
                val days = weekDays().filter { !(cheatAware && Cheat.isCheatDay(pr, it)) }
                val count = when (g.kind) {
                    GoalKind.WORKOUTS -> days.sumOf { Store.workoutsFor(pr.id, it).size }
                    else -> days.count { d ->
                        val t = Store.totalsFor(pr.id, d)
                        when (g.kind) {
                            GoalKind.KCAL_DAYS -> t.kcal > 0 && (d < Dates.today() || t.kcal > Nutrition.targetKcal(pr) * 0.6f) && t.kcal <= Nutrition.targetKcal(pr) + t.workoutKcal
                            GoalKind.PROTEIN_DAYS -> t.protein >= Nutrition.proteinTargetG(pr)
                            GoalKind.WATER_DAYS -> t.waterMl >= Nutrition.waterGoalMl(pr)
                            else -> false
                        }
                    }
                }
                val target = max(1, min(g.target.toInt() - cheats, 7 - cheats))
                val left = (weekStart + 6 - Dates.today()).toInt()
                val cheatNote = if (cheats == 0) "" else " · " + (if (cheats == 1) "1 cheat day" else "$cheats cheat days") +
                    " off (target $target)"
                GoalProgress(min(1f, count / target.toFloat()), "$count of $target this week",
                    (if (count >= target) "Done for this week" else "${target - count} to go · $left day" + (if (left == 1) "" else "s") + " left") + cheatNote,
                    count >= target)
            }
        }
    }

    fun forPerson(id: String): List<Goal> = Store.goals.filter { it.personId == id }
    fun shared(): List<Goal> = Store.goals.filter { it.personId == "both" }
}
