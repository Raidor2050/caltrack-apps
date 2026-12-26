package com.raiyan.caltrack.engine

import com.raiyan.caltrack.data.Food
import com.raiyan.caltrack.data.FoodCategory
import com.raiyan.caltrack.data.FoodDb
import kotlin.math.roundToInt

/** One dish the on-device model knows: its nutrition per 100 g and a typical serving. From assets/food_labels.tsv. */
data class DishInfo(
    val index: Int, val name: String, val foodId: String?, val kcal100: Int, val serving: Int,
    val protein100: Float, val carbs100: Float, val fat100: Float, val emoji: String
) {
    val usable: Boolean get() = kcal100 > 0 && serving > 0
}

/** A guess from the photo model: a dish and how sure the model is (0–1). */
data class FoodGuess(val dish: DishInfo, val confidence: Float) {
    /** The app's own food when the dish is in it, else a food built from the dish's per-100 g values. */
    fun food(): Food = dish.foodId?.let { FoodDb.byId(it) } ?: FoodGuesses.asFood(dish)
}

/** Pure helpers for the on-device food recognizer (no Android or TensorFlow types, so they unit-test on the JVM). */
object FoodGuesses {
    /** Id prefix for foods made from the model's table; they are not in FoodDb, so logs keep foodId null. */
    const val PREFIX = "ml:"

    /** Parses food_labels.tsv: index, name, foodId or -, kcal100, serving, protein100, carbs100, fat100, emoji. */
    fun parseTable(tsv: String): Map<Int, DishInfo> {
        val out = HashMap<Int, DishInfo>(2100)
        for (line in tsv.lineSequence()) {
            val f = line.split('\t')
            if (f.size < 9) continue
            val i = f[0].toIntOrNull() ?: continue
            out[i] = DishInfo(
                index = i, name = f[1].trim().ifEmpty { "Food" },
                foodId = f[2].trim().takeIf { it.isNotEmpty() && it != "-" && FoodDb.byId(it) != null },
                kcal100 = f[3].toIntOrNull() ?: 0, serving = f[4].toIntOrNull() ?: 0,
                protein100 = f[5].toFloatOrNull() ?: 0f, carbs100 = f[6].toFloatOrNull() ?: 0f, fat100 = f[7].toFloatOrNull() ?: 0f,
                emoji = f[8].trim().takeIf { it.isNotEmpty() && it != "-" } ?: "🍽️"
            )
        }
        return out
    }

    /**
     * The [k] likeliest usable dishes from the model's scores (one score per class; class 0 is "background").
     * Guesses under [minConfidence] are dropped, but the best one is kept if it is at least [floor].
     */
    fun top(scores: FloatArray, table: Map<Int, DishInfo>, k: Int = 3, minConfidence: Float = 0.05f, floor: Float = 0.02f): List<FoodGuess> {
        val order = scores.indices.filter { it > 0 && table[it]?.usable == true }.sortedByDescending { scores[it] }
        val picked = order.take(k).map { FoodGuess(table.getValue(it), scores[it].coerceIn(0f, 1f)) }
        val kept = picked.filter { it.confidence >= minConfidence }
        return if (kept.isNotEmpty()) kept else picked.take(1).filter { it.confidence >= floor }
    }

    /** Averages the scores of several photos of the same meal. */
    fun average(all: List<FloatArray>): FloatArray {
        if (all.isEmpty()) return FloatArray(0)
        val n = all.minOf { it.size }
        return FloatArray(n) { i -> all.sumOf { it[i].toDouble() }.toFloat() / all.size }
    }

    fun asFood(d: DishInfo): Food {
        val s = d.serving.coerceIn(10, 700)
        val k = s / 100f
        return Food(
            id = PREFIX + d.index, name = d.name, category = FoodCategory.CURRY,
            portion = "1 serving ($s g)", grams = s, kcal = (d.kcal100 * k).roundToInt(),
            protein = r1(d.protein100 * k), carbs = r1(d.carbs100 * k), fat = r1(d.fat100 * k), fiber = 0f,
            priceBdt = 0, emoji = d.emoji
        )
    }

    fun isModelFood(id: String?) = id != null && id.startsWith(PREFIX)

    fun percent(c: Float): String = "${(c * 100).roundToInt().coerceIn(1, 99)}%"

    private fun r1(v: Float) = (v * 10f).roundToInt() / 10f
}
