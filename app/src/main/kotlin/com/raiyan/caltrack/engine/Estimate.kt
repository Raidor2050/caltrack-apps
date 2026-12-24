package com.raiyan.caltrack.engine

import com.raiyan.caltrack.data.Food
import com.raiyan.caltrack.data.MealType
import kotlin.math.roundToInt

data class Est(
    val kcal: Int, val low: Int, val high: Int,
    val protein: Float, val carbs: Float, val fat: Float, val fiber: Float,
    val priceBdt: Int, val grams: Int
)

/** Offline portion estimate from the bundled FoodDb (no AI). Pure. */
object Estimate {

    private val OIL_EXTRA = floatArrayOf(0f, 0.08f, 0.20f)

    /**
     * Scales by grams / food.grams when the user weighed it, else by [portionMultiplier].
     * [oil] 0 light, 1 normal, 2 oily — adds 0 / +8 % / +20 % kcal as fat.
     * Range is ±12 % with a weight, ±30 % when the portion is a guess.
     */
    fun forFood(food: Food, grams: Int?, portionMultiplier: Float = 1f, oil: Int = 0): Est {
        val factor = if (grams != null && grams > 0 && food.grams > 0) grams.toFloat() / food.grams
                     else portionMultiplier.coerceIn(0.1f, 10f)
        val base = food.kcal * factor
        val extra = base * OIL_EXTRA[oil.coerceIn(0, 2)]
        val kcal = base + extra
        val spread = if (grams != null && grams > 0) 0.12f else 0.30f
        return Est(
            kcal = kcal.roundToInt(),
            low = (kcal * (1 - spread)).roundToInt(),
            high = (kcal * (1 + spread)).roundToInt(),
            protein = round1(food.protein * factor),
            carbs = round1(food.carbs * factor),
            fat = round1(food.fat * factor + extra / 9f),
            fiber = round1(food.fiber * factor),
            priceBdt = (food.priceBdt * factor).roundToInt(),
            grams = grams ?: (food.grams * factor).roundToInt()
        )
    }

    fun toLogEntry(food: Food, est: Est, personId: String, meal: MealType, timeMillis: Long = System.currentTimeMillis(),
                   photoPaths: List<String> = emptyList(), source: String = "pick") = LogEntry(
        personId = personId, timeMillis = timeMillis, meal = meal, foodId = food.id, name = food.name, emoji = food.emoji,
        grams = est.grams, kcal = est.kcal, kcalLow = est.low, kcalHigh = est.high, protein = est.protein,
        carbs = est.carbs, fat = est.fat, fiber = est.fiber, priceBdt = est.priceBdt, photoPaths = photoPaths, source = source
    )

    /** Meal a log made at [millis] most likely belongs to. */
    fun mealAt(millis: Long): MealType {
        val h = Dates.minuteOfDay(millis) / 60
        return when { h < 11 -> MealType.BREAKFAST; h < 16 -> MealType.LUNCH; h < 19 -> MealType.SNACK; else -> MealType.DINNER }
    }

    internal fun round1(v: Float) = (v * 10f).roundToInt() / 10f
}
