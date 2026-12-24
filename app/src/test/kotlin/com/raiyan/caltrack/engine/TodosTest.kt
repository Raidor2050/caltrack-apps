package com.raiyan.caltrack.engine

import com.raiyan.caltrack.Flavor
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import java.time.ZoneId

class TodosTest {
    @Before fun reset() = T.resetStore()

    private val zone: ZoneId = ZoneId.systemDefault()
    private val today = Dates.today()
    private val me = Flavor.ME
    private val partner = Flavor.PARTNER
    private val DAY = 86_400_000L

    private fun item(id: String, list: String = Todos.SHARED, upd: Long = 1000L, day: Long? = null, time: Int? = null,
                     done: Boolean = false, deleted: Boolean = false, by: String = me, title: String = "t-$id") =
        TodoItem(id = id, list = list, title = title, epochDay = day, timeMinutes = time, done = done, by = by, updatedAt = upd, deleted = deleted)

    @Test fun sharedMergeLastWriterWinsAndKeepsBothSides() {
        val now = T.at(12)
        val ours = listOf(item("a", upd = now - 100, title = "ours-a"), item("b", upd = now - 50, title = "ours-b"), item("c", upd = now - 10))
        val theirs = listOf(item("a", upd = now - 20, title = "theirs-a"), item("b", upd = now - 90, title = "theirs-b"), item("d", upd = now - 5))
        val m = Todos.mergeShared(ours, theirs, now).associateBy { it.id }
        assertEquals("theirs-a", m["a"]!!.title)   // theirs newer
        assertEquals("ours-b", m["b"]!!.title)     // ours newer
        assertTrue("c" in m && "d" in m)
        // A tie keeps ours
        assertEquals("ours-a", Todos.mergeShared(listOf(item("a", upd = 5, title = "ours-a")), listOf(item("a", upd = 5, title = "x")), now)[0].title)
    }

    @Test fun tombstonesSyncDeletesAndArePrunedAfter30Days() {
        val now = T.at(12)
        val ours = listOf(item("a", upd = now - 100))
        val m = Todos.mergeShared(ours, listOf(item("a", upd = now - 10, deleted = true)), now)
        assertTrue(m.single().deleted)
        // An older edit doesn't bring a deleted item back
        assertTrue(Todos.mergeShared(m, listOf(item("a", upd = now - 50)), now).single().deleted)
        // Old tombstones go
        assertTrue(Todos.mergeShared(listOf(item("x", upd = now - 31 * DAY, deleted = true)), emptyList(), now).isEmpty())
        assertEquals(1, Todos.mergeShared(listOf(item("x", upd = now - 29 * DAY, deleted = true)), emptyList(), now).size)
        // Non-shared items in an incoming shared list are ignored
        assertTrue(Todos.mergeShared(emptyList(), listOf(item("p", list = partner)), now).isEmpty())
    }

    @Test fun partnerListIsTakenWholesaleAndOlderAppsKeepOurs() {
        val all = listOf(item("m1", list = me), item("p1", list = partner), item("p2", list = partner), item("s1"))
        val next = Todos.replacePartner(all, partner, listOf(item("p3", list = partner), item("sneaky", list = me), item("s9")))
        assertEquals(setOf("m1", "s1", "p3"), next.map { it.id }.toSet())
        assertSame(all, Todos.replacePartner(all, partner, null))
        assertEquals(setOf("m1", "s1"), Todos.replacePartner(all, partner, emptyList()).map { it.id }.toSet())
    }

    @Test fun syncDecodeReadsTodosAndMissingFieldsStayNull() {
        val now = System.currentTimeMillis()
        val base = JSONObject().put("from", partner).put("at", now).put("fromDay", today - 3)
        val old = Sync.Merge.decode(base.toString(), partner, me, null, now)!!
        assertNull(old.todos); assertNull(old.sharedTodos)
        val o = JSONObject(base.toString())
            .put("todos", JSONArray().put(item("p1", list = partner, upd = now).toJson()).put(item("m1", list = me, upd = now).toJson()))
            .put("sharedTodos", JSONArray().put(item("s1", upd = now + 5 * DAY).toJson()).put(JSONObject().put("garbage", 1)))
        val s = Sync.Merge.decode(o.toString(), partner, me, null, now)!!
        assertEquals(listOf("p1"), s.todos!!.map { it.id })
        assertEquals(listOf("s1"), s.sharedTodos!!.map { it.id })
        assertTrue(s.sharedTodos!![0].updatedAt <= now + 10 * 60_000L)   // a future clock is capped
        // Through the Store: older payload (nulls) keeps ours
        Store.addTodo(item("mine", list = me)); Store.addTodo(item("ours"))
        Store.replacePartnerTodos(partner, null); Store.mergeSharedTodos(null)
        assertEquals(setOf("mine", "ours"), Store.todos.map { it.id }.toSet())
        Store.replacePartnerTodos(partner, s.todos); Store.mergeSharedTodos(s.sharedTodos)
        assertEquals(setOf("mine", "ours", "p1", "s1"), Store.todos.map { it.id }.toSet())
    }

    @Test fun storeEditsOnlyOwnAndSharedListsAndRoundTripsJson() {
        Store.addTodo(item("p", list = partner))
        assertTrue(Store.todos.isEmpty())
        Store.addTodo(item("a", list = me, day = today, time = 18 * 60))
        Store.toggleTodo("a")
        assertTrue(Store.todo("a")!!.done); assertEquals(me, Store.todo("a")!!.doneBy)
        val old = Store.deleteTodo("a")!!
        assertNull(Store.todo("a")); assertTrue(Store.todos.single().deleted)
        Store.restoreTodo(old)
        assertEquals("t-a", Store.todo("a")!!.title)
        val j = Store.toJson()
        T.loadStore(j)
        val back = Store.todo("a")!!
        assertEquals(today, back.epochDay); assertEquals(18 * 60, back.timeMinutes)
        assertNull(TodoItem.fromJson(JSONObject().put("id", "x").put("list", "someone").put("title", "y")))
    }

    @Test fun nextPicksSoonestUpcomingOpenItem() {
        val now = T.at(12)
        val items = listOf(
            item("past", day = today, time = 9 * 60),
            item("later", day = today, time = 18 * 60),
            item("soon", day = today, time = 13 * 60),
            item("doneSooner", day = today, time = 12 * 60 + 30, done = true),
            item("untimed", day = today),
            item("nodate"),
            item("yesterday", day = today - 1)
        )
        assertEquals("soon", Todos.next(items, now, zone)?.id)
        assertEquals("untimed", Todos.next(items.filter { it.id != "soon" && it.id != "later" }, now, zone)?.id)
        // Just due (inside the 15 min grace) still counts
        assertEquals("j", Todos.next(listOf(item("j", day = today, time = 11 * 60 + 50)), now, zone)?.id)
        assertNull(Todos.next(listOf(item("nodate"), item("y", day = today - 1)), now, zone))
        assertEquals(4, Todos.leftToday(items, today))
        val g = Todos.groups(items, today)
        assertEquals(listOf("Earlier", "Today", "No date"), g.map { it.label })
        assertEquals(listOf("past", "soon", "later", "untimed", "doneSooner"), g[1].items.map { it.id })
        assertTrue(Todos.summary(items, now, false, zone)!!.startsWith("Next: t-soon at 1:00 PM · 4 left today"))
    }

    @Test fun reminderTimesMineAndSharedRespectingQuietForPartnerItems() {
        val now = T.at(12)
        val items = listOf(
            item("m", list = me, day = today, time = 18 * 60),
            item("p", list = partner, day = today, time = 17 * 60),       // partner's own list: never on this phone
            item("s", day = today + 1, time = 9 * 60, by = partner),
            item("lateMine", list = me, day = today, time = 23 * 60),      // inside quiet hours on purpose: still comes
            item("lateTheirs", day = today, time = 23 * 60 + 30, by = partner),  // partner added it in my quiet hours: skipped
            item("past", list = me, day = today, time = 11 * 60),
            item("done", list = me, day = today, time = 19 * 60, done = true),
            item("untimed", list = me, day = today)
        )
        val prefs = ReminderPrefs(quietStart = 22, quietEnd = 8)
        val r = Todos.reminderTimes(items, me, now, zone) { Reminders.isQuiet(prefs, it) }
        assertEquals(listOf("todo:m", "todo:lateMine", "todo:s"), r.map { it.second })
        assertEquals(T.at(18), r[0].first)
        assertEquals(T.at(9, 0, today + 1), r[2].first)
        // The toggle and the master switch turn them off
        Store.addTodo(item("m2", list = me, day = today + 1, time = 10 * 60))
        assertEquals(1, Reminders.todoTimes(ReminderPrefs(), now).size)
        assertTrue(Reminders.todoTimes(ReminderPrefs(todos = false), now).isEmpty())
        assertTrue(Reminders.todoTimes(ReminderPrefs(enabled = false), now).isEmpty())
        val (title, text) = Reminders.todoPhrase(item("z", title = "Groceries", day = today, time = 18 * 60), false)
        assertTrue(title.startsWith("Next on your day plan")); assertEquals("Next on your day plan: Groceries at 6:00 PM", text)
    }
}
