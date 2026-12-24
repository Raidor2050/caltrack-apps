package com.raiyan.caltrack.engine

import com.raiyan.caltrack.data.RecipeDb
import kotlin.math.ceil
import kotlin.math.roundToInt

object Groceries {

    val AISLE_ORDER = listOf("Produce", "Fish & meat", "Dairy & eggs", "Grains & dal", "Bakery", "Spices & oil", "Other")
    private fun aisleRank(a: String) = AISLE_ORDER.indexOf(a).let { if (it < 0) AISLE_ORDER.size else it }

    /** Shopping list for [slots]: each recipe's ingredients scaled to the servings everyone needs, merged by name+unit. */
    fun fromPlan(slots: List<PlanSlot>, people: List<Person>): List<GroceryItem> {
        val merged = LinkedHashMap<String, GroceryItem>()
        val rawPrice = HashMap<String, Double>()
        for (slot in slots) {
            val r = RecipeDb.byId(slot.recipeId) ?: continue
            val factor = Planner.totalServings(slot, r, people) / r.serves.coerceAtLeast(1)
            if (factor <= 0f) continue
            // One pot: if anyone in the slot is lactose intolerant, buy the lactose-free swap for the whole dish.
            val ings = if (people.any { it.id in slot.personIds && Diet.hasLactose(it) }) Swaps.applyLactose(r.ingredients) else r.ingredients
            for (ing in ings) {
                val item = GroceryItem(ing.name, ing.qty * factor, ing.unit, ing.aisle, 0, fromPlan = true)
                val k = item.key
                val existing = merged[k]
                if (existing == null) merged[k] = item else existing.qty += item.qty
                rawPrice[k] = (rawPrice[k] ?: 0.0) + ing.priceBdt * factor
            }
        }
        merged.values.forEach { it.qty = niceQty(it.qty, it.unit); it.priceBdt = (rawPrice[it.key] ?: 0.0).roundToInt() }
        return merged.values.sortedWith(compareBy<GroceryItem> { aisleRank(it.aisle) }.thenBy { it.name.lowercase() })
    }

    /** Regenerate from the plan but keep manual items and the checked state of items already on the list. */
    fun refresh(existing: List<GroceryItem>, slots: List<PlanSlot>, people: List<Person>): List<GroceryItem> {
        val checked = existing.filter { it.checked }.map { it.key }.toSet()
        val manual = existing.filter { !it.fromPlan }
        val fresh = fromPlan(slots, people).onEach { if (it.key in checked) it.checked = true }
        val freshKeys = fresh.map { it.key }.toSet()
        return (fresh + manual.filter { it.key !in freshKeys })
            .sortedWith(compareBy<GroceryItem> { aisleRank(it.aisle) }.thenBy { it.name.lowercase() })
    }

    fun total(items: List<GroceryItem>): Int = items.sumOf { it.priceBdt }
    fun remainingCost(items: List<GroceryItem>): Int = items.filter { !it.checked }.sumOf { it.priceBdt }

    /** Whole pieces round up; grams/ml to the nearest 10 (5 below 50); spoons and bunches to the nearest ½. */
    fun niceQty(q: Float, unit: String): Float = when (unit.lowercase()) {
        "pc", "pcs", "clove", "piece", "pack", "can" -> ceil(q - 0.05f).coerceAtLeast(1f)
        "g", "ml" -> if (q < 50f) ((q / 5f).roundToInt() * 5f).coerceAtLeast(5f) else (q / 10f).roundToInt() * 10f
        "kg", "l" -> (q * 10f).roundToInt() / 10f
        else -> ((q * 2f).roundToInt() / 2f).coerceAtLeast(0.5f)
    }

    /** "1.2 kg", "350 g", "3 pc", "1.5 tbsp" */
    fun qtyLabel(item: GroceryItem): String {
        var q = item.qty; var u = item.unit
        if (u == "g" && q >= 1000f) { q /= 1000f; u = "kg" }
        if (u == "ml" && q >= 1000f) { q /= 1000f; u = "L" }
        val n = if (q % 1f == 0f) q.toInt().toString() else "%.1f".format(q).trimEnd('0').trimEnd('.')
        return "$n $u"
    }
}
