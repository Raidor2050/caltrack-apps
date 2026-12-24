package com.raiyan.caltrack.engine

import com.raiyan.caltrack.data.FoodDb
import org.junit.Assert.assertTrue
import org.junit.Test

/** Hot engine paths stay cheap enough for a phone (JVM numbers; a phone is a few times slower). */
class PerfTest {
    private fun ms(block: () -> Unit): Long { val t = System.nanoTime(); block(); return (System.nanoTime() - t) / 1_000_000 }

    @Test fun hotPathsAreFast() {
        T.resetStore()
        val people = Store.people
        val cold = ms { Planner.generateWeek(Dates.today(), people, 7000) }
        val warm = ms { repeat(5) { Planner.generateWeek(Dates.today() + it, people, 7000) } } / 5
        val coach = ms { repeat(20) { people.forEach { Coach.suggestions(it) } } } / 20
        val p = people.first()
        val rank = ms { repeat(20) { FoodDb.foods.count { Diet.fitsFood(it, p) && Diet.likeHits(Diet.foodText(it), p) >= 0 } } } / 20
        Store.setPlan(Planner.generateWeek(Dates.today(), people, 7000), Dates.today(), 7)
        val groc = ms { repeat(5) { Store.rebuildGroceries(Dates.today(), 7) } } / 5
        val swap = ms { repeat(5) { Planner.swap(Store.plan.first(), people, Store.plan, 7000) } } / 5
        println("perf: groceries=${groc}ms swap=${swap}ms")
        println("perf: generateWeek cold=${cold}ms warm=${warm}ms, coach(both)=${coach}ms, food filter=${rank}ms")
        assertTrue("generateWeek warm $warm ms", warm < 400)
        assertTrue("coach $coach ms", coach < 100)
    }

    @Test fun tokensAreCachedAndCorrect() {
        val a = Diet.tokens("Ladies-finger fry, 2 pcs")
        assertTrue(a == listOf("ladies", "finger", "fry", "2", "pcs"))
        assertTrue(Diet.tokens("Ladies-finger fry, 2 pcs") === a)
    }
}
