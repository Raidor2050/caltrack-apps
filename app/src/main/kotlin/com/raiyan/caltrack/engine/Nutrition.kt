package com.raiyan.caltrack.engine

import com.raiyan.caltrack.data.Exercise
import com.raiyan.caltrack.data.MealType
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/** Local-calendar helpers (system zone). Pure java.time, safe on the JVM. */
object Dates {
    fun zone(): ZoneId = ZoneId.systemDefault()
    fun today(): Long = LocalDate.now(zone()).toEpochDay()
    fun epochDay(millis: Long): Long = Instant.ofEpochMilli(millis).atZone(zone()).toLocalDate().toEpochDay()
    fun startMillis(epochDay: Long): Long = LocalDate.ofEpochDay(epochDay).atStartOfDay(zone()).toInstant().toEpochMilli()
    fun at(epochDay: Long, hour: Int, minute: Int = 0): Long =
        LocalDate.ofEpochDay(epochDay).atTime(hour.coerceIn(0, 23), minute.coerceIn(0, 59)).atZone(zone()).toInstant().toEpochMilli()
    /** Minutes since local midnight. */
    fun minuteOfDay(millis: Long): Int = Instant.ofEpochMilli(millis).atZone(zone()).let { it.hour * 60 + it.minute }
    /** Start of the budget week containing [epochDay]; weekStartsOn is a java.time.DayOfWeek value (1 Mon .. 7 Sun). */
    fun weekStart(epochDay: Long, weekStartsOn: Int = 6): Long {
        val dow = LocalDate.ofEpochDay(epochDay).dayOfWeek.value
        return epochDay - ((dow - weekStartsOn + 7) % 7)
    }
    /** "3:30 PM" or "15:30". */
    fun clock(minuteOfDay: Int, use24h: Boolean = false): String {
        val m = ((minuteOfDay % 1440) + 1440) % 1440
        val h = m / 60; val mm = m % 60
        if (use24h) return "%02d:%02d".format(h, mm)
        val h12 = if (h % 12 == 0) 12 else h % 12
        return "$h12:%02d %s".format(mm, if (h < 12) "AM" else "PM")
    }
}

data class Macros(val kcal: Int, val proteinG: Int, val carbsG: Int, val fatG: Int, val fiberG: Int)
data class Adaptive(val message: String, val kcal: Int)

object Nutrition {

    /** Share of the daily target each meal should take. */
    val mealShare: Map<MealType, Float> = mapOf(
        MealType.BREAKFAST to 0.25f, MealType.LUNCH to 0.35f, MealType.SNACK to 0.10f, MealType.DINNER to 0.30f
    )
    fun mealShare(m: MealType): Float = mealShare[m] ?: 0.25f

    /**
     * [p]'s share of the day for meal [m]: the usual shares, or with intermittent fasting only the meals that fit the
     * eating window, scaled up so they still add to the whole day (0 for a meal outside the window).
     */
    fun mealShare(p: Person, m: MealType): Float {
        val eaten = Fasting.meals(p)
        if (m !in eaten) return 0f
        val sum = eaten.sumOf { mealShare(it).toDouble() }.toFloat()
        return if (sum <= 0f) 0f else mealShare(m) / sum
    }

    /** Meals [p] eats (all four unless fasting leaves some outside the window). */
    fun meals(p: Person): List<MealType> = Fasting.meals(p)

    const val KCAL_PER_KG_FAT = 7700.0

    /** Mifflin-St Jeor. "unspecified" averages the male (+5) and female (−161) constants. */
    fun bmr(p: Person): Double {
        val s = when (p.sex) { "male" -> 5.0; "female" -> -161.0; else -> -78.0 }
        return 10.0 * p.weightKg + 6.25 * p.heightCm - 5.0 * p.ageYears + s
    }

    fun tdee(p: Person): Double = bmr(p) * p.activity.coerceIn(1.2f, 1.9f)

    fun floorKcal(p: Person): Int = when (p.sex) { "female" -> 1200; "male" -> 1500; else -> 1350 }

    fun isLosing(p: Person) = p.goalWeightKg < p.weightKg - 0.05f
    fun isGaining(p: Person) = p.goalWeightKg > p.weightKg + 0.05f

    /** Planned daily deficit (negative = surplus) before the safety floor. */
    fun plannedDeficit(p: Person): Int = when { isLosing(p) -> 500; isGaining(p) -> -300; else -> 0 }

    fun targetKcal(p: Person): Int {
        p.kcalTargetOverride?.let { return it }
        val raw = max(floorKcal(p).toDouble(), tdee(p) - plannedDeficit(p))
        return (raw / 10).roundToInt() * 10
    }

    /** Real daily deficit after the floor/override is applied. */
    fun actualDeficit(p: Person): Int = (tdee(p) - targetKcal(p)).roundToInt()

    fun proteinTargetG(p: Person): Int = (p.weightKg * if (isLosing(p)) 1.6f else 1.4f).roundToInt()

    fun fiberTargetG(p: Person): Int = (targetKcal(p) * 14 / 1000.0).roundToInt()

    fun waterGoalMl(p: Person): Int = p.waterGoalMl ?: max(1500, ((p.weightKg * 35f / 250f).roundToInt() * 250))

    /** Protein as set; fat 30 % of kcal; carbs the rest. */
    fun macros(p: Person): Macros {
        val k = targetKcal(p); val prot = proteinTargetG(p)
        val fat = (k * 0.30 / 9).roundToInt()
        val carbs = max(0, ((k - prot * 4 - fat * 9) / 4.0).roundToInt())
        return Macros(k, prot, carbs, fat, fiberTargetG(p))
    }

    fun mealKcal(p: Person, m: MealType): Int = (targetKcal(p) * mealShare(p, m)).roundToInt()

    fun bmi(p: Person): Float {
        val m = p.heightCm / 100f
        return if (m <= 0f) 0f else p.weightKg / (m * m)
    }

    /** WHO Asian cut-offs. */
    fun bmiLabel(bmi: Float): String = when {
        bmi < 18.5f -> "Underweight"; bmi < 23f -> "Healthy"; bmi < 27.5f -> "Overweight"; else -> "Obese"
    }

    /** Weeks to reach goal at the current daily deficit (or surplus), null if already there or no change planned. */
    fun weeksToGoal(p: Person): Float? {
        val diffKg = p.weightKg - p.goalWeightKg
        if (abs(diffKg) < 0.1f) return null
        val daily = actualDeficit(p)
        if (diffKg > 0 && daily <= 0) return null
        if (diffKg < 0 && daily >= 0) return null
        return (abs(diffKg) * KCAL_PER_KG_FAT / (abs(daily) * 7.0)).toFloat()
    }

    /** MET formula: kcal/min = MET × 3.5 × kg / 200. */
    fun exerciseKcal(e: Exercise, minutes: Float, kg: Float): Int = exerciseKcal(e.met, minutes, kg)
    fun exerciseKcal(met: Float, minutes: Float, kg: Float): Int = (met * 3.5f * kg / 200f * minutes).roundToInt()

    /**
     * With ≥14 days of weigh-ins, compares the actual trend (least-squares slope) with what the plan expects and
     * suggests a corrected target. [avgIntakeKcal] (mean logged kcal over the same span) makes it more accurate.
     * Returns null when there isn't enough data or the plan is within ~100 kcal.
     */
    fun adaptiveTarget(p: Person, weights: List<WeightEntry>, avgIntakeKcal: Double? = null): Adaptive? {
        val ws = weights.filter { it.personId == p.id }.sortedBy { it.timeMillis }
        if (ws.size < 5) return null
        val spanDays = (ws.last().timeMillis - ws.first().timeMillis) / 86_400_000.0
        if (spanDays < 14) return null
        val t0 = ws.first().timeMillis
        val xs = ws.map { (it.timeMillis - t0) / 86_400_000.0 }; val ys = ws.map { it.kg.toDouble() }
        val mx = xs.average(); val my = ys.average()
        val den = xs.sumOf { (it - mx) * (it - mx) }
        if (den <= 0) return null
        val slope = xs.indices.sumOf { (xs[it] - mx) * (ys[it] - my) } / den   // kg per day
        val current = targetKcal(p)
        val wantedDeficit = plannedDeficit(p)
        val corrected = if (avgIntakeKcal != null && avgIntakeKcal > 600) {
            // Energy balance: what you actually burn = what you ate + what the scale says you lost.
            val impliedTdee = avgIntakeKcal - slope * KCAL_PER_KG_FAT
            impliedTdee - wantedDeficit
        } else {
            val expectedSlope = -actualDeficit(p) / KCAL_PER_KG_FAT
            current - (slope - expectedSlope) * KCAL_PER_KG_FAT
        }
        // Never more than −1 % body weight a week; never below the floor.
        val maxLossDeficit = p.weightKg * 0.01 * KCAL_PER_KG_FAT / 7
        val bounded = max(max(floorKcal(p).toDouble(), tdee(p) - maxLossDeficit), corrected)
        val newKcal = (bounded / 10).roundToInt() * 10
        val delta = newKcal - current
        if (abs(delta) < 100) return null
        val weekly = slope * 7
        val trend = when {
            abs(weekly) < 0.05 -> "holding steady"
            weekly < 0 -> "losing about %.1f kg a week".format(-weekly)
            else -> "up about %.1f kg a week".format(weekly)
        }
        val msg = if (delta < 0)
            "You're $trend — slower than planned. Trying $newKcal kcal a day (${delta} kcal) should get things moving."
        else
            "You're $trend — faster than is easy to keep up. Eating $newKcal kcal a day (+$delta) helps protect muscle and energy."
        return Adaptive(msg, newKcal)
    }
}
