package com.raiyan.caltrack.engine

import com.raiyan.caltrack.data.ExerciseDb
import com.raiyan.caltrack.data.FoodCategory
import com.raiyan.caltrack.data.FoodDb
import com.raiyan.caltrack.data.MealType
import com.raiyan.caltrack.data.RecipeDb
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

data class Suggestion(
    val id: String,
    val emoji: String,
    val title: String,
    val detail: String,
    val whenLabel: String,
    val kind: String,                       // "water" | "food" | "move" | "rest" | "fast" (outside the eating window) | "cheat"
    val foodId: String? = null,             // top FoodDb pick, if a food
    val ml: Int? = null,                    // water amount to log in one tap
    val recipeId: String? = null,           // top RecipeDb pick, if a recipe
    val foodIds: List<String> = emptyList(),
    val recipeIds: List<String> = emptyList(),
    val exerciseId: String? = null,
    val minutes: Int? = null,
    val priority: Int = 0
)

/** What to drink / eat / do next. Kind wording, never shaming. */
object Coach {

    private class Memo(val key: List<Any>, val value: List<Suggestion>)
    @Volatile private var memo: Array<Memo?> = arrayOfNulls(4)

    /**
     * Uses Store's in-memory data for today. Memoised per person, Store change and minute: Today, the widget and
     * the water screen all ask for the same list within a frame.
     */
    fun suggestions(person: Person, nowMillis: Long = System.currentTimeMillis()): List<Suggestion> {
        val key = listOf<Any>(person, Store.version, nowMillis / 60_000L, Store.settings.hashCode())
        val m = memo
        for (x in m) if (x != null && x.key == key) return x.value
        val v = compute(person, nowMillis)
        val next = arrayOfNulls<Memo>(m.size); next[0] = Memo(key, v); System.arraycopy(m, 0, next, 1, m.size - 1)
        memo = next
        return v
    }

    private fun compute(person: Person, nowMillis: Long): List<Suggestion> {
        val day = Dates.epochDay(nowMillis)
        return build(
            person, nowMillis, Store.settings, Store.totalsFor(person.id, day), Store.entriesFor(person.id, day),
            Store.workouts.any { it.personId == person.id && Dates.epochDay(it.timeMillis) == day }
        )
    }

    /**
     * Pure core, testable without Android. On a cheat day there's one relaxed suggestion instead of meal and
     * nutrient nudges; with fasting on there are no food suggestions outside the eating window.
     */
    fun build(
        p: Person, now: Long, settings: Settings, totals: DayTotals, todayEntries: List<LogEntry>, workedOut: Boolean,
        household: List<Person> = Store.people
    ): List<Suggestion> {
        val out = ArrayList<Suggestion>()
        val minute = Dates.minuteOfDay(now)
        val wake = settings.wakeHour.coerceIn(0, 23) * 60
        val sleep = (if (settings.sleepHour <= settings.wakeHour) settings.sleepHour + 24 else settings.sleepHour) * 60
        val clock = { m: Int -> Dates.clock(m, settings.use24h) }
        val day = Dates.epochDay(now)
        val cheat = Cheat.isCheatDay(p, day)
        val open = Fasting.isOpen(p, now)

        water(p, minute, wake, sleep, totals, clock)?.let { out.add(it) }
        when {
            cheat -> out.add(cheatDay(p, day, household))
            !open -> out.add(fasting(p, now, clock))
            else -> {
                meal(p, minute, totals, todayEntries, clock)?.let { out.add(it) }
                nutrientNudge(p, minute, totals, todayEntries)?.let { out.add(it) }
                satiety(p, minute, sleep, totals, todayEntries)?.let { out.add(it) }
            }
        }
        if (!workedOut) move(p, now, minute, sleep, todayEntries)?.let { out.add(it) }
        else out.add(Suggestion("move_done", "🌟", "You moved today", "${totals.workoutKcal} kcal from exercise. Rest well — muscles grow while you recover.", "Today", "move", priority = 5))
        evening(p, now, minute, sleep, clock)?.let { out.add(it) }
        if (open && !cheat) gutTip(p, now, minute, sleep, todayEntries)?.let { out.add(it) }
        return out.sortedByDescending { it.priority }
    }

    // ---------- cheat day ----------

    private fun cheatDay(p: Person, day: Long, household: List<Person>): Suggestion {
        val cookOff = Cheat.isSharedCheatDay(household, day)
        return Suggestion("cheat_day", "🎉", "Enjoy your cheat day",
            "Enjoy your cheat day — keep water up and take a walk after the big meal." +
                (if (cookOff) " It's cook-off night: cook your dish and rate each other's." else ""),
            "Today", "cheat", priority = 7)
    }

    // ---------- intermittent fasting ----------

    private fun fasting(p: Person, now: Long, clock: (Int) -> String): Suggestion {
        val w = Fasting.window(p)!!
        val m = Dates.minuteOfDay(now)
        val opens = clock(w.startHour * 60)
        val soon = w.minutesUntilOpen(m) <= 60
        val h = w.minutesSinceClose(m) / 60
        val title = when { soon -> "Eating window opens at $opens"; h >= 1 -> "Fasting · $h h so far"; else -> "Fasting until $opens" }
        return Suggestion("fast", "⏳", title,
            "Water, black tea, black coffee or other zero-calorie drinks are fine until $opens. " +
                "When the window opens, break your fast with protein and vegetables.",
            "Opens $opens", "fast", ml = 250, priority = if (soon) 7 else 5)
    }

    // ---------- satiety tricks ----------

    private val SOUP_SALAD = listOf("core_lentil_soup", "core_miso_soup", "core_salsa_salad", "core_som_tam", "core_coleslaw")
    private val SOUP_SALAD_FOODS = listOf("miso_soup", "lentil_soup", "salsa_salad", "thai_papaya_salad", "coleslaw_yogurt", "green_salad")

    private fun loggedToday(entries: List<LogEntry>, word: String) =
        entries.any { (it.foodId ?: "").contains(word) || it.name.lowercase().contains(word) }

    /** Kind, general tricks for staying full: soup or salad first, basil-seed water, optional isabgol. */
    private fun satiety(p: Person, minute: Int, sleep: Int, t: DayTotals, entries: List<LogEntry>): Suggestion? {
        val eaten = entries.map { it.meal }.toSet()
        val remaining = Nutrition.targetKcal(p) - t.kcal
        for (meal in listOf(MealType.LUNCH, MealType.DINNER)) {
            if (meal in eaten || Nutrition.mealShare(p, meal) <= 0f || remaining < 300) continue
            if (minute in meal.hour * 60 - 75..meal.hour * 60 + 15) {
                val ibs = Diet.hasIbs(p); val lac = Diet.hasLactose(p)
                val recipes = SOUP_SALAD.mapNotNull { RecipeDb.byId(it) }.filter { Diet.fitsRecipe(it, p) }
                    .sortedBy { if (ibs) Fodmap.count(it, lac) else 0 }.map { it.id }
                val foods = SOUP_SALAD_FOODS.mapNotNull { FoodDb.byId(it) }.filter { Diet.fitsFood(it, p) }
                    .sortedBy { if (ibs) Fodmap.count(it) else 0 }.map { it.id }
                return Suggestion("soup_first", "🥣", "Start with a bowl of soup or salad",
                    "A bowl of soup or a big salad before ${meal.label.lowercase()} takes the edge off hunger, so the main plate goes further.",
                    "Before ${meal.label.lowercase()}", "food", foodId = foods.firstOrNull(), recipeId = recipes.firstOrNull(),
                    foodIds = foods.take(3), recipeIds = recipes.take(3), priority = 5)
            }
        }
        if (minute in 15 * 60..17 * 60 + 30 && !loggedToday(entries, "basil")) {
            val f = FoodDb.byId("basil_seed_water")?.takeIf { Diet.fitsFood(it, p) }
            if (f != null) return Suggestion("basil_water", "🌱", "Basil-seed water",
                "Soak 1 tsp of sabja (tokma) seeds in a glass of water for 15 minutes, then sip. The gel is filling and refreshing on a hot afternoon. Always soak them first.",
                "Mid-afternoon", "food", foodId = f.id, foodIds = listOf(f.id), priority = 3)
        }
        if (minute in 19 * 60..sleep - 120 && !loggedToday(entries, "psyllium") && !loggedToday(entries, "isabgol")) {
            val f = FoodDb.byId("psyllium_water")?.takeIf { Diet.fitsFood(it, p) }
            if (f != null) return Suggestion("isabgol", "🥛", "Optional: isabgol in water",
                "If you like, stir 1 tsp of isabgol (psyllium husk) into a full glass of water and drink it straight away. Start small, and keep it 2 hours apart from any medicines.",
                "This evening", "food", foodId = f.id, foodIds = listOf(f.id), priority = 2)
        }
        return null
    }

    // ---------- water ----------

    private fun water(p: Person, minute: Int, wake: Int, sleep: Int, t: DayTotals, clock: (Int) -> String): Suggestion? {
        val goal = Nutrition.waterGoalMl(p)
        val drunk = t.waterMl
        if (drunk >= goal) return Suggestion("water_done", "💧", "Water goal reached", "${drunk} ml today — lovely. Sip when thirsty from here.", "Done", "water", priority = 4)
        val window = max(60, sleep - wake)
        val glasses = ceil(goal / 250.0).toInt()
        val interval = window.toDouble() / glasses
        val m = if (minute < wake && sleep > 1440 && minute + 1440 < sleep) minute + 1440 else minute
        val expected = when {
            m <= wake -> 0
            m >= sleep -> goal
            else -> ((goal * (m - wake).toDouble() / window) / 250).toInt() * 250
        }
        val behind = expected - drunk
        val left = goal - drunk
        return when {
            m >= sleep - 60 -> Suggestion("water_late", "💧", "A few sips if you're thirsty", "${drunk} of $goal ml today. Big drinks right before bed can wake you up — top up tomorrow morning.", "Before bed", "water", ml = 150, priority = 2)
            behind >= 250 -> Suggestion("water_now", "💧", "Have a glass of water now",
                "You're about $behind ml behind your pace (${drunk} of $goal ml). A 250 ml glass now gets you back on track.", "Now", "water", ml = 250, priority = 9)
            else -> {
                val nextDue = (wake + interval * (drunk / 250)).roundToInt()   // first glass on waking
                val due = if (nextDue <= m) "Now" else "Next glass by ${clock(nextDue)}"
                val pace = if (drunk > expected) "a little ahead of pace" else "right on pace"
                Suggestion("water_next", "💧", "Next glass of water", "${drunk} of $goal ml — $pace. $left ml to go.", due, "water", ml = 250, priority = if (due == "Now") 7 else 3)
            }
        }
    }

    // ---------- next meal ----------

    private fun nextMeal(p: Person, minute: Int, eaten: Set<MealType>): MealType? =
        Nutrition.meals(p).firstOrNull { it !in eaten && minute < (it.hour + 2) * 60 }

    private fun meal(p: Person, minute: Int, t: DayTotals, entries: List<LogEntry>, clock: (Int) -> String): Suggestion? {
        val eatenMeals = entries.map { it.meal }.toSet()
        val meal = nextMeal(p, minute, eatenMeals) ?: return null
        val target = Nutrition.targetKcal(p)
        val remaining = target - t.kcal
        val pending = Nutrition.meals(p).filter { it !in eatenMeals && minute < (it.hour + 2) * 60 }
        val shareSum = pending.sumOf { Nutrition.mealShare(p, it).toDouble() }.coerceAtLeast(0.01)
        // Skipped meals shift some room to the next one, but never more than ~1.4x its usual share.
        val budget = min((max(0, remaining) * Nutrition.mealShare(p, meal) / shareSum).roundToInt(), (Nutrition.mealKcal(p, meal) * 1.4).roundToInt())
        val proteinGap = max(0f, Nutrition.proteinTargetG(p) - t.protein)
        val proteinNeed = min(40, (proteinGap * Nutrition.mealShare(p, meal) / shareSum).roundToInt())
        val breakFast = Fasting.enabled(p) && entries.isEmpty()
        val light = budget < 200

        val picks = pickFor(p, meal, if (light) max(budget, 120) else budget, proteinNeed, entries, light)
        val names = picks.map { it.second }
        val whenLabel = if (minute >= meal.hour * 60 - 20) "${meal.label} now" else "${meal.label} around ${clock(meal.hour * 60)}"
        val detail = when {
            light && remaining <= 0 -> "You've reached today's target — if you're hungry, keep it light: ${names.joinToString(", ")}."
            light -> "About $budget kcal left for ${meal.label.lowercase()}. Something light works: ${names.joinToString(", ")}."
            else -> (if (breakFast) "Break your fast with protein and vegetables. " else "") +
                    "About $budget kcal" + (if (proteinNeed >= 10) " and $proteinNeed g protein" else "") +
                    " fits. Try ${joinOr(names)}."
        }
        val foodIds = picks.filter { it.first.startsWith("f:") }.map { it.first.drop(2) }
        val recipeIds = picks.filter { it.first.startsWith("r:") }.map { it.first.drop(2) }
        val soon = minute >= meal.hour * 60 - 30
        return Suggestion("meal_${meal.name.lowercase()}", meal.emoji, "${meal.label}: what to eat", detail, whenLabel, "food",
            foodId = foodIds.firstOrNull(), recipeId = recipeIds.firstOrNull(), foodIds = foodIds, recipeIds = recipeIds,
            priority = if (soon) 8 else 4)
    }

    private fun joinOr(n: List<String>) = when (n.size) {
        0 -> "a balanced plate: half veg, a palm of protein, a fist of rice"
        1 -> n[0]; 2 -> "${n[0]} or ${n[1]}"; else -> n.dropLast(1).joinToString(", ") + " or " + n.last()
    }

    private val SNACK_CATS = setOf(FoodCategory.FRUIT, FoodCategory.NUTS_SEEDS, FoodCategory.EGG_DAIRY, FoodCategory.SNACK, FoodCategory.VEG, FoodCategory.DRINK)

    /** Returns up to 3 (id "f:x" | "r:x", display name). Mixes recipes and single foods. */
    private val MAIN_SKIP = setOf(FoodCategory.SWEET, FoodCategory.DRINK, FoodCategory.FAST_FOOD)

    internal fun pickFor(p: Person, meal: MealType, kcal: Int, proteinNeed: Int, entries: List<LogEntry>, light: Boolean): List<Pair<String, String>> {
        val eatenNames = entries.map { it.foodId ?: it.name }.toSet()
        val scored = ArrayList<Triple<String, String, Double>>()
        val target = max(80, kcal).toDouble()
        fun fit(k: Double, prot: Double, key: String, text: String, tags: Set<String>): Double {
            var s = 3.0 * (1.0 - min(1.0, abs(k - target) / target))
            if (proteinNeed > 0) s += 2.0 * min(1.0, prot / max(5.0, proteinNeed.toDouble()))
            s += Diet.likeHitsCached(key, text, p) * 1.2
            if ("fried" in tags || "sweet" in tags) s -= 1.5
            if ("high_fiber" in tags) s += 0.4
            if (light && "low_cal" in tags) s += 1.0
            return s
        }
        val ibs = Diet.hasIbs(p); val lactose = Diet.hasLactose(p)
        fun gut(r: com.raiyan.caltrack.data.Recipe) = if (ibs) 0.8 * Fodmap.count(r, lactose) else 0.0
        fun gut(f: com.raiyan.caltrack.data.Food): Double {
            var g = if (ibs) 0.8 * Fodmap.count(f) else 0.0
            if (lactose && Lactose.foodLevel(f) == "some") g += 0.5
            return g
        }
        if (!light) for (r in RecipeDb.recipes) {
            if (meal !in r.mealTypes || !Diet.fitsRecipe(r, p) || r.id in eatenNames) continue
            val portion = Planner.servingsFor(p, r, meal)
            scored.add(Triple("r:${r.id}", r.name, fit(r.kcal * portion.toDouble(), r.protein * portion.toDouble(), "r:" + r.id, Diet.recipeText(r), r.tags) - gut(r)))
        }
        val cats = if (meal == MealType.SNACK || light) SNACK_CATS else null
        for (f in FoodDb.foods) {
            if (cats != null && f.category !in cats) continue
            if (cats == null && f.category in MAIN_SKIP) continue
            if (f.kcal <= 0 || !Diet.fitsFood(f, p) || f.id in eatenNames) continue
            if (f.kcal > target * 1.4) continue
            scored.add(Triple("f:${f.id}", f.name, fit(f.kcal.toDouble(), f.protein.toDouble(), "f:" + f.id, Diet.foodText(f), f.tags) - 0.3 - gut(f)))
        }
        val sorted = scored.sortedByDescending { it.third }
        // At most 2 from one source so the list feels varied.
        val out = ArrayList<Pair<String, String>>()
        var r = 0; var f = 0
        for (s in sorted) {
            if (s.first.startsWith("r:") && r >= 2) continue
            if (s.first.startsWith("f:") && f >= 2) continue
            out.add(s.first to s.second); if (s.first.startsWith("r:")) r++ else f++
            if (out.size == 3) break
        }
        return out
    }

    // ---------- protein / fibre ----------

    private fun nutrientNudge(p: Person, minute: Int, t: DayTotals, entries: List<LogEntry>): Suggestion? {
        if (minute < 14 * 60 || entries.isEmpty()) return null
        val protT = Nutrition.proteinTargetG(p); val fibT = Nutrition.fiberTargetG(p)
        val progress = ((minute - 8 * 60) / (12.0 * 60)).coerceIn(0.3, 1.0)   // share of day's eating done
        val proteinLow = t.protein < protT * progress * 0.6
        val fibreLow = t.fiber < fibT * progress * 0.5
        if (!proteinLow && !fibreLow) return null
        val tag = if (proteinLow) "high_protein" else "high_fiber"
        val foods = FoodDb.foods.filter { tag in it.tags && it.kcal in 40..350 && it.category != FoodCategory.DRINK && "fried" !in it.tags && Diet.fitsFood(it, p) }
            .sortedByDescending { (if (proteinLow) it.protein else it.fiber) / it.kcal + Diet.likeHitsCached("f:" + it.id, Diet.foodText(it), p) * 0.05 -
                (if (Diet.hasIbs(p)) 0.04 * Fodmap.count(it) else 0.0) }
            .take(3)
        val names = foods.joinToString(", ") { it.name.lowercase() }
        return if (proteinLow) Suggestion("protein", "🥚", "Protein is a little low today",
            "${t.protein.roundToInt()} of $protT g so far. Adding some to your next meal keeps you fuller" + (if (names.isNotEmpty()) " — e.g. $names." else "."),
            "Next meal", "food", foodId = foods.firstOrNull()?.id, foodIds = foods.map { it.id }, priority = 5)
        else Suggestion("fibre", "🥦", "Add some fibre", "${t.fiber.roundToInt()} of $fibT g so far. Veg, dal, fruit or brown rice help" +
            (if (names.isNotEmpty()) " — e.g. $names." else "."), "Next meal", "food", foodId = foods.firstOrNull()?.id, foodIds = foods.map { it.id }, priority = 4)
    }

    // ---------- movement ----------

    private fun move(p: Person, now: Long, minute: Int, sleep: Int, entries: List<LogEntry>): Suggestion? {
        if (minute >= sleep - 60) return null
        val lastMeal = entries.maxByOrNull { it.timeMillis }
        val sinceMeal = lastMeal?.let { (now - it.timeMillis) / 60_000 } ?: Long.MAX_VALUE
        if (sinceMeal in 0..60 && ExerciseDb.byId("march_in_place") != null) {
            return Suggestion("walk_after_meal", "🚶", "10-minute walk after your meal",
                "A gentle walk after eating helps steady blood sugar and digestion. Around the house or the roof counts.",
                "Now", "move", exerciseId = "march_in_place", minutes = 10, priority = 6)
        }
        val day = Dates.epochDay(now)
        val items = Routine.today(p, day)
        val mins = Routine.minutes(items)
        val first = items.drop(1).firstOrNull()?.exerciseId?.let { ExerciseDb.byId(it) }
        val whenLabel = if (minute < 17 * 60) "Before ${Dates.clock(18 * 60)}" else "This evening"
        return Suggestion("routine", "🏃", "Today's $mins-minute ${Routine.title(day).lowercase()}",
            "No equipment needed" + (first?.let { ", starting with ${it.name.lowercase()}" } ?: "") +
                ". About ${Routine.kcal(items, p.weightKg)} kcal, and it helps keep muscle while you slim down.",
            whenLabel, "move", exerciseId = first?.id, minutes = mins, priority = if (minute in 16 * 60..20 * 60) 6 else 3)
    }

    // ---------- gut comfort (IBS) ----------

    private class GutTip(val title: String, val detail: String, val foodIds: List<String> = emptyList())

    private val GUT_TIPS = listOf(
        GutTip("Gentler on the gut: swap the onion & garlic", "Cook with garlic-infused oil and spring onion greens — the flavour stays, the fructans don't."),
        GutTip("Gentler on the gut: pick calmer fruit", "A firm banana, orange (malta), papaya, pineapple or grapes are easier than mango, apple or watermelon.",
            listOf("malta", "papaya", "pineapple", "grapes", "banana")),
        GutTip("Gentler on the gut: rice over big wheat portions", "Rice or chaler ruti is easier than several atta ruti or a paratha. One ruti is usually fine.",
            listOf("plain_rice", "chaler_ruti")),
        GutTip("Gentler on the gut: a small bowl of dal", "A normal small bowl of masoor or moong dal is usually fine; it's the big bowls that bloat."),
        GutTip("Gentler on the gut: slow, regular meals", "Eating at regular times, slowly, and not too late in the evening helps a sensitive gut settle."),
        GutTip("Gentler on the gut: soluble fibre", "Oats, chia or a spoon of isabgul (psyllium) in water are gentle fibre that many people with IBS find helpful.",
            listOf("oats_water")),
        GutTip("Gentler on the gut: easy on chilli & frying", "Very spicy or very oily food is a common trigger. Jhol and bhapa dishes are calmer than bhuna or fry.")
    )

    /** One gentle, general tip a day for someone with IBS (not medical advice). */
    private fun gutTip(p: Person, now: Long, minute: Int, sleep: Int, entries: List<LogEntry>): Suggestion? {
        if (!Diet.hasIbs(p) || minute >= sleep - 60) return null
        val day = Dates.epochDay(now)
        val flagged = entries.mapNotNull { e -> e.foodId?.let { FoodDb.byId(it) } }.flatMap { Fodmap.forFood(it) }.map { it.label }.toSet()
        // Prefer a tip about something eaten today; otherwise rotate by day.
        val t = when {
            "onion" in flagged || "garlic" in flagged -> GUT_TIPS[0]
            "fructose-rich fruit" in flagged -> GUT_TIPS[1]
            "big wheat portion" in flagged -> GUT_TIPS[2]
            "very spicy" in flagged || "fried / oily" in flagged -> GUT_TIPS[6]
            else -> GUT_TIPS[(day % GUT_TIPS.size).toInt().let { if (it < 0) it + GUT_TIPS.size else it }]
        }
        val ids = t.foodIds.filter { id -> FoodDb.byId(id)?.let { Diet.fitsFood(it, p) } == true }
        return Suggestion("gut_tip", "🌿", t.title, t.detail + " General guidance, not medical advice — a dietitian can tailor a low-FODMAP plan.",
            "Today", "food", foodId = ids.firstOrNull(), foodIds = ids, priority = 3)
    }

    // ---------- evening ----------

    private fun evening(p: Person, now: Long, minute: Int, sleep: Int, clock: (Int) -> String): Suggestion? {
        val m = if (minute < 4 * 60 && sleep > 1440) minute + 1440 else minute
        Fasting.window(p)?.let { w ->
            // Fasting: the window's end is the kitchen's close; after that only the wind-down reminder.
            if (w.contains(minute) && w.hours < 24) {
                val left = w.hours * 60 - ((minute - w.startHour * 60 + 1440) % 1440)
                if (left <= 90) return Suggestion("window_closing", "⏳", "Eating window closes at ${clock(w.endHour * 60)}",
                    "Finish your last meal by then — protein and vegetables keep you full through the fast. Water and other zero-calorie drinks are fine after.",
                    "By ${clock(w.endHour * 60)}", "rest", priority = 5)
            }
            if (m < sleep - 4 * 60) return null
            return if (m >= sleep - 90) Suggestion("wind_down", "😴", "Time to wind down",
                "Dim the screens and get ready for bed. Good sleep makes tomorrow's fast and hunger easier to manage.",
                "Bedtime ${clock(sleep)}", "rest", priority = if (m >= sleep - 45) 6 else 2) else null
        }
        if (m < sleep - 4 * 60) return null
        val cutoff = sleep - 150
        return if (m < cutoff) Suggestion("kitchen_close", "🌙", "Kitchen closes around ${clock(cutoff)}",
            "Finishing food 2–3 hours before bed helps sleep and digestion. If you're peckish later, " +
                (if (Diet.hasLactose(p)) "a firm banana, a few peanuts or warm lactose-free milk are gentle." else "doi, fruit or warm milk are gentle."),
            "By ${clock(cutoff)}", "rest", priority = 3)
        else Suggestion("wind_down", "😴", "Time to wind down",
            "Dim the screens and get ready for bed. Good sleep makes tomorrow's hunger easier to manage.",
            "Bedtime ${clock(sleep)}", "rest", priority = if (m >= sleep - 45) 6 else 2)
    }
}
