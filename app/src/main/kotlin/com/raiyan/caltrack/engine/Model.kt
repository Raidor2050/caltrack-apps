package com.raiyan.caltrack.engine

import com.raiyan.caltrack.data.MealType
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

// Mutable app state. Every class round-trips through org.json (toJson / fromJson) for Store's single file.
// Mutate only on the main thread, then call the matching Store.update*() so listeners + disk + widget refresh.

fun newId(): String = UUID.randomUUID().toString()

data class Person(
    var id: String,
    var name: String,
    var sex: String = "unspecified",          // "male" | "female" | "unspecified"
    var ageYears: Int = 28,
    var heightCm: Float = 165f,
    var weightKg: Float = 65f,
    var goalWeightKg: Float = 65f,
    var activity: Float = 1.375f,             // 1.2 .. 1.9
    var avoidTags: Set<String> = emptySet(),  // hard restrictions, Food/Recipe tag vocabulary
    var diet: String = "any",                 // "any" | "vegetarian" | "vegan" | "pescatarian"
    var likes: Set<String> = emptySet(),
    var dislikes: Set<String> = emptySet(),
    var waterGoalMl: Int? = null,
    var kcalTargetOverride: Int? = null,
    var colorIndex: Int = 0,
    var fitnessLevel: Int = 1,                // 1 easy .. 3 hard
    /** Health conditions the planner respects: "ibs", "lactose". General guidance, not medical advice. */
    var conditions: Set<String> = emptySet(),
    /** Intermittent fasting: eat only between [eatStartHour] and [eatEndHour] (local hours, 0..23; end may be past midnight). */
    var fastEnabled: Boolean = false,
    var eatStartHour: Int = 12,
    var eatEndHour: Int = 20,
    /** Cheat days as java.time.DayOfWeek values (1 Mon .. 7 Sun). */
    var cheatDays: Set<Int> = emptySet(),
    /** Days with one cheat meal (dinner), as DayOfWeek values. */
    var cheatMealDays: Set<Int> = emptySet(),
    /** The fast as it really happened: when the current/last fast was started and ended (0 = never). */
    var fastStartedAt: Long = 0L,
    var fastEndedAt: Long = 0L,
    /** Completed fasts, oldest first (at most [FastRecord.KEEP]). */
    var fastLog: List<FastRecord> = emptyList()
) {
    fun toJson(): JSONObject = JSONObject()
        .put("id", id).put("name", name).put("sex", sex).put("ageYears", ageYears)
        .put("heightCm", heightCm.toDouble()).put("weightKg", weightKg.toDouble())
        .put("goalWeightKg", goalWeightKg.toDouble()).put("activity", activity.toDouble())
        .put("avoidTags", avoidTags.toJsonArray()).put("diet", diet)
        .put("likes", likes.toJsonArray()).put("dislikes", dislikes.toJsonArray())
        .put("waterGoalMl", waterGoalMl ?: JSONObject.NULL)
        .put("kcalTargetOverride", kcalTargetOverride ?: JSONObject.NULL)
        .put("colorIndex", colorIndex).put("fitnessLevel", fitnessLevel)
        .put("conditions", conditions.toJsonArray())
        .put("fastEnabled", fastEnabled).put("eatStartHour", eatStartHour).put("eatEndHour", eatEndHour)
        .put("cheatDays", JSONArray().also { a -> cheatDays.sorted().forEach { a.put(it) } })
        .put("cheatMealDays", JSONArray().also { a -> cheatMealDays.sorted().forEach { a.put(it) } })
        .put("fastStartedAt", fastStartedAt).put("fastEndedAt", fastEndedAt)
        .put("fastLog", JSONArray().also { a -> fastLog.forEach { a.put(it.toJson()) } })

    companion object {
        const val IBS = "ibs"
        const val LACTOSE = "lactose"
        val RAIYAN_DISLIKES = setOf("ladies finger", "okra", "dherosh", "dharosh", "bhindi")

        fun raiyan() = Person(id = "raiyan", name = "Raiyan", colorIndex = 0, dislikes = RAIYAN_DISLIKES)
        fun afra() = Person(id = "afra", name = "Afra", colorIndex = 1)
        fun defaults() = listOf(raiyan(), afra())

        fun fromJson(o: JSONObject) = Person(
            id = o.getString("id"), name = o.optString("name", "Me"),
            sex = o.optString("sex", "unspecified"), ageYears = o.optInt("ageYears", 28),
            heightCm = o.optDouble("heightCm", 165.0).toFloat(), weightKg = o.optDouble("weightKg", 65.0).toFloat(),
            goalWeightKg = o.optDouble("goalWeightKg", o.optDouble("weightKg", 65.0)).toFloat(),
            activity = o.optDouble("activity", 1.375).toFloat(),
            avoidTags = o.optJSONArray("avoidTags").toStringSet(), diet = o.optString("diet", "any"),
            likes = o.optJSONArray("likes").toStringSet(), dislikes = o.optJSONArray("dislikes").toStringSet(),
            waterGoalMl = o.optIntOrNull("waterGoalMl"), kcalTargetOverride = o.optIntOrNull("kcalTargetOverride"),
            colorIndex = o.optInt("colorIndex", 0), fitnessLevel = o.optInt("fitnessLevel", 1).coerceIn(1, 3),
            conditions = o.optJSONArray("conditions").toStringSet(),
            fastEnabled = o.optBoolean("fastEnabled", false),
            eatStartHour = o.optInt("eatStartHour", 12).coerceIn(0, 23), eatEndHour = o.optInt("eatEndHour", 20).coerceIn(0, 23),
            cheatDays = o.optJSONArray("cheatDays").let { a ->
                if (a == null) emptySet() else (0 until a.length()).map { a.optInt(it, 0) }.filter { it in 1..7 }.toSet()
            },
            cheatMealDays = o.optJSONArray("cheatMealDays").let { a ->
                if (a == null) emptySet() else (0 until a.length()).map { a.optInt(it, 0) }.filter { it in 1..7 }.toSet()
            },
            fastStartedAt = o.optLong("fastStartedAt", 0L).coerceAtLeast(0L), fastEndedAt = o.optLong("fastEndedAt", 0L).coerceAtLeast(0L),
            fastLog = o.optJSONArray("fastLog").mapObjects { FastRecord.fromJson(it) }.filterNotNull().sortedBy { it.start }.takeLast(FastRecord.KEEP)
        )
    }
}

/** One completed fast: [start]..[end] (millis) against a goal of [goalHours]. */
data class FastRecord(val start: Long, val end: Long, val goalHours: Int) {
    val hours: Float get() = ((end - start).coerceAtLeast(0L) / 3_600_000f)
    /** Met the goal (with 10 minutes' grace). */
    val met: Boolean get() = end - start >= goalHours * 3_600_000L - 10 * 60_000L
    fun toJson(): JSONObject = JSONObject().put("s", start).put("e", end).put("g", goalHours)
    companion object {
        const val KEEP = 30
        /** Null for anything that isn't a sane fast (under 0 or over 72 h, no goal). */
        fun fromJson(o: JSONObject): FastRecord? {
            val s = o.optLong("s", 0L); val e = o.optLong("e", 0L); val g = o.optInt("g", 16)
            return if (s <= 0L || e <= s || e - s > 72 * 3_600_000L) null else FastRecord(s, e, g.coerceIn(1, 23))
        }
    }
}

data class LogEntry(
    var id: String = newId(),
    var personId: String,
    var timeMillis: Long,
    var meal: MealType,
    var foodId: String?,
    var name: String,
    var emoji: String,
    var grams: Int,
    var kcal: Int,
    var kcalLow: Int = kcal,
    var kcalHigh: Int = kcal,
    var protein: Float = 0f,
    var carbs: Float = 0f,
    var fat: Float = 0f,
    var fiber: Float = 0f,
    var priceBdt: Int = 0,
    var photoPaths: List<String> = emptyList(),
    var source: String = "pick",              // "pick" | "photo_ai" | "manual" | "plan"
    /** false = home-cooked from groceries already counted as an Expense; Budget then skips priceBdt. */
    var bought: Boolean = true
) {
    fun toJson(): JSONObject = JSONObject()
        .put("id", id).put("personId", personId).put("t", timeMillis).put("meal", meal.name)
        .put("foodId", foodId ?: JSONObject.NULL).put("name", name).put("emoji", emoji).put("grams", grams)
        .put("kcal", kcal).put("kcalLow", kcalLow).put("kcalHigh", kcalHigh)
        .put("protein", protein.toDouble()).put("carbs", carbs.toDouble()).put("fat", fat.toDouble())
        .put("fiber", fiber.toDouble()).put("priceBdt", priceBdt)
        .put("photos", photoPaths.toJsonArray()).put("source", source).put("bought", bought)

    companion object {
        fun fromJson(o: JSONObject) = LogEntry(
            id = o.getString("id"), personId = o.getString("personId"), timeMillis = o.getLong("t"),
            meal = mealOf(o.optString("meal")), foodId = o.optStringOrNull("foodId"),
            name = o.optString("name"), emoji = o.optString("emoji", "🍽️"), grams = o.optInt("grams"),
            kcal = o.optInt("kcal"), kcalLow = o.optInt("kcalLow", o.optInt("kcal")), kcalHigh = o.optInt("kcalHigh", o.optInt("kcal")),
            protein = o.optDouble("protein", 0.0).toFloat(), carbs = o.optDouble("carbs", 0.0).toFloat(),
            fat = o.optDouble("fat", 0.0).toFloat(), fiber = o.optDouble("fiber", 0.0).toFloat(),
            priceBdt = o.optInt("priceBdt"), photoPaths = o.optJSONArray("photos").toStringList(),
            source = o.optString("source", "pick"), bought = o.optBoolean("bought", true)
        )
    }
}

data class WaterEntry(var id: String = newId(), var personId: String, var timeMillis: Long, var ml: Int) {
    fun toJson(): JSONObject = JSONObject().put("id", id).put("personId", personId).put("t", timeMillis).put("ml", ml)
    companion object {
        fun fromJson(o: JSONObject) = WaterEntry(o.getString("id"), o.getString("personId"), o.getLong("t"), o.optInt("ml"))
    }
}

data class WorkoutEntry(
    var id: String = newId(), var personId: String, var timeMillis: Long, var exerciseId: String,
    var sets: Int = 0, var reps: Int = 0, var seconds: Int = 0, var minutes: Float = 0f, var kcal: Int = 0
) {
    fun toJson(): JSONObject = JSONObject().put("id", id).put("personId", personId).put("t", timeMillis)
        .put("exerciseId", exerciseId).put("sets", sets).put("reps", reps).put("seconds", seconds)
        .put("minutes", minutes.toDouble()).put("kcal", kcal)
    companion object {
        fun fromJson(o: JSONObject) = WorkoutEntry(
            o.getString("id"), o.getString("personId"), o.getLong("t"), o.optString("exerciseId"),
            o.optInt("sets"), o.optInt("reps"), o.optInt("seconds"), o.optDouble("minutes", 0.0).toFloat(), o.optInt("kcal")
        )
    }
}

data class WeightEntry(var id: String = newId(), var personId: String, var timeMillis: Long, var kg: Float) {
    fun toJson(): JSONObject = JSONObject().put("id", id).put("personId", personId).put("t", timeMillis).put("kg", kg.toDouble())
    companion object {
        fun fromJson(o: JSONObject) = WeightEntry(o.getString("id"), o.getString("personId"), o.getLong("t"), o.optDouble("kg", 0.0).toFloat())
    }
}

data class Expense(
    var id: String = newId(), var timeMillis: Long, var amountBdt: Int, var label: String,
    var category: String = "groceries"        // "groceries" | "eating_out" | "snacks" | "other"
) {
    fun toJson(): JSONObject = JSONObject().put("id", id).put("t", timeMillis).put("amountBdt", amountBdt)
        .put("label", label).put("category", category)
    companion object {
        fun fromJson(o: JSONObject) = Expense(o.getString("id"), o.getLong("t"), o.optInt("amountBdt"), o.optString("label"), o.optString("category", "other"))
    }
}

data class PlanSlot(
    var epochDay: Long,
    var meal: MealType,
    var recipeId: String,
    var personIds: Set<String>,
    var cooked: Boolean = false,
    /** Stable identity: day + meal + who. Swapping the recipe keeps the id. */
    var id: String = slotId(epochDay, meal, personIds),
    /** A household cheat-day dinner: each person cooks a dish and rates the other's (see CookOff). */
    var cookOff: Boolean = false,
    /** The one cheat meal on a cheat-meal day: any fun dish. */
    var cheatMeal: Boolean = false
) {
    val shared: Boolean get() = personIds.size > 1

    fun toJson(): JSONObject = JSONObject().put("id", id).put("day", epochDay).put("meal", meal.name)
        .put("recipeId", recipeId).put("personIds", personIds.toJsonArray()).put("cooked", cooked).put("cookOff", cookOff).put("cheatMeal", cheatMeal)

    companion object {
        fun slotId(day: Long, meal: MealType, ids: Set<String>) = "$day-${meal.name}-${ids.sorted().joinToString("+")}"
        fun fromJson(o: JSONObject): PlanSlot {
            val ids = o.optJSONArray("personIds").toStringSet()
            val day = o.getLong("day"); val meal = mealOf(o.optString("meal"))
            return PlanSlot(day, meal, o.getString("recipeId"), ids, o.optBoolean("cooked"), o.optString("id", slotId(day, meal, ids)),
                o.optBoolean("cookOff", false), o.optBoolean("cheatMeal", false))
        }
    }
}

/**
 * One cheat-day cook-off. [dishes]: what each person cooked. [ratings]: personId → the 1–5 stars that person GAVE
 * the other person's dish. Each phone owns (and syncs) only its own person's fields.
 */
data class CookOff(
    var epochDay: Long,
    var dishes: MutableMap<String, String> = mutableMapOf(),
    var ratings: MutableMap<String, Int> = mutableMapOf(),
    var id: String = "$epochDay"
) {
    fun toJson(): JSONObject = JSONObject().put("id", id).put("day", epochDay)
        .put("dishes", JSONObject().also { o -> dishes.forEach { (k, v) -> o.put(k, v) } })
        .put("ratings", JSONObject().also { o -> ratings.forEach { (k, v) -> o.put(k, v) } })

    /** Only [personId]'s own fields (for sync). */
    fun toJsonFor(personId: String): JSONObject = JSONObject().put("id", id).put("day", epochDay)
        .put("dishes", JSONObject().also { o -> dishes[personId]?.let { o.put(personId, it) } })
        .put("ratings", JSONObject().also { o -> ratings[personId]?.let { o.put(personId, it) } })

    companion object {
        fun fromJson(o: JSONObject): CookOff {
            val day = o.getLong("day")
            val dishes = mutableMapOf<String, String>(); val ratings = mutableMapOf<String, Int>()
            o.optJSONObject("dishes")?.let { d -> d.keys().forEach { k -> d.optString(k, "").takeIf { it.isNotBlank() }?.let { dishes[k] = it } } }
            o.optJSONObject("ratings")?.let { r -> r.keys().forEach { k -> r.optInt(k, 0).takeIf { it in 1..5 }?.let { ratings[k] = it } } }
            return CookOff(day, dishes, ratings, o.optString("id", "$day"))
        }
    }
}

/**
 * One line of the shared grocery list. [updatedAt] is when it last changed on either phone (the sync merges item by item,
 * newest wins); [deleted] marks a removed line (a tombstone) so the removal syncs too. Screens only see live items
 * (Store.groceries); see [Groceries.merge].
 */
data class GroceryItem(
    var name: String, var qty: Float, var unit: String, var aisle: String,
    var priceBdt: Int, var checked: Boolean = false, var fromPlan: Boolean = false,
    var updatedAt: Long = 0L, var deleted: Boolean = false
) {
    /** Identity used for merging and toggling. */
    val key: String get() = "${name.trim().lowercase()}|${unit.trim().lowercase()}"

    fun toJson(): JSONObject = JSONObject().put("name", name).put("qty", qty.toDouble()).put("unit", unit)
        .put("aisle", aisle).put("priceBdt", priceBdt).put("checked", checked).put("fromPlan", fromPlan)
        .put("upd", updatedAt).put("del", deleted)
    companion object {
        fun fromJson(o: JSONObject) = GroceryItem(
            o.optString("name"), o.optDouble("qty", 1.0).toFloat(), o.optString("unit"), o.optString("aisle", "Other"),
            o.optInt("priceBdt"), o.optBoolean("checked"), o.optBoolean("fromPlan"),
            o.optLong("upd", 0L).coerceAtLeast(0L), o.optBoolean("del", false)
        )
    }
}

data class Settings(
    var currencySymbol: String = "৳",
    var currencyCode: String = "BDT",
    var weeklyFoodBudget: Int = 7000,
    var activePersonId: String = "raiyan",
    var wakeHour: Int = 7,
    var sleepHour: Int = 23,
    var aiEnabled: Boolean = false,
    var aiModel: String = "claude-sonnet-5-6",
    var onboarded: Boolean = false,
    /** java.time.DayOfWeek value the budget week starts on: 6 = Saturday (common in Bangladesh). */
    var weekStartsOn: Int = 6,
    var use24h: Boolean = false
) {
    fun toJson(): JSONObject = JSONObject().put("currencySymbol", currencySymbol).put("currencyCode", currencyCode)
        .put("weeklyFoodBudget", weeklyFoodBudget).put("activePersonId", activePersonId)
        .put("wakeHour", wakeHour).put("sleepHour", sleepHour).put("aiEnabled", aiEnabled)
        .put("aiModel", aiModel).put("onboarded", onboarded).put("weekStartsOn", weekStartsOn).put("use24h", use24h)
    companion object {
        fun fromJson(o: JSONObject) = Settings(
            o.optString("currencySymbol", "৳"), o.optString("currencyCode", "BDT"), o.optInt("weeklyFoodBudget", 7000),
            o.optString("activePersonId", "raiyan"), o.optInt("wakeHour", 7), o.optInt("sleepHour", 23),
            o.optBoolean("aiEnabled", false), o.optString("aiModel", "claude-sonnet-5-6"), o.optBoolean("onboarded", false),
            o.optInt("weekStartsOn", 6), o.optBoolean("use24h", false)
        )
    }
}

data class DayTotals(
    val kcal: Int = 0, val protein: Float = 0f, val carbs: Float = 0f, val fat: Float = 0f, val fiber: Float = 0f,
    val waterMl: Int = 0, val workoutKcal: Int = 0, val spendBdt: Int = 0
)

// ---------- JSON helpers ----------

internal fun mealOf(s: String?): MealType = MealType.values().firstOrNull { it.name == s } ?: MealType.SNACK
internal fun Collection<String>.toJsonArray(): JSONArray = JSONArray().also { a -> forEach { a.put(it) } }
internal fun JSONArray?.toStringList(): List<String> =
    if (this == null) emptyList() else (0 until length()).mapNotNull { optString(it, null) }
internal fun JSONArray?.toStringSet(): Set<String> = toStringList().toSet()
internal fun JSONObject.optIntOrNull(k: String): Int? = if (!has(k) || isNull(k)) null else optInt(k)
internal fun JSONObject.optStringOrNull(k: String): String? = if (!has(k) || isNull(k)) null else optString(k)
internal inline fun <T> JSONArray?.mapObjects(f: (JSONObject) -> T): List<T> {
    if (this == null) return emptyList()
    val out = ArrayList<T>(length())
    for (i in 0 until length()) { val o = optJSONObject(i) ?: continue; runCatching { f(o) }.onSuccess { out.add(it) } }
    return out
}
