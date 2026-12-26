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

    /**
     * Regenerate from the plan but keep manual items and the checked state of items already on the list. [existing] may
     * hold tombstones; lines the plan no longer needs become tombstones, so the removal syncs (see [replaceAll]).
     */
    fun refresh(existing: List<GroceryItem>, slots: List<PlanSlot>, people: List<Person>, now: Long = System.currentTimeMillis()): List<GroceryItem> {
        val live = existing.filter { !it.deleted }
        val checked = live.filter { it.checked }.map { it.key }.toSet()
        val manual = live.filter { !it.fromPlan }
        val fresh = fromPlan(slots, people).onEach { if (it.key in checked) it.checked = true }
        val freshKeys = fresh.map { it.key }.toSet()
        return replaceAll(existing, fresh + manual.filter { it.key !in freshKeys }, now)
    }

    fun total(items: List<GroceryItem>): Int = items.filter { !it.deleted }.sumOf { it.priceBdt }
    fun remainingCost(items: List<GroceryItem>): Int = items.filter { !it.checked && !it.deleted }.sumOf { it.priceBdt }

    // ---------- shared list: item-by-item sync (pure, JVM-testable) ----------

    /** Removed lines are remembered this long, so a phone that was offline can't bring them back. */
    const val TOMBSTONE_MS = 30L * 86_400_000L

    /** Aisle, then name: the same order on both phones, and a tick never moves a line. */
    private val order = compareBy<GroceryItem>({ aisleRank(it.aisle) }, { it.name.trim().lowercase() }, { it.key })
    fun sorted(items: List<GroceryItem>): List<GroceryItem> = items.sortedWith(order)

    /** The stamp for a change to [old] made now: always after its current stamp, so the change wins the merge. */
    fun stamp(old: GroceryItem?, now: Long): Long = maxOf(now, (old?.updatedAt ?: 0L) + 1)

    /** True when [a] beats [b]: the newer change wins; an exact tie is settled the same way on both phones. */
    fun wins(a: GroceryItem, b: GroceryItem): Boolean = when {
        a.updatedAt != b.updatedAt -> a.updatedAt > b.updatedAt
        a.deleted != b.deleted -> a.deleted
        a.checked != b.checked -> a.checked
        else -> a.toJson().toString() > b.toJson().toString()
    }

    private fun same(a: GroceryItem, b: GroceryItem) = a.name == b.name && a.qty == b.qty && a.unit == b.unit && a.aisle == b.aisle &&
        a.priceBdt == b.priceBdt && a.checked == b.checked && a.fromPlan == b.fromPlan && a.deleted == b.deleted

    /** Drops tombstones older than [TOMBSTONE_MS]. */
    fun prune(items: List<GroceryItem>, now: Long): List<GroceryItem> = items.filter { !it.deleted || now - it.updatedAt < TOMBSTONE_MS }

    /** The partner's list merged into ours line by line (by name and unit), newest change wins; removals stick. */
    fun merge(ours: List<GroceryItem>, theirs: List<GroceryItem>, now: Long): List<GroceryItem> {
        val byKey = LinkedHashMap<String, GroceryItem>()
        for (g in ours + theirs) { if (g.name.isBlank()) continue; val e = byKey[g.key]; if (e == null || wins(g, e)) byKey[g.key] = g }
        return sorted(prune(byKey.values.toList(), now))
    }

    /**
     * [existing] (tombstones included) becomes [wanted]: new or changed lines are stamped now, unchanged ones keep their
     * stamp (so a tick the partner made meanwhile still wins), and lines missing from [wanted] become tombstones.
     */
    fun replaceAll(existing: List<GroceryItem>, wanted: List<GroceryItem>, now: Long): List<GroceryItem> {
        val old = LinkedHashMap<String, GroceryItem>()
        existing.forEach { g -> val e = old[g.key]; if (e == null || wins(g, e)) old[g.key] = g }
        val want = wanted.filter { !it.deleted && it.name.isNotBlank() }.distinctBy { it.key }
        val wantKeys = want.mapTo(HashSet()) { it.key }
        val out = ArrayList<GroceryItem>()
        for (g in want) {
            val o = old[g.key]
            out.add(if (o != null && same(o, g.copy(deleted = false, updatedAt = o.updatedAt))) o.copy() else g.copy(deleted = false, updatedAt = stamp(o, now)))
        }
        for (o in old.values) if (o.key !in wantKeys) out.add(if (o.deleted) o.copy() else o.copy(deleted = true, checked = false, updatedAt = stamp(o, now)))
        return sorted(prune(out, now))
    }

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
