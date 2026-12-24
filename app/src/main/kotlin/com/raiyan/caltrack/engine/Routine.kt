package com.raiyan.caltrack.engine

import com.raiyan.caltrack.data.ExerciseDb
import kotlin.math.max
import kotlin.math.roundToInt

data class RoutineItem(val exerciseId: String, val sets: Int, val reps: Int, val seconds: Int, val restSeconds: Int = 30) {
    /** Rough time incl. rest: ~3 s per rep. */
    val estSeconds: Int get() = sets * (if (reps > 0) reps * 3 else seconds) + max(0, sets - 1) * restSeconds + 15
}

/** Daily 12–20 min no-equipment routine; rotates by day, scaled by Person.fitnessLevel. Pure. */
object Routine {

    private data class Day(val title: String, val focus: String, val ids: List<String>)

    // Easier substitutes when an exercise is above the person's level.
    private val EASIER = mapOf(
        "push_up" to "knee_push_up", "burpee" to "jumping_jack", "mountain_climber" to "march_in_place",
        "high_knees" to "march_in_place", "lunge" to "squat", "side_plank" to "plank",
        "wall_sit" to "glute_bridge", "step_up" to "squat"
    )

    private val WEEK = listOf(
        Day("Lower-body strength", "strength", listOf("march_in_place", "squat", "lunge", "glute_bridge", "calf_raise", "wall_sit", "hamstring_stretch")),
        Day("Cardio & core", "cardio", listOf("jumping_jack", "high_knees", "mountain_climber", "dead_bug", "plank", "bird_dog", "childs_pose")),
        Day("Upper body & back", "strength", listOf("arm_circles", "push_up", "superman", "knee_push_up", "plank", "side_plank", "cat_cow")),
        Day("Core burner", "core", listOf("march_in_place", "crunch", "dead_bug", "bird_dog", "side_plank", "mountain_climber", "childs_pose")),
        Day("Full-body strength", "strength", listOf("jumping_jack", "squat", "push_up", "step_up", "glute_bridge", "burpee", "hip_flexor_stretch")),
        Day("Easy cardio", "cardio", listOf("march_in_place", "jumping_jack", "high_knees", "step_up", "calf_raise", "plank", "hamstring_stretch")),
        Day("Mobility & recovery", "mobility", listOf("arm_circles", "cat_cow", "hip_flexor_stretch", "hamstring_stretch", "childs_pose", "bird_dog"))
    )

    private fun dayOf(epochDay: Long) = WEEK[(((epochDay % 7) + 7) % 7).toInt()]

    fun title(epochDay: Long): String = dayOf(epochDay).title
    /** "strength" | "cardio" | "core" | "mobility" */
    fun focus(epochDay: Long): String = dayOf(epochDay).focus

    fun today(person: Person, epochDay: Long = Dates.today()): List<RoutineItem> {
        val level = person.fitnessLevel.coerceIn(1, 3)
        val repScale = floatArrayOf(0.8f, 1f, 1.25f)[level - 1]
        val secScale = floatArrayOf(0.75f, 1f, 1.33f)[level - 1]
        val day = dayOf(epochDay)
        val used = HashSet<String>()
        val items = ArrayList<RoutineItem>()
        for (raw in day.ids) {
            var id = raw
            var e = ExerciseDb.byId(id)
            while (e != null && e.level > level && EASIER[id] != null) { id = EASIER.getValue(id); e = ExerciseDb.byId(id) }
            if (e == null || !used.add(id)) continue
            val mobility = e.kind.name == "MOBILITY"
            val warmOrCool = raw == day.ids.first() || raw == day.ids.last()
            val sets = when {
                mobility || warmOrCool -> max(1, e.defaultSets - 1)
                else -> (e.defaultSets + level - 2).coerceIn(2, 4)
            }
            val reps = if (e.defaultReps > 0) max(4, (e.defaultReps * repScale).roundToInt()) else 0
            var secs = if (e.defaultReps > 0) 0 else max(15, (e.defaultSeconds * secScale).roundToInt() / 5 * 5)
            if (warmOrCool && e.id == "march_in_place") secs = 120 + level * 30   // a 2–3 min warm-up, not the full 10
            items.add(RoutineItem(id, sets, reps, secs, restSeconds = if (mobility) 10 else 45 - level * 5))
        }
        // Fit into 12–20 minutes: add a set to main moves if short, trim if long.
        var guard = 0
        while (totalSeconds(items) < 12 * 60 && guard++ < 20) {
            val i = items.indices.drop(1).dropLast(1).minByOrNull { items[it].sets } ?: break
            items[i] = items[i].copy(sets = items[i].sets + 1)
        }
        guard = 0
        while (totalSeconds(items) > 20 * 60 && guard++ < 20) {
            val i = items.indices.maxByOrNull { items[it].sets } ?: break
            if (items[i].sets <= 1) break
            items[i] = items[i].copy(sets = items[i].sets - 1)
        }
        return items
    }

    fun totalSeconds(items: List<RoutineItem>): Int = items.sumOf { it.estSeconds }
    fun minutes(items: List<RoutineItem>): Int = (totalSeconds(items) / 60.0).roundToInt()

    fun kcal(items: List<RoutineItem>, kg: Float): Int = items.sumOf {
        val met = ExerciseDb.byId(it.exerciseId)?.met ?: 3.5f
        Nutrition.exerciseKcal(met, it.estSeconds / 60f, kg)
    }
}
