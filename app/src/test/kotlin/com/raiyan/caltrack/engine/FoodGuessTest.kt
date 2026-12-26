package com.raiyan.caltrack.engine

import com.raiyan.caltrack.data.FoodDb
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class FoodGuessTest {
    private val table by lazy { FoodGuesses.parseTable(File("app/src/main/assets/food_labels.tsv").readText()) }

    @Test fun tableCoversEveryClass() {
        assertEquals(2023, table.size)
        assertTrue((1..2023).all { it in table })
        val usable = table.values.filter { it.usable }
        assertTrue(usable.size > 1900)
        usable.forEach { d ->
            assertTrue(d.name, d.kcal100 in 1..900); assertTrue(d.name, d.serving in 10..700)
            assertFalse(d.name, d.name.startsWith("/m/") || d.name.startsWith("/g/"))
        }
    }

    @Test fun matchesPointAtRealFoods() {
        val matched = table.values.filter { it.foodId != null }
        assertTrue(matched.size >= 80)
        matched.forEach { assertNotNull(it.foodId, FoodDb.byId(it.foodId!!)) }
        assertEquals("chicken_biryani", table.values.first { it.name == "Hyderabadi biryani" }.foodId)
    }

    @Test fun topSkipsBackgroundAndUnusable() {
        val s = FloatArray(2024)
        s[0] = 0.9f                                   // background
        val sam = table.values.first { it.name == "Samosa" }.index; s[sam] = 0.6f
        val om = table.values.first { it.name == "Omelette" }.index; s[om] = 0.2f
        val bad = table.values.first { !it.usable }.index; s[bad] = 0.8f
        val tiny = table.values.first { it.name == "Pitha" }.index; s[tiny] = 0.01f
        val g = FoodGuesses.top(s, table)
        assertEquals(listOf("Samosa", "Omelette"), g.map { it.dish.name })
        assertEquals("singara", g[0].food().id)
    }

    @Test fun weakResultKeepsBestOrNothing() {
        val s = FloatArray(2024); val om = table.values.first { it.name == "Omelette" }.index
        s[om] = 0.03f
        assertEquals(1, FoodGuesses.top(s, table).size)
        s[om] = 0.01f
        assertTrue(FoodGuesses.top(s, table).isEmpty())
    }

    @Test fun modelFoodScalesFromPer100g() {
        val d = DishInfo(9, "Test dish", null, 200, 250, 10f, 20f, 8f, "🍛")
        val f = FoodGuesses.asFood(d)
        assertEquals(500, f.kcal); assertEquals(250, f.grams); assertEquals(25f, f.protein, 0.01f)
        assertTrue(FoodGuesses.isModelFood(f.id)); assertNull(FoodDb.byId(f.id))
        val e = Estimate.forFood(f, 125)
        assertEquals(250, e.kcal)
    }

    @Test fun averageOfPhotos() {
        val a = FoodGuesses.average(listOf(floatArrayOf(0.2f, 0.8f), floatArrayOf(0.6f, 0.4f)))
        assertEquals(0.4f, a[0], 1e-5f); assertEquals(0.6f, a[1], 1e-5f)
        assertEquals(0, FoodGuesses.average(emptyList()).size)
    }
}
