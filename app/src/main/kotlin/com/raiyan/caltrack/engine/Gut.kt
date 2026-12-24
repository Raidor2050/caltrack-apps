package com.raiyan.caltrack.engine

import com.raiyan.caltrack.data.Food
import com.raiyan.caltrack.data.FoodCategory
import com.raiyan.caltrack.data.Ingredient
import com.raiyan.caltrack.data.Recipe
import java.util.concurrent.ConcurrentHashMap

// Gut-comfort helpers for Person.conditions ("lactose", "ibs"). General guidance only, not medical advice.
// FODMAP notes follow mainstream Monash University low-FODMAP guidance; items we weren't sure of are left out.

/** Lower-case, hyphens and punctuation to single spaces, so phrases like "garlic-infused oil" match reliably. */
internal fun normText(s: String): String = Diet.tokens(s).joinToString(" ")

/** Lactose detection for ingredients and bundled foods. */
object Lactose {

    /** Lactose-free or non-dairy phrases removed before looking for dairy words. */
    private val SAFE = listOf(
        "lactose free", "peanut butter", "coconut milk", "coconut cream", "coconut yogurt", "coconut yoghurt",
        "oat milk", "soy milk", "soya milk", "almond milk", "rice milk", "cocoa butter", "butternut", "ghee"
    )
    private val WORDS = listOf(
        "milk", "doi", "yogurt", "yoghurt", "curd", "cheese", "paneer", "chhana", "cream", "malai",
        "khoa", "khoya", "butter", "lassi", "whey", "kheer", "ice cream", "condensed", "matha", "borhani"
    )

    fun stripSafe(text: String): String {
        var t = " " + normText(text) + " "
        for (s in SAFE) t = t.replace(" $s ", " ")
        return t
    }

    /** True if an ingredient line holds lactose-containing dairy (ghee and lactose-free products don't count). */
    private val dairyCache = ConcurrentHashMap<String, Boolean>()

    fun isDairy(ingredientName: String): Boolean = dairyCache.getOrPut(ingredientName) { computeDairy(ingredientName) }

    private fun computeDairy(ingredientName: String): Boolean {
        if (normText(ingredientName).contains("lactose free")) return false
        val t = stripSafe(ingredientName)
        return WORDS.any { Diet.mentions(t, it) }
    }

    /** Foods whose main part is milk, yogurt, cream, chhana or soft cheese: these don't fit a lactose-intolerant person. */
    private val HEAVY_FOODS = setOf(
        "semai", "oats_milk", "chira_doi", "cornflakes_milk", "muesli_yogurt", "pasta_white_sauce", "chicken_korma",
        "mutton_rezala", "paneer_butter", "dal_makhani", "milk_whole", "milk_lowfat", "doi_plain", "greek_yogurt", "greek_yogurt_bowl", "palak_paneer",
        "paneer", "cheese_slice", "patishapta", "roshogolla", "chomchom", "kalojam", "shondesh", "mishti_doi", "payesh",
        "suji_halua", "firni", "ice_cream", "custard", "falooda", "kulfi", "milk_tea", "cappuccino", "latte",
        "iced_coffee", "instant_coffee", "lassi", "borhani", "matha", "whey_milk", "banana_smoothie", "milkshake"
    )
    /** Tagged dairy only because of ghee: fine for lactose intolerance. */
    private val GHEE_ONLY = setOf("ghee", "polao", "dal_tadka", "laddu")
    private val HEAVY_WORDS = listOf("milk", "doi", "yogurt", "yoghurt", "lassi", "paneer", "cream", "malai", "kheer", "chhana", "curd")

    /** "heavy" (skip), "some" (a little dairy: small amounts are often tolerated), or "none". */
    fun foodLevel(f: Food): String {
        if (f.id in HEAVY_FOODS) return "heavy"
        if (f.id in GHEE_ONLY) return "none"
        if ("dairy" !in f.tags) return "none"
        val t = stripSafe(f.name + " " + f.keywords.joinToString(" "))
        return if (HEAVY_WORDS.any { Diet.mentions(t, it) }) "heavy" else "some"
    }

    fun dairyIngredients(r: Recipe): List<Ingredient> = r.ingredients.filter { isDairy(it.name) }
}

/** Lactose-free swaps for dairy ingredients. */
object Swaps {

    /** Lactose-free version of a dairy ingredient, or null if there is no good swap (or it isn't dairy). */
    private val cache = ConcurrentHashMap<String, String>()

    fun lactoseFree(ingredientName: String): String? =
        cache.getOrPut(ingredientName) { computeSwap(ingredientName) ?: "" }.ifEmpty { null }

    private fun computeSwap(ingredientName: String): String? {
        if (!Lactose.isDairy(ingredientName)) return null
        val t = Lactose.stripSafe(ingredientName)
        fun has(vararg w: String) = w.any { Diet.mentions(t, it) }
        return when {
            has("condensed", "khoa", "khoya", "kheer") -> null
            has("ice cream") -> "Lactose-free or coconut ice cream"
            has("greek") && has("yogurt", "yoghurt") -> "Lactose-free Greek yogurt"
            has("buttermilk", "lassi", "matha", "borhani") -> "Lactose-free yogurt, thinned with water"
            has("doi", "yogurt", "yoghurt", "curd") -> "Lactose-free yogurt (or coconut yogurt)"
            has("paneer", "chhana", "cottage") -> "Firm tofu"
            has("cream", "malai") -> "Coconut cream"
            has("cheese") -> "Lactose-free cheese (or a little aged cheddar)"
            has("whey") -> "Whey isolate (very low lactose)"
            has("milk") -> "Lactose-free milk"
            has("butter") -> "Ghee"
            else -> null
        }
    }

    /** Rough price multiplier of the swap vs the original in Dhaka (lactose-free products are often imported). */
    fun priceFactor(swap: String): Float {
        val t = swap.lowercase()
        return when {
            t.startsWith("lactose-free") -> 1.8f
            t.startsWith("coconut") -> 1.2f
            t.startsWith("hard aged") -> 1.5f
            t.startsWith("whey isolate") -> 1.4f
            t == "ghee" -> 1.3f
            else -> 1f
        }
    }

    /** Applies lactose swaps to [ings]: swapped ingredient (same qty/unit/aisle, adjusted price). */
    fun applyLactose(ings: List<Ingredient>): List<Ingredient> = ings.map { ing ->
        val s = lactoseFree(ing.name)
        if (s == null) ing else ing.copy(name = s, priceBdt = (ing.priceBdt * priceFactor(s)).toInt())
    }

    /** A short lactose-free alternative for a dairy-heavy bundled food, for the UI ("Try lal cha instead"). */
    fun foodTip(f: Food): String? = when (f.id) {
        "milk_tea" -> "lal cha or lebu cha, or cha with lactose-free milk"
        "cappuccino", "latte", "iced_coffee", "instant_coffee" -> "black coffee, or coffee with lactose-free milk"
        "milk_whole", "milk_lowfat" -> "lactose-free milk"
        "doi_plain", "greek_yogurt", "mishti_doi" -> "lactose-free or coconut yogurt"
        "lassi", "borhani", "matha" -> "a lassi made with lactose-free yogurt"
        "oats_milk", "cornflakes_milk" -> "the same with lactose-free milk"
        "chira_doi", "muesli_yogurt" -> "the same with lactose-free yogurt"
        "paneer", "paneer_butter" -> "firm tofu"
        "palak_paneer" -> "palak with firm tofu instead of paneer"
        "greek_yogurt_bowl" -> "the same bowl with lactose-free Greek yogurt"
        "ice_cream", "kulfi" -> "a fruit bowl or lactose-free ice cream"
        "whey_milk", "banana_smoothie", "milkshake" -> "the same made with lactose-free milk"
        else -> null
    }
}

/** A gut-comfort flag: short [label] for chips ("onion"), longer [reason] for detail. */
data class FodmapFlag(val label: String, val reason: String)

/**
 * Common IBS triggers by keyword. Most are high-FODMAP per Monash University guidance; spicy, fried,
 * fizzy and coffee aren't FODMAPs but are common IBS triggers. General guidance only.
 */
object Fodmap {

    private class Rule(val label: String, val reason: String, val words: List<String>, val unless: List<String> = emptyList())

    /** Low-FODMAP forms removed before matching everything. */
    private val SAFE = listOf(
        "garlic infused oil", "garlic oil", "spring onion greens", "spring onion green", "green part of spring onion",
        "scallion greens", "chive", "chives", "lactose free", "chaler ruti", "rice flour", "rice noodle", "rice noodles",
        "gluten free", "coconut milk", "coconut cream", "coconut yogurt", "peanut butter", "honeydew", "sprout", "sprouts",
        "sprouted", "green beans"
    )

    private val RULES = listOf(
        Rule("onion", "Onion is high in fructans. Spring onion greens or chives give the flavour more gently.", listOf("onion", "peyaj", "piyaj", "shallot")),
        Rule("garlic", "Garlic is high in fructans. Garlic-infused oil keeps the taste without them.", listOf("garlic", "roshun", "rasun")),
        Rule("chickpeas", "Chickpeas (chola) are high in GOS. A small portion of canned, rinsed chickpeas is gentler.", listOf("chickpea", "chola", "chana", "ghugni", "hummus", "besan")),
        Rule("beans", "Kidney, black and baked beans are high in GOS.", listOf("rajma", "kidney bean", "black bean", "baked bean", "mixed beans", "lobia")),
        Rule("soy milk", "Soy milk made from whole soybeans is high in GOS (soy-protein versions are fine).", listOf("soy milk", "soya milk")),
        Rule("cauliflower", "Cauliflower is high in mannitol (a polyol).", listOf("cauliflower", "fulkopi", "phulkopi")),
        Rule("cabbage", "Cabbage is usually fine as a small side (about ¾ cup); bigger helpings are higher in polyols and fructans and can cause gas. A carrot-and-lettuce slaw is gentler.",
            listOf("cabbage", "badhakopi", "bandhakopi", "coleslaw")),
        Rule("mushroom", "Mushrooms are high in mannitol (oyster mushrooms are the gentler kind).", listOf("mushroom")),
        Rule("fructose-rich fruit", "Apple, pear, mango, watermelon and stone fruit are high in fructose or polyols. Orange, papaya, pineapple, grapes or a firm banana are gentler.",
            listOf("apple", "pear", "mango", "watermelon", "tormuj", "peach", "plum", "cherry", "cherries", "nectarine", "apricot"), unless = listOf("pineapple")),
        Rule("dried fruit", "Dried fruit like dates and raisins is high in fructans beyond a small spoonful.", listOf("raisin", "kishmish", "khejur", "dates", "dried fruit", "prune")),
        Rule("honey", "Honey is high in excess fructose.", listOf("honey", "modhu")),
        Rule("cashew / pistachio", "Cashews and pistachios are high in GOS and fructans. Peanuts or walnuts are gentler.", listOf("cashew", "kaju", "pistachio")),
        Rule("lactose", "Milk, doi and soft dairy contain lactose. Lactose-free versions are gentler.",
            listOf("milk", "doi", "yogurt", "yoghurt", "curd", "lassi", "ice cream", "kheer", "payesh", "condensed", "cottage cheese", "ricotta", "chhana", "custard", "borhani", "matha", "kulfi", "malai", "cream")),
        Rule("sugar-free sweetener", "Sorbitol, xylitol and other polyol sweeteners commonly cause bloating.", listOf("sorbitol", "xylitol", "mannitol", "maltitol", "isomalt", "sugar free")),
        Rule("fizzy drink", "Fizzy drinks add gas and often bloating.", listOf("cola", "soda", "soft drink", "fizzy", "carbonated", "sprite", "fanta", "7up", "energy drink")),
        Rule("coffee", "Coffee speeds up the gut; 1–2 cups a day is a common limit.", listOf("coffee", "espresso", "latte", "cappuccino", "americano"))
    )

    private val WHEAT = listOf("atta", "wheat", "maida", "bread", "ruti", "roti", "chapati", "paratha", "porota", "naan", "pasta",
        "noodle", "spaghetti", "macaroni", "semolina", "suji", "luchi", "puri", "bun", "toast", "pizza", "burger", "sandwich",
        "shawarma", "pancake", "semai", "vermicelli", "haleem", "cake", "pastry", "biscuit", "puff", "roll", "wrap")
    private val LENTILS = listOf("dal", "daal", "lentil", "masoor", "musur", "moong", "mung", "khichuri")

    val WHEAT_FLAG = FodmapFlag("big wheat portion", "Wheat is high in fructans in larger portions. One ruti or one slice of bread is usually fine; rice is gentler.")
    val LENTIL_FLAG = FodmapFlag("big dal portion", "A normal small bowl of dal is usually tolerated; large portions of lentils are high in GOS.")
    val SPICY_FLAG = FodmapFlag("very spicy", "Very spicy food is a common IBS trigger (not a FODMAP).")
    val FRIED_FLAG = FodmapFlag("fried / oily", "Very fried or oily food is a common IBS trigger (not a FODMAP).")

    private fun clean(text: String): String {
        var t = " " + normText(text) + " "
        for (s in SAFE) t = t.replace(" $s ", " ")
        return t
    }

    private fun ruleHits(text: String, skipLactose: Boolean = false): List<FodmapFlag> {
        val lactoseFree = normText(text).contains("lactose free")
        val t = clean(text)
        return RULES.filter { r ->
            if (r.label == "lactose" && (skipLactose || lactoseFree)) return@filter false
            var tt = t
            for (u in r.unless) tt = tt.replace(" $u ", " ")
            r.words.any { Diet.mentions(tt, it) }
        }.map { FodmapFlag(it.label, it.reason) }
    }

    internal fun isWheat(text: String) = clean(text).let { t -> WHEAT.any { Diet.mentions(t, it) } }
    internal fun isLentil(text: String) = clean(text).let { t -> LENTILS.any { Diet.mentions(t, it) } && !Diet.mentions(t, "chana") }

    /** Reasons for every trigger the text mentions (no portion logic). */
    fun flags(text: String): List<String> = hits(text).map { it.reason }

    fun hits(text: String): List<FodmapFlag> {
        val out = ruleHits(text).toMutableList()
        if (isWheat(text)) out.add(WHEAT_FLAG)
        return out
    }

    private val foodCache = ConcurrentHashMap<String, List<FodmapFlag>>()
    private val recipeCache = ConcurrentHashMap<String, List<FodmapFlag>>()

    val MASALA_FLAG = FodmapFlag("onion & garlic (likely)", "Most curries, bhuna, biryani, dal and street snacks are cooked with onion and garlic.")
    private val MASALA_CATS = setOf(FoodCategory.CURRY, FoodCategory.LENTILS, FoodCategory.FAST_FOOD)
    private val MASALA_WORDS = listOf("curry", "bhuna", "biryani", "tehari", "polao", "pulao", "fried rice", "haleem", "korma",
        "kalia", "rezala", "jhalfrezi", "chotpoti", "fuchka", "singara", "samosa", "piyaju", "pakora", "kebab", "shawarma",
        "bhaji", "bhorta", "jhalmuri", "khichuri", "tikka", "roast", "tandoori", "jhol", "chorchori", "roll")

    /** Flags for one bundled food at its listed portion. */
    fun forFood(f: Food): List<FodmapFlag> = foodCache.getOrPut(f.id) {
        val text = f.name + " " + f.keywords.joinToString(" ")
        val out = ruleHits(text).toMutableList()
        val t = clean(text)
        if (out.none { it.label == "onion" || it.label == "garlic" } &&
            (f.category in MASALA_CATS || MASALA_WORDS.any { Diet.mentions(t, it) })) out.add(MASALA_FLAG)
        if (out.none { it.label == "lactose" } && Lactose.foodLevel(f) == "heavy")
            out.add(RULES.first { it.label == "lactose" }.let { FodmapFlag(it.label, it.reason) })
        if (isWheat(text) && f.grams > 50) out.add(WHEAT_FLAG)
        if (isLentil(text) && f.grams > 250) out.add(LENTIL_FLAG)
        if ("spicy" in f.tags) out.add(SPICY_FLAG)
        if ("fried" in f.tags) out.add(FRIED_FLAG)
        out.distinctBy { it.label }
    }

    /** Flags for one ingredient line of a recipe that serves [serves], with portion logic for wheat and lentils. */
    fun forIngredient(ing: Ingredient, serves: Int): List<FodmapFlag> {
        val out = ArrayList<FodmapFlag>(ruleHits(ing.name))
        val per = ing.qty / serves.coerceAtLeast(1)
        val unit = ing.unit.lowercase()
        if (isWheat(ing.name)) {
            val big = when (unit) { "g" -> per > 45f; "slice", "pc", "piece", "pcs" -> per > 1f; "tbsp", "tsp" -> false; else -> true }
            if (big) out.add(WHEAT_FLAG)
        }
        if (isLentil(ing.name)) {
            val big = when (unit) { "g" -> per > 40f; "cup" -> per > 0.25f; else -> false }
            if (big) out.add(LENTIL_FLAG)
        }
        return out
    }

    /** Flags for one serving of [r]; with [lactoseSwapped] the lactose-free swaps are applied first. */
    fun forRecipe(r: Recipe, lactoseSwapped: Boolean = false): List<FodmapFlag> = recipeCache.getOrPut(r.id + "|" + lactoseSwapped) {
        val ings = if (lactoseSwapped) Swaps.applyLactose(r.ingredients) else r.ingredients
        val out = ArrayList<FodmapFlag>()
        for (ing in ings) out.addAll(forIngredient(ing, r.serves))
        if ("spicy" in r.tags) out.add(SPICY_FLAG)
        if ("fried" in r.tags) out.add(FRIED_FLAG)
        out.distinctBy { it.label }
    }

    /** A gentler, low-FODMAP stand-in for a trigger word or ingredient, or null. */
    fun lowFodmapSwap(word: String): String? {
        val t = clean(word)
        fun has(vararg w: String) = w.any { Diet.mentions(t, it) }
        return when {
            has("onion", "peyaj", "piyaj", "shallot") -> "spring onion greens (green part only)"
            has("garlic", "roshun", "rasun") -> "garlic-infused oil"
            has("chickpea", "chola", "chana") -> "a small portion of canned, rinsed chickpeas"
            has("rajma", "kidney bean", "black bean", "baked bean") -> "a small portion of canned, rinsed lentils"
            has("atta", "wheat", "ruti", "roti", "chapati", "paratha", "naan", "bread", "maida") -> "rice, chaler ruti, or just one ruti"
            has("pasta", "noodle", "spaghetti", "macaroni") -> "rice noodles, or a smaller portion"
            has("cauliflower", "fulkopi") -> "carrot, lau (bottle gourd) or green beans"
            has("cabbage", "badhakopi", "bandhakopi") -> "carrot and lettuce (or just a small handful of cabbage)"
            has("lentil", "dal", "daal", "masoor", "musur", "moong", "mung") -> "a smaller bowl (about 40 g dry lentils each), or canned, rinsed lentils"
            has("mushroom") -> "oyster mushroom, or eggplant"
            has("apple", "pear", "mango", "watermelon", "peach", "plum", "cherry") -> "a firm banana, orange, papaya or pineapple"
            has("honey") -> "a little maple syrup or sugar"
            has("cashew", "kaju", "pistachio") -> "peanuts or walnuts"
            has("raisin", "kishmish", "khejur", "dates") -> "a few fresh grapes or orange segments"
            has("milk", "doi", "yogurt", "curd", "lassi") -> "the lactose-free version"
            has("cola", "soda", "fizzy", "soft drink") -> "plain or lemon water"
            else -> null
        }
    }

    /** Lower is gentler. Used by the planner and coach. */
    fun count(r: Recipe, lactoseSwapped: Boolean = false): Int = forRecipe(r, lactoseSwapped).size
    fun count(f: Food): Int = forFood(f).size
}
