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
                     done: Boolean = false, deleted: Boolean = false, by: String = me, title: String = "t-$id", made: Long = upd) =
        TodoItem(id = id, list = list, title = title, epochDay = day, timeMinutes = time, done = done, by = by, updatedAt = upd, deleted = deleted, createdAt = made)

    @Test fun sharedMergeLastWriterWinsAndKeepsBothSides() {
        val now = T.at(12)
        val ours = listOf(item("a", upd = now - 100, title = "ours-a"), item("b", upd = now - 50, title = "ours-b"), item("c", upd = now - 10))
        val theirs = listOf(item("a", upd = now - 20, title = "theirs-a"), item("b", upd = now - 90, title = "theirs-b"), item("d", upd = now - 5))
        val m = Todos.mergeShared(ours, theirs, now).associateBy { it.id }
        assertEquals("theirs-a", m["a"]!!.title)   // theirs newer
        assertEquals("ours-b", m["b"]!!.title)     // ours newer
        assertTrue("c" in m && "d" in m)
        // An exact tie is settled the same way on both phones (it used to keep each phone's own copy, so they disagreed for good)
        val tie = now - 5
        val x = listOf(item("a", upd = tie, title = "ours-a")); val y = listOf(item("a", upd = tie, title = "x"))
        assertEquals(Todos.mergeShared(x, y, now), Todos.mergeShared(y, x, now))
        assertTrue(Todos.mergeShared(listOf(item("a", upd = tie)), listOf(item("a", upd = tie, done = true)), now).single().done)
        assertTrue(Todos.mergeShared(listOf(item("a", upd = tie, deleted = true)), listOf(item("a", upd = tie, done = true)), now).single().deleted)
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

    // ---------- 1.3.8: making the lists work end to end ----------

    @Test fun orderStaysPutWhenAnItemIsEditedOrTickedAndUnticked() {
        // Three undated items added in order; editing the middle one (new stamp) used to move it to the bottom.
        val a = item("a", upd = 100, made = 100); val b = item("b", upd = 900, made = 200); val c = item("c", upd = 300, made = 300)
        assertEquals(listOf("a", "b", "c"), Todos.groups(listOf(c, b, a), today).single().items.map { it.id })
        // Ticked goes below the open ones; unticked comes back to its place.
        assertEquals(listOf("a", "c", "b"), Todos.groups(listOf(a, b.copy(done = true, updatedAt = 1000), c), today).single().items.map { it.id })
        assertEquals(listOf("a", "b", "c"), Todos.groups(listOf(a, b.copy(updatedAt = 1100), c), today).single().items.map { it.id })
        // Through the Store, with real stamps
        Store.addTodo(item("s1", list = me, made = 1)); Store.addTodo(item("s2", list = me, made = 2)); Store.addTodo(item("s3", list = me, made = 3))
        val before = Todos.groups(Todos.visible(Store.todos, me), today).single().items.map { it.id }
        assertTrue(Store.editTodo("s1", "renamed", "a note", null, null))
        Store.toggleTodo("s2"); Store.toggleTodo("s2")
        assertEquals(before, Todos.groups(Todos.visible(Store.todos, me), today).single().items.map { it.id })
        // The added-at time survives a save and reload; older files fall back to the edit stamp.
        T.loadStore(Store.toJson())
        assertEquals(before, Todos.groups(Todos.visible(Store.todos, me), today).single().items.map { it.id })
        assertEquals(77L, TodoItem.fromJson(JSONObject().put("id", "o").put("list", me).put("title", "old").put("upd", 77L))!!.createdAt)
    }

    @Test fun aTickOnAnOverdueItemCanBeUndoneToday() {
        val now = T.at(12)
        val overdue = item("o", list = me, day = today - 2, upd = now - DAY)
        assertEquals(listOf("Earlier"), Todos.groups(listOf(overdue), today).map { it.label })
        // Ticked today: it stays under Earlier (crossed out) so a mistaken tick can be taken back.
        val ticked = overdue.copy(done = true, updatedAt = now)
        assertEquals(listOf("o"), Todos.groups(listOf(ticked), today).single().items.map { it.id })
        // Ticked on an earlier day: tidied away as before.
        assertTrue(Todos.groups(listOf(overdue.copy(done = true, updatedAt = now - DAY)), today).isEmpty())
    }

    @Test fun aPartnerClockAFewMinutesAheadDoesNotUndoMyTick() {
        val now = System.currentTimeMillis()
        // Their phone's clock runs 15 minutes fast; they added the item just now.
        val theirs = item("s", upd = now + 15 * 60_000L, by = partner, title = "Pay rent")
        fun snapshotAt(t: Long) = JSONObject().put("from", partner).put("at", t).put("fromDay", today - 3)
            .put("sharedTodos", JSONArray().put(theirs.toJson())).toString()
        Store.mergeSharedTodos(Sync.Merge.decode(snapshotAt(now), partner, me, null, now)!!.sharedTodos)
        Store.toggleTodo("s")
        assertTrue(Store.todo("s")!!.done)
        // Their next snapshot, a few minutes later, still carries their (older) copy: my tick must stay.
        val later = now + 5 * 60_000L
        Store.mergeSharedTodos(Sync.Merge.decode(snapshotAt(later), partner, me, null, later)!!.sharedTodos)
        assertTrue(Store.todo("s")!!.done)
        assertEquals(me, Store.todo("s")!!.doneBy)
        // A wildly wrong clock (days ahead) is still pulled back.
        val wild = Sync.Merge.todoClock(item("w", upd = now + 3 * DAY), now)
        assertEquals(now, wild.updatedAt)
    }

    @Test fun savingTheEditSheetKeepsATickThatSyncedInMeanwhile() {
        Store.addTodo(item("s", title = "Buy flowers"))
        val opened = Store.todo("s")!!                    // the sheet opens with this copy
        // While it's open, the partner ticks it and that syncs in.
        Store.mergeSharedTodos(listOf(opened.copy(done = true, doneBy = partner, updatedAt = opened.updatedAt + 5_000)))
        assertTrue(Store.editTodo(opened.id, "Buy red flowers", "", today, 18 * 60))
        val t = Store.todo("s")!!
        assertEquals("Buy red flowers", t.title); assertTrue(t.done); assertEquals(partner, t.doneBy)
        assertEquals(today, t.epochDay); assertEquals(18 * 60, t.timeMinutes)
        // No day means no time; a blank title or a deleted item isn't saved.
        assertTrue(Store.editTodo("s", "x", "", null, 9 * 60)); assertNull(Store.todo("s")!!.timeMinutes)
        assertFalse(Store.editTodo("s", "   ", "", null, null))
        Store.deleteTodo("s"); assertFalse(Store.editTodo("s", "back?", "", null, null)); assertNull(Store.todo("s"))
    }

    @Test fun thePartnersListCanBeSeenButNotChangedHere() {
        Store.replacePartnerTodos(partner, listOf(item("p", list = partner, by = partner, title = "Their thing", upd = 50)))
        assertEquals(listOf("p"), Todos.visible(Store.todos, partner).map { it.id })
        Store.toggleTodo("p"); assertFalse(Store.todo("p")!!.done)
        assertNull(Store.deleteTodo("p")); assertNotNull(Store.todo("p"))
        assertFalse(Store.editTodo("p", "mine now", "", null, null)); assertEquals("Their thing", Store.todo("p")!!.title)
        Store.updateTodo(Store.todo("p")!!.copy(list = me)); assertEquals(partner, Store.todo("p")!!.list)
        // My own list never goes out under their name, and theirs never replaces mine.
        Store.addTodo(item("m", list = me))
        Store.replacePartnerTodos(partner, listOf(item("m", list = me, title = "hijack")))
        assertEquals("t-m", Store.todo("m")!!.title); assertNull(Store.todo("p"))
    }

    @Test fun deletesStayDeletedAfterSyncBothWays() {
        Store.addTodo(item("s"))
        val copyOnTheirPhone = Store.todo("s")!!
        Store.deleteTodo("s")
        // Their next snapshot still has the item as it was: it must not come back.
        Store.mergeSharedTodos(listOf(copyOnTheirPhone))
        assertNull(Store.todo("s"))
        // Undo brings it back and beats the old tombstone everywhere.
        Store.restoreTodo(copyOnTheirPhone); assertNotNull(Store.todo("s"))
        // They delete it: gone here too.
        val cur = Store.todos.first { it.id == "s" }
        Store.mergeSharedTodos(listOf(cur.copy(deleted = true, updatedAt = cur.updatedAt + 1)))
        assertNull(Store.todo("s"))
    }

    @Test fun remindersForTickedOrDeletedItemsAreTakenDown() {
        val items = listOf(item("open", list = me), item("done", list = me, done = true), item("del", deleted = true))
        val posted = listOf("todo:open@1", "todo:done@2", "todo:del@3", "todo:gone@4", "todo:done@5", "junk", "")
        assertEquals(listOf("done", "del", "gone"), Todos.staleNotified(posted, items))
        assertTrue(Todos.staleNotified(emptyList(), items).isEmpty())
        // And no reminder is scheduled for them in the first place
        val now = T.at(8)
        val due = listOf(item("a", list = me, day = today, time = 10 * 60, done = true), item("b", day = today, time = 11 * 60, deleted = true))
        assertTrue(Todos.reminderTimes(due, me, now, zone).isEmpty())
    }

    @Test fun overTheCapTombstonesAndDoneItemsGoBeforeOpenOnes() {
        val now = T.at(12)
        val open = (1..Todos.MAX_ITEMS).map { item("o$it", upd = now - 10 * DAY + it) }
        val junk = (1..50).map { item("d$it", upd = now - it, deleted = it % 2 == 0, done = it % 2 == 1) }
        val kept = Todos.prune(open + junk, now)
        assertEquals(Todos.MAX_ITEMS, kept.size)
        assertTrue(kept.all { !it.deleted && !it.done })
    }

    @Test fun emptyListsDoNotCrashAnything() {
        val now = T.at(12)
        assertTrue(Todos.groups(emptyList(), today).isEmpty())
        assertNull(Todos.next(emptyList(), now, zone))
        assertNull(Todos.summary(emptyList(), now, false, zone))
        assertEquals(0, Todos.leftToday(emptyList(), today))
        assertTrue(Todos.reminderTimes(emptyList(), me, now, zone).isEmpty())
        assertTrue(Todos.mergeShared(emptyList(), emptyList(), now).isEmpty())
        assertTrue(Todos.groups(listOf(item("x", deleted = true)), today).isEmpty())
        Store.toggleTodo("nope"); assertNull(Store.deleteTodo("nope")); assertFalse(Store.editTodo("nope", "a", "", null, null))
        Store.mergeSharedTodos(emptyList()); Store.replacePartnerTodos(partner, emptyList())
        assertTrue(Store.todos.isEmpty())
    }
}
