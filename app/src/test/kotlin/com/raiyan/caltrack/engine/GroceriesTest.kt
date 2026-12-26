package com.raiyan.caltrack.engine

import com.raiyan.caltrack.Flavor
import com.raiyan.caltrack.data.MealType
import com.raiyan.caltrack.data.RecipeDb
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

/** The shared grocery list: ticks, adds, edits, removals, order, saving, and the line-by-line sync merge. */
class GroceriesTest {
    @Before fun reset() = T.resetStore()

    private val me = Flavor.ME
    private val partner = Flavor.PARTNER
    private val DAY = 86_400_000L

    private fun g(name: String, upd: Long = 1000L, checked: Boolean = false, deleted: Boolean = false, qty: Float = 1f,
                  aisle: String = "Other", fromPlan: Boolean = false, price: Int = 0) =
        GroceryItem(name, qty, "pc", aisle, price, checked, fromPlan, updatedAt = upd, deleted = deleted)

    private fun live() = Store.groceries.map { it.name }
    private fun item(name: String) = Store.groceries.firstOrNull { it.name == name }

    /** The partner's phone as a decoded snapshot would hand it over. */
    private fun fromPartner(vararg items: GroceryItem): List<GroceryItem> {
        val now = System.currentTimeMillis()
        val o = JSONObject().put("from", partner).put("at", now).put("fromDay", Dates.today() - 3)
            .put("groceryItems", JSONArray().also { a -> items.forEach { a.put(it.toJson()) } })
        return Sync.Merge.decode(o.toString(), partner, me, null, now)!!.groceryItems!!
    }

    @Test fun aTickMadeHereSurvivesThePartnersNextSnapshot() {
        // Both phones have the same list; then I tick "Rice" at the shop, offline.
        Store.addGrocery(g("Rice")); Store.addGrocery(g("Eggs"))
        val theirCopy = Store.groceryState.map { it.copy() }
        Store.toggleGrocery(item("Rice")!!.key)
        // Their snapshot arrives first (they added "Milk" meanwhile). The whole-list overwrite used to undo my tick.
        Store.mergeGroceries(fromPartner(*(theirCopy + g("Milk", upd = System.currentTimeMillis())).toTypedArray()))
        assertTrue(item("Rice")!!.checked)
        assertEquals(listOf("Eggs", "Milk", "Rice"), live())
        // And their tick on another line comes through too.
        val eggs = Store.groceryState.first { it.name == "Eggs" }
        Store.mergeGroceries(fromPartner(eggs.copy(checked = true, updatedAt = eggs.updatedAt + 10)))
        assertTrue(item("Eggs")!!.checked); assertTrue(item("Rice")!!.checked)
        // Unticking here is a newer change and sticks against their older copy.
        Store.toggleGrocery(item("Rice")!!.key)
        Store.mergeGroceries(fromPartner(*theirCopy.map { it.copy(checked = true) }.toTypedArray()))
        assertFalse(item("Rice")!!.checked)
    }

    @Test fun aRemovedLineDoesNotComeBackAfterASync() {
        Store.addGrocery(g("Lemons")); Store.addGrocery(g("Salt"))
        val theirCopy = Store.groceryState.map { it.copy() }
        val old = Store.removeGrocery(item("Lemons")!!.key)!!
        assertEquals(listOf("Salt"), live())
        Store.mergeGroceries(fromPartner(*theirCopy.toTypedArray()))
        assertEquals(listOf("Salt"), live())
        // Undo brings it back, newer than the removal.
        Store.restoreGrocery(old)
        assertEquals(listOf("Lemons", "Salt"), live())
        // They remove "Salt" on their phone: gone here too.
        val salt = Store.groceryState.first { it.name == "Salt" }
        Store.mergeGroceries(fromPartner(salt.copy(deleted = true, updatedAt = salt.updatedAt + 1)))
        assertEquals(listOf("Lemons"), live())
        // "Bought ticked" removes the ticked lines for both phones.
        Store.addGrocery(g("Oil")); Store.toggleGrocery(item("Oil")!!.key)
        val beforeBuying = Store.groceryState.map { it.copy() }
        Store.clearCheckedGroceries()
        Store.mergeGroceries(fromPartner(*beforeBuying.toTypedArray()))
        assertEquals(listOf("Lemons"), live())
        // Old removals are forgotten after 30 days.
        val now = System.currentTimeMillis()
        assertTrue(Groceries.merge(listOf(g("x", upd = now - 31 * DAY, deleted = true)), emptyList(), now).isEmpty())
        assertEquals(1, Groceries.merge(listOf(g("x", upd = now - 29 * DAY, deleted = true)), emptyList(), now).size)
    }

    @Test fun bothPhonesEndWithTheSameListInTheSameOrder() {
        val now = 10_000L
        val ours = listOf(g("Onion", 5, aisle = "Produce"), g("Milk", 9, aisle = "Dairy & eggs"), g("Tea", 3, checked = true), g("Soap", 4))
        val theirs = listOf(g("Onion", 7, checked = true, aisle = "Produce"), g("Milk", 2, deleted = true, aisle = "Dairy & eggs"),
            g("Tea", 3, checked = false), g("Apples", 6, aisle = "Produce"))
        val a = Groceries.merge(ours, theirs, now); val b = Groceries.merge(theirs, ours, now)
        assertEquals(a, b)
        assertEquals(listOf("Apples", "Onion", "Milk", "Soap", "Tea"), a.map { it.name })
        assertTrue(a.first { it.name == "Onion" }.checked)     // their newer tick
        assertFalse(a.first { it.name == "Milk" }.deleted)     // our newer copy
        assertTrue(a.first { it.name == "Tea" }.checked)       // exact tie: settled the same on both phones
        assertTrue(Groceries.merge(emptyList(), emptyList(), now).isEmpty())
    }

    @Test fun addingALineThatIsAlreadyThereKeepsItsAmount() {
        Store.addGrocery(g("Onion", qty = 3f, price = 60, fromPlan = true))
        Store.toggleGrocery(item("Onion")!!.key)
        // Typing "onion" again used to replace the plan's 3 pc and price with a bare 1 pc.
        Store.addGrocery(GroceryItem("onion", 1f, "pc", "Other", 0))
        val o = Store.groceries.single()
        assertEquals(3f, o.qty); assertEquals(60, o.priceBdt); assertFalse(o.checked)   // back on the list, unticked
        Store.addGrocery(GroceryItem("   ", 1f, "pc", "Other", 0))
        assertEquals(1, Store.groceries.size)
        // A new line lands in aisle order, the same place on both phones.
        Store.addGrocery(GroceryItem("Apples", 1f, "pc", "Produce", 0))
        assertEquals(listOf("Apples", "Onion"), live())
    }

    @Test fun editingAndRemovingLines() {
        Store.addGrocery(g("Lemon")); Store.addGrocery(g("Bread", aisle = "Bakery"))
        assertTrue(Store.editGrocery(item("Lemon")!!.key, "Lemon", 4f))
        assertEquals(4f, item("Lemon")!!.qty)
        // A new name is a new line, and the old name is removed for both phones.
        val before = Store.groceryState.map { it.copy() }
        assertTrue(Store.editGrocery(item("Lemon")!!.key, "Limes", 4f))
        assertEquals(listOf("Bread", "Limes"), live())
        Store.mergeGroceries(fromPartner(*before.toTypedArray()))
        assertEquals(listOf("Bread", "Limes"), live())
        // Nonsense isn't saved
        assertFalse(Store.editGrocery(item("Limes")!!.key, "", 1f))
        assertFalse(Store.editGrocery(item("Limes")!!.key, "Limes", Float.NaN))
        assertFalse(Store.editGrocery("nope|pc", "x", 1f))
        assertNull(Store.removeGrocery("nope|pc"))
        Store.toggleGrocery("nope|pc")
        assertEquals(listOf("Bread", "Limes"), live())
    }

    @Test fun ticksAndRemovalsSurviveARestart() {
        Store.addGrocery(g("Rice")); Store.addGrocery(g("Dal")); Store.addGrocery(g("Ghee"))
        Store.toggleGrocery(item("Rice")!!.key)
        Store.removeGrocery(item("Dal")!!.key)
        T.loadStore(Store.toJson())
        assertEquals(listOf("Ghee", "Rice"), live())
        assertTrue(item("Rice")!!.checked)
        assertTrue(Store.groceryState.first { it.name == "Dal" }.deleted)   // the removal is remembered, so it still syncs
        // Files from older versions (no stamps) still load
        T.loadStore(JSONObject().put("groceries", JSONArray().put(JSONObject().put("name", "Old").put("qty", 2).put("unit", "pc").put("checked", true))))
        assertEquals(listOf("Old"), live()); assertTrue(item("Old")!!.checked)
    }

    @Test fun rebuildingFromThePlanKeepsTicksAndLetsThePartnersTickWin() {
        val r = RecipeDb.recipes.first { it.ingredients.size >= 3 }
        val day = Dates.today()
        val slots = listOf(PlanSlot(day, MealType.DINNER, r.id, setOf(me, partner)))
        Store.setPlan(slots, day, 7)
        Store.rebuildGroceries(day, 7)
        val names = live()
        assertTrue(names.isNotEmpty())
        val first = Store.groceries.first()
        Store.addGrocery(g("Toothpaste"))
        val theirCopy = Store.groceryState.map { it.copy() }
        // They tick the first line on their phone; I rebuild from the same plan before their snapshot arrives.
        val theirTick = theirCopy.first { it.key == first.key }.let { it.copy(checked = true, updatedAt = it.updatedAt + 1) }
        Store.rebuildGroceries(day, 7)
        assertEquals(theirCopy.filter { !it.deleted }.map { it.updatedAt }, Store.groceries.map { it.updatedAt })   // unchanged lines keep their stamp
        Store.mergeGroceries(fromPartner(theirTick))
        assertTrue(Store.groceries.first { it.key == first.key }.checked)
        assertTrue(item("Toothpaste") != null)                                            // hand-added lines stay
        // A line the plan no longer needs is removed for both phones, not just here.
        Store.setPlan(emptyList(), day, 7)
        Store.rebuildGroceries(day, 7)
        assertEquals(listOf("Toothpaste"), live())
        Store.mergeGroceries(fromPartner(*theirCopy.toTypedArray()))
        assertEquals(listOf("Toothpaste"), live())
    }

    @Test fun anOlderPartnerAppSendsTheWholeListAndMissingLinesAreRemoved() {
        Store.addGrocery(g("A")); Store.addGrocery(g("B"))
        Store.setGroceries(listOf(g("B", checked = true), g("C")))
        assertEquals(listOf("B", "C"), live()); assertTrue(item("B")!!.checked)
        assertTrue(Store.groceryState.first { it.name == "A" }.deleted)
        // The snapshot keeps both forms: the plain list for older apps and the stamped lines for newer ones.
        val now = System.currentTimeMillis()
        val old = Sync.Merge.decode(JSONObject().put("from", partner).put("at", now).put("fromDay", Dates.today() - 3)
            .put("groceries", JSONArray().put(g("Z").toJson())).toString(), partner, me, null, now)!!
        assertNull(old.groceryItems); assertEquals(listOf("Z"), old.groceries!!.map { it.name })
        // Garbage lines are dropped; a clock days ahead is pulled back; duplicate names keep the newest.
        val s = fromPartner(g("Q", upd = now + 5 * DAY), g("  "), g("dup", upd = 5), g("DUP", upd = 9, checked = true))
        assertEquals(setOf("Q", "DUP"), s.map { it.name }.toSet())
        assertTrue(s.first { it.name == "Q" }.updatedAt <= System.currentTimeMillis())
    }
}
