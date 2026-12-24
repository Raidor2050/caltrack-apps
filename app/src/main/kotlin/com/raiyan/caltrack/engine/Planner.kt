package com.raiyan.caltrack.engine

import com.raiyan.caltrack.data.Food
import com.raiyan.caltrack.data.MealType
import com.raiyan.caltrack.data.Recipe
import com.raiyan.caltrack.data.RecipeDb
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Diet / restriction / like matching shared by Planner and Coach. Pure Kotlin. */
object Diet {
    private val MEAT = setOf("beef", "mutton", "chicken", "pork")
    private val ANIMAL = MEAT + setOf("fish", "seafood")

    /** Words that betray a tag even if a database entry forgot to tag it (safety net, may over-exclude). */
    private val TAG_WORDS: Map<String, List<String>> = mapOf(
        "beef" to listOf("beef", "gorur"),
        "mutton" to listOf("mutton", "goat", "lamb", "khashi"),
        "chicken" to listOf("chicken", "murgi", "morog"),
        "pork" to listOf("pork", "bacon", "ham"),
        "fish" to listOf("fish", "rui", "ilish", "hilsa", "tilapia", "bhetki", "pangas", "tuna", "katla", "mach", "shutki"),
        "seafood" to listOf("prawn", "shrimp", "chingri", "crab", "squid", "lobster"),
        "egg" to listOf("egg", "dim", "omelette", "omelet"),
        "dairy" to listOf("milk", "doi", "yogurt", "yoghurt", "paneer", "cheese", "ghee", "butter", "cream", "curd", "lassi", "borhani", "mishti"),
        "gluten" to listOf("wheat", "atta", "maida", "bread", "ruti", "roti", "paratha", "naan", "pasta", "noodle", "suji", "semolina", "bun"),
        "nuts" to listOf("peanut", "almond", "cashew", "walnut", "pistachio", "badam"),
        "soy" to listOf("soy", "soya", "tofu")
    )

    /** "meat" / "red_meat" are convenient umbrella words in the UI. */
    fun expandAvoid(tags: Set<String>): Set<String> = tags.flatMap {
        when (it) { "meat" -> MEAT; "red_meat" -> setOf("beef", "mutton", "pork"); "shellfish" -> setOf("seafood"); else -> setOf(it) }
    }.toSet()

    private val NON_WORD = Regex("[^\\p{L}\\p{N}]+")
    private val tokCache = java.util.concurrent.ConcurrentHashMap<String, List<String>>()
    /** Lower-case word tokens; cached (hot in search ranking, coach suggestions and plan generation). */
    fun tokens(text: String): List<String> {
        tokCache[text]?.let { return it }
        if (tokCache.size > 5000) tokCache.clear()
        val t = text.lowercase().split(NON_WORD).filter { it.isNotEmpty() }
        tokCache[text] = t
        return t
    }

    /**
     * Word match: phrases by whole-word sequence (punctuation and hyphens ignored, so "ladies-finger" matches
     * "ladies finger"), single words by token (allowing plurals and longer forms for 4+ letters).
     */
    fun mentions(text: String, word: String): Boolean {
        val wt = tokens(word.replace("'", ""))
        if (wt.isEmpty()) return false
        val tt = tokens(text.replace("'", "").replace("\u2019", ""))
        fun same(tok: String, w: String) = tok == w || tok == w + "s" || tok == w + "es" || (w.length >= 4 && tok.startsWith(w))
        if (wt.size > 1) {
            // Inner words exactly, last word with plural / longer forms ("ladies fingers").
            return (0..tt.size - wt.size).any { i -> wt.indices.all { j -> if (j < wt.size - 1) tt[i + j] == wt[j] else same(tt[i + j], wt[j]) } }
        }
        return tt.any { same(it, wt[0]) }
    }

    /** Names for the same food; a dislike of any one of them covers them all. */
    private val SAME_FOOD: List<Set<String>> = listOf(
        setOf("okra", "ladies finger", "ladys finger", "lady finger", "ladyfinger", "dharosh", "dherosh", "dheros", "bhindi"),
        setOf("eggplant", "aubergine", "brinjal", "begun"),
        setOf("bitter gourd", "bitter melon", "korola", "karela"),
        setOf("bottle gourd", "lau", "lauki"),
        setOf("coriander", "dhonepata", "cilantro"),
        setOf("chickpea", "chola", "chana"),
        setOf("shrimp", "prawn", "chingri"),
        setOf("hilsa", "ilish"),
        setOf("spinach", "palong"),
        setOf("pumpkin", "kumra", "misti kumra")
    )

    private fun expandDislike(w: String): Set<String> {
        val n = tokens(w.replace("'", "")).joinToString(" ")
        return SAME_FOOD.firstOrNull { g -> n in g }?.plus(n) ?: setOf(n)
    }

    fun recipeText(r: Recipe): String {
        val k = dbKey(r) ?: return recipeTextRaw(r)
        return textCache.getOrPut(k) { recipeTextRaw(r) }
    }
    private fun recipeTextRaw(r: Recipe) = (listOf(r.name) + r.ingredients.map { it.name } + r.tags).joinToString(" ")

    fun foodText(f: Food): String {
        val k = dbKey(f) ?: return foodTextRaw(f)
        return textCache.getOrPut(k) { foodTextRaw(f) }
    }
    private fun foodTextRaw(f: Food) = (listOf(f.name) + f.keywords + f.tags).joinToString(" ")

    private fun dietOk(diet: String, tags: Set<String>): Boolean = when (diet) {
        "vegan" -> "vegan" in tags && tags.none { it in ANIMAL || it == "egg" || it == "dairy" }
        "vegetarian" -> ("vegetarian" in tags || "vegan" in tags) && tags.none { it in ANIMAL }
        "pescatarian" -> tags.none { it in MEAT }
        else -> true
    }

    /** Implied tags from the diet, so the word safety net also applies to diets. */
    private fun dietAvoid(diet: String): Set<String> = when (diet) {
        "vegan" -> ANIMAL + setOf("egg", "dairy"); "vegetarian" -> ANIMAL; "pescatarian" -> MEAT; else -> emptySet()
    }

    private fun violates(tags: Set<String>, text: String, avoid: Set<String>): Boolean {
        if (tags.any { it in avoid }) return true
        // "peanut butter" is not dairy; strip it before the dairy word check.
        val cleaned = text.lowercase().replace("peanut butter", "peanut").replace("coconut milk", "coconut")
            .replace("eggplant", "begun").replace("butternut", "squash")
        return avoid.any { tag -> TAG_WORDS[tag]?.any { mentions(cleaned, it) } == true }
    }

    fun dislikeHit(text: String, p: Person): Boolean = dislikeHits(text, p).isNotEmpty()
    /** The person's dislike words that [text] mentions (as they typed them). */
    fun dislikeHits(text: String, p: Person): List<String> =
        p.dislikes.filter { d -> expandDislike(d).any { mentions(text, it) } }
    fun likeHits(text: String, p: Person): Int = p.likes.count { mentions(text, it) }

    /** What fitsFood / fitsRecipe depend on. Sets are replaced (never mutated in place) when a profile changes. */
    private data class FitKey(val diet: String, val avoid: Set<String>, val conditions: Set<String>, val dislikes: Set<String>)
    private val fitCache = java.util.concurrent.ConcurrentHashMap<FitKey, java.util.concurrent.ConcurrentHashMap<Any, Boolean>>()
    private val likeCache = java.util.concurrent.ConcurrentHashMap<Set<String>, java.util.concurrent.ConcurrentHashMap<String, Int>>()
    private val textCache = java.util.concurrent.ConcurrentHashMap<Any, String>()

    private inline fun memo(p: Person, key: Any, compute: () -> Boolean): Boolean {
        if (fitCache.size > 16) fitCache.clear()
        val m = fitCache.getOrPut(FitKey(p.diet, p.avoidTags, p.conditions, p.dislikes)) { java.util.concurrent.ConcurrentHashMap() }
        m[key]?.let { return it }
        val v = compute(); m[key] = v; return v
    }

    /** Database entries only (custom foods may reuse an id with other contents): those are cached by id. */
    private fun dbKey(f: Food): Any? = if (com.raiyan.caltrack.data.FoodDb.byId(f.id) === f) "f:" + f.id else null
    private fun dbKey(r: Recipe): Any? = if (RecipeDb.byId(r.id) === r) "r:" + r.id else null

    fun fitsRecipe(r: Recipe, p: Person): Boolean { val k = dbKey(r) ?: return fitsRecipeRaw(r, p); return memo(p, k) { fitsRecipeRaw(r, p) } }
    fun fitsFood(f: Food, p: Person): Boolean { val k = dbKey(f) ?: return fitsFoodRaw(f, p); return memo(p, k) { fitsFoodRaw(f, p) } }

    /** [likeHits] for a database entry's own text ([recipeText] / [foodText]), cached. */
    fun likeHitsCached(key: String, text: String, p: Person): Int {
        if (p.likes.isEmpty()) return 0
        if (likeCache.size > 16) likeCache.clear()
        val m = likeCache.getOrPut(p.likes) { java.util.concurrent.ConcurrentHashMap() }
        m[key]?.let { return it }
        val v = likeHits(text, p); if (m.size < 20000) m[key] = v; return v
    }

    private val warmed = java.util.Collections.newSetFromMap(java.util.concurrent.ConcurrentHashMap<Any, Boolean>())
    private fun warmKey(p: Person): Any = listOf(FitKey(p.diet, p.avoidTags, p.conditions, p.dislikes), p.likes)

    /** True once [warm] ran for this profile (every database entry's fit and like count is cached). */
    fun isWarm(p: Person): Boolean = warmKey(p) in warmed

    /** Fills the caches for [p] (a copy) on a background thread, so the first suggestions / search / plan are instant. */
    fun warm(p: Person) {
        if (isWarm(p)) return
        for (r in RecipeDb.recipes) { fitsRecipe(r, p); likeHitsCached("r:" + r.id, recipeText(r), p) }
        for (f in com.raiyan.caltrack.data.FoodDb.foods) { fitsFood(f, p); likeHitsCached("f:" + f.id, foodText(f), p) }
        warmed.add(warmKey(p))
    }

    private fun fitsRecipeRaw(r: Recipe, p: Person): Boolean {
        if (!dietOk(p.diet, r.tags)) return false
        val text = recipeText(r)
        if (violates(r.tags, text, expandAvoid(p.avoidTags) + dietAvoid(p.diet))) return false
        // Lactose: only dishes whose dairy can all be swapped for a lactose-free version.
        if (hasLactose(p) && Lactose.dairyIngredients(r).any { Swaps.lactoseFree(it.name) == null }) return false
        return !dislikeHit(text, p)
    }

    private fun fitsFoodRaw(f: Food, p: Person): Boolean {
        if (!dietOk(p.diet, f.tags)) return false
        val text = foodText(f)
        if (violates(f.tags, text, expandAvoid(p.avoidTags) + dietAvoid(p.diet))) return false
        if (hasLactose(p) && Lactose.foodLevel(f) == "heavy") return false
        return !dislikeHit(text, p)
    }

    /** Everyone in [group] can eat [r] as cooked for the group (lactose swaps applied if anyone needs them). */
    fun fitsGroup(r: Recipe, group: List<Person>): Boolean {
        if (!group.all { fitsRecipe(r, it) }) return false
        if (group.none { hasLactose(it) }) return true
        val swapped = swapsForGroup(r, group).joinToString(" ") { it.second }
        // A swap must not bring in something anyone avoids or dislikes (e.g. paneer → tofu for a soy-free person).
        return swapped.isEmpty() || group.none { dislikeHit(swapped, it) || violates(emptySet(), swapped, expandAvoid(it.avoidTags) + dietAvoid(it.diet)) }
    }

    // ---------- conditions (general guidance, not medical advice) ----------

    fun hasLactose(p: Person) = Person.LACTOSE in p.conditions
    fun hasIbs(p: Person) = Person.IBS in p.conditions

    /** Lactose-free swaps (original ingredient → swap) applied to [recipe] for [person]; empty if none needed. */
    fun swapsFor(recipe: Recipe, person: Person): List<Pair<String, String>> =
        if (!hasLactose(person)) emptyList() else lactoseSwaps(recipe)

    /** One pot: if anyone sharing the dish is lactose intolerant, the swap applies to the whole dish. */
    fun swapsForGroup(recipe: Recipe, group: Collection<Person>): List<Pair<String, String>> =
        if (group.none { hasLactose(it) }) emptyList() else lactoseSwaps(recipe)

    private fun lactoseSwaps(r: Recipe): List<Pair<String, String>> =
        Lactose.dairyIngredients(r).mapNotNull { ing -> Swaps.lactoseFree(ing.name)?.let { ing.name to it } }

    /** Suggested (not automatically applied) gentler ingredients for someone with IBS: ingredient → swap. */
    fun gutSwapsFor(recipe: Recipe, person: Person): List<Pair<String, String>> {
        if (!hasIbs(person)) return emptyList()
        val ings = if (hasLactose(person)) Swaps.applyLactose(recipe.ingredients) else recipe.ingredients
        return ings.filter { Fodmap.forIngredient(it, recipe.serves).isNotEmpty() }
            .mapNotNull { ing -> Fodmap.lowFodmapSwap(ing.name)?.let { ing.name to it } }.distinctBy { it.second }
    }

    /** FODMAP / gut flags that matter for [p] (empty unless they have IBS). */
    fun gutFlags(r: Recipe, p: Person): List<FodmapFlag> = if (hasIbs(p)) Fodmap.forRecipe(r, hasLactose(p)) else emptyList()
    fun gutFlags(f: Food, p: Person): List<FodmapFlag> = if (hasIbs(p)) Fodmap.forFood(f) else emptyList()

    /**
     * Short labels for a "Go easy: onion, garlic" line: dairy that can't be swapped, IBS triggers
     * and dislikes. Swapped dairy is not listed (show [swapsFor] instead).
     */
    fun cautions(recipe: Recipe, person: Person): List<String> = cautionFlags(recipe, person).map { it.label }
    fun cautions(food: Food, person: Person): List<String> = cautionFlags(food, person).map { it.label }

    /** Same as [cautions] with a one-line reason each. */
    fun cautionFlags(recipe: Recipe, person: Person): List<FodmapFlag> {
        val out = ArrayList<FodmapFlag>()
        if (hasLactose(person)) Lactose.dairyIngredients(recipe).filter { Swaps.lactoseFree(it.name) == null }
            .forEach { out.add(FodmapFlag("dairy", "${it.name} has lactose and no easy lactose-free swap.")) }
        out.addAll(gutFlags(recipe, person))
        dislikeHits(recipeText(recipe), person).forEach { out.add(FodmapFlag("$it (disliked)", "${person.name} doesn't like $it.")) }
        return out.distinctBy { it.label }
    }

    fun cautionFlags(food: Food, person: Person): List<FodmapFlag> {
        val out = ArrayList<FodmapFlag>()
        if (hasLactose(person)) when (Lactose.foodLevel(food)) {
            "heavy" -> out.add(FodmapFlag("dairy", "Mostly milk or soft dairy, so high in lactose." +
                (Swaps.foodTip(food)?.let { " Try $it." } ?: "")))
            "some" -> out.add(FodmapFlag("a little dairy", "Has a little dairy; small amounts are often tolerated."))
        }
        // Lactose is already covered above for lactose-intolerant people.
        out.addAll(gutFlags(food, person).filter { !(hasLactose(person) && it.label == "lactose") })
        dislikeHits(foodText(food), person).forEach { out.add(FodmapFlag("$it (disliked)", "${person.name} doesn't like $it.")) }
        return out.distinctBy { it.label }
    }
}

object Planner {

    private const val NO_REPEAT_DAYS = 3
    /** Score cost per gut trigger for a person with IBS. Set to 0 in tests to compare. */
    @JvmField var IBS_FLAG_PENALTY = 1.2
    /** Score bonus for the household's own "core" recipes (they should make up most of each week). */
    @JvmField var CORE_BONUS = 2.5

    fun isCore(r: Recipe) = "core" in r.tags

    fun fits(recipe: Recipe, person: Person): Boolean = Diet.fitsRecipe(recipe, person)

    /** Ingredient cost for the whole recipe (serves = recipe.serves). */
    fun recipeCost(r: Recipe, lactoseSwapped: Boolean = false): Int =
        (if (lactoseSwapped) Swaps.applyLactose(r.ingredients) else r.ingredients).sumOf { it.priceBdt }
    fun costPerServing(r: Recipe, lactoseSwapped: Boolean = false): Float = recipeCost(r, lactoseSwapped).toFloat() / max(1, r.serves)

    /** The meal a recipe is most naturally eaten at (for callers without a slot). */
    fun defaultMeal(r: Recipe): MealType = r.mealTypes.minByOrNull { it.ordinal } ?: MealType.LUNCH

    /** Portion multiplier (0.75–1.5, step 0.25) so one person's plate meets their meal share. */
    fun servingsFor(person: Person, recipe: Recipe, meal: MealType = defaultMeal(recipe)): Float {
        if (recipe.kcal <= 0) return 1f
        val raw = Nutrition.mealKcal(person, meal) / recipe.kcal.toFloat()
        return ((raw.coerceIn(0.75f, 1.5f) * 4).roundToInt() / 4f)
    }

    fun totalServings(slot: PlanSlot, recipe: Recipe, people: List<Person>): Float =
        people.filter { it.id in slot.personIds }.sumOf { servingsFor(it, recipe, slot.meal).toDouble() }.toFloat()

    fun slotCost(slot: PlanSlot, people: List<Person>): Int {
        val r = RecipeDb.byId(slot.recipeId) ?: return 0
        val swapped = people.any { it.id in slot.personIds && Diet.hasLactose(it) }
        return (costPerServing(r, swapped) * totalServings(slot, r, people)).roundToInt()
    }

    /** "Afra: 1 serving · Raiyan: 1.25" */
    fun servingsLabel(slot: PlanSlot, people: List<Person>): String {
        val r = RecipeDb.byId(slot.recipeId) ?: return ""
        return people.filter { it.id in slot.personIds }.sortedBy { it.name }.joinToString(" · ") {
            val s = servingsFor(it, r, slot.meal)
            val n = if (s % 1f == 0f) s.toInt().toString() else s.toString()
            "${it.name}: $n serving" + if (s == 1f) "" else "s"
        }
    }

    /**
     * Higher is better. [remainingBudget] is what's left for the rest of the week; [slotsLeft] spreads it.
     * [recentIds] = recipes used recently (each occurrence is a small variety penalty).
     */
    fun score(
        recipe: Recipe, people: List<Person>, mealType: MealType, remainingBudget: Int,
        slotsLeft: Int = 1, recentIds: Collection<String> = emptyList(), preferCore: Boolean = true
    ): Double {
        if (people.isEmpty()) return 0.0
        var s = 0.0
        val text = Diet.recipeText(recipe)
        for (p in people) {
            s += min(2, Diet.likeHitsCached("r:" + recipe.id, text, p)) * 1.5
            // Calorie fit after portion scaling; a dish that can't reach the share even at 1.5x scores lower.
            val share = Nutrition.mealKcal(p, mealType).toDouble()
            val plate = recipe.kcal * servingsFor(p, recipe, mealType)
            s += 3.0 * (1.0 - min(1.0, abs(plate - share) / share)) / people.size
        }
        if (recipe.kcal > 0) {
            s += 4.0 * min(0.4, recipe.protein * 4.0 / recipe.kcal)          // protein density, ~1.6 max
            s += 0.5 * min(1.0, recipe.fiber / 8.0)
        }
        val cost = costPerServing(recipe, people.any { Diet.hasLactose(it) }) * people.sumOf { servingsFor(it, recipe, mealType).toDouble() }
        val allowance = max(1.0, remainingBudget.toDouble() / max(1, slotsLeft))
        s += if (cost <= allowance) 1.0 - 0.5 * cost / allowance else -2.0 * (cost / allowance - 1.0)
        s -= 0.8 * recentIds.count { it == recipe.id }
        // Gut comfort: each IBS trigger costs a lot (not a hard exclude: onion/garlic are in most home cooking).
        val swapped = people.any { Diet.hasLactose(it) }
        for (p in people) if (Diet.hasIbs(p)) s -= IBS_FLAG_PENALTY * Fodmap.count(recipe, swapped)
        if (swapped) s -= 0.3 * Diet.swapsForGroup(recipe, people).size   // naturally dairy-free dishes first
        if (preferCore && isCore(recipe)) s += CORE_BONUS
        return s
    }

    private fun candidates(meal: MealType, people: List<Person>): List<Recipe> =
        RecipeDb.recipes.filter { meal in it.mealTypes && Diet.fitsGroup(it, people) }

    /**
     * Seven days × four meals. Prefers one shared dish everyone in [people] can eat; otherwise separate slots.
     * Deterministic for a given [seed]. No recipe twice within 3 days (relaxed only if nothing else fits).
     * "core" recipes are strongly preferred. A person who fasts gets no slot for meals outside their eating window
     * (their day is spread over the other meals, see Nutrition.mealShare(p, meal)). On a day that is a cheat day for
     * everyone sharing dinner, that dinner becomes a cook-off slot with any fun dish (no core preference).
     */
    fun generateWeek(
        startEpochDay: Long, people: List<Person>, weeklyBudget: Int, seed: Long = startEpochDay
    ): List<PlanSlot> {
        if (people.isEmpty()) return emptyList()
        val rnd = java.util.Random(seed)
        val out = ArrayList<PlanSlot>()
        val lastUsed = HashMap<String, Long>()
        val history = ArrayList<String>()
        var remaining = (weeklyBudget * 0.9).roundToInt()   // leave ~10 % for tea, staples and treats
        val meals = MealType.values()
        var slotsLeft = 7 * meals.size

        // Candidates depend only on (meal, group): compute each once per week instead of once per slot.
        val pools = HashMap<Pair<MealType, List<String>>, List<Recipe>>()
        fun pick(day: Long, meal: MealType, group: List<Person>, cookOff: Boolean = false): Recipe? {
            val pool = pools.getOrPut(meal to group.map { it.id }) { candidates(meal, group) }
            if (pool.isEmpty()) return null
            val fresh = pool.filter { r -> lastUsed[r.id]?.let { day - it >= NO_REPEAT_DAYS } ?: true }
            val usable = fresh.ifEmpty { pool.filter { lastUsed[it.id] != day } }.ifEmpty { pool }
            // Cook-off: any dish they can all eat, a little more randomness so it feels like a treat, not the usual.
            val jitter = if (cookOff) 2.0 else 0.6
            return usable.maxByOrNull { score(it, group, meal, remaining, slotsLeft, history, preferCore = !cookOff) + rnd.nextDouble() * jitter }
        }

        for (d in 0 until 7) {
            val day = startEpochDay + d
            for (meal in meals) {
                val eaters = people.filter { Nutrition.mealShare(it, meal) > 0f }
                if (eaters.isEmpty()) { slotsLeft--; continue }
                val cookOff = meal == MealType.DINNER && Cheat.isSharedCheatDay(eaters, day)
                // One cheat meal (dinner, or the last meal in the eating window) on a cheat-meal day.
                val cheatMeal = !cookOff && eaters.any { p -> Cheat.isCheatMealDay(p, day) && meal == Fasting.meals(p).last() }
                val fun_ = cookOff || cheatMeal
                val shared = if (eaters.size > 1) pick(day, meal, eaters, fun_) else null
                val chosen: List<Pair<Recipe, List<Person>>> =
                    if (shared != null || eaters.size == 1) listOfNotNull((shared ?: pick(day, meal, eaters, fun_))?.let { it to eaters })
                    else eaters.mapNotNull { p -> pick(day, meal, listOf(p), cookOff || (Cheat.isCheatMealDay(p, day) && meal == Fasting.meals(p).last()))?.let { it to listOf(p) } }
                for ((r, group) in chosen) {
                    val slot = PlanSlot(day, meal, r.id, group.map { it.id }.toSet(), cookOff = cookOff && group.size > 1,
                        cheatMeal = !cookOff && group.any { p -> Cheat.isCheatMealDay(p, day) && meal == Fasting.meals(p).last() })
                    out.add(slot)
                    lastUsed[r.id] = day
                    history.add(r.id)
                    remaining -= slotCost(slot, people)
                }
                slotsLeft--
            }
        }
        return out
    }

    /**
     * Next-best alternative for [slot] among recipes everyone in the slot can eat. Repeated calls cycle through
     * the ranking. [plan] (the rest of the week) is used to avoid dishes within ±2 days.
     */
    fun swap(
        slot: PlanSlot, people: List<Person>, plan: List<PlanSlot> = emptyList(), weeklyBudget: Int = 7000
    ): PlanSlot? {
        val group = people.filter { it.id in slot.personIds }.ifEmpty { return null }
        val nearby = plan.filter { it.id != slot.id && abs(it.epochDay - slot.epochDay) < NO_REPEAT_DAYS }.map { it.recipeId }.toSet()
        val recent = plan.map { it.recipeId }
        val ranked = candidates(slot.meal, group)
            .filter { it.id == slot.recipeId || it.id !in nearby }
            .sortedWith(compareByDescending<Recipe> { score(it, group, slot.meal, weeklyBudget, 28, recent, preferCore = !slot.cookOff && !slot.cheatMeal) }.thenBy { it.id })
        if (ranked.size < 2 && ranked.firstOrNull()?.id == slot.recipeId) return null
        if (ranked.isEmpty()) return null
        val i = ranked.indexOfFirst { it.id == slot.recipeId }
        val next = ranked[(i + 1) % ranked.size]
        return slot.copy(recipeId = next.id, cooked = false)
    }
}
