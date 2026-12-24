package com.raiyan.caltrack.screens

import android.graphics.Paint
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.LinearLayout
import android.widget.TextView
import com.raiyan.caltrack.Flavor
import com.raiyan.caltrack.MainActivity
import com.raiyan.caltrack.engine.*
import com.raiyan.caltrack.ui.*
import java.time.LocalDate

/**
 * To-do lists: "Mine" (this phone's person), the partner's (read-only, synced from their phone) and "Together", the
 * shared day plan both phones edit. Quick add at the top; tap to tick, swipe to delete (Undo), long-press to edit.
 */
object TodoScreen {
    const val MINE = 0; const val PARTNER = 1; const val TOGETHER = 2

    private fun listFor(seg: Int) = when (seg) { PARTNER -> Flavor.PARTNER; TOGETHER -> Todos.SHARED; else -> Flavor.ME }

    fun build(a: MainActivity, segment: Int = MINE): View {
        val p = a.pal
        val partner = guard("partner") { Store.person(Flavor.PARTNER).name } ?: "Partner"
        val s = scaffold(a, "To-do", "Plan your days, together", back = true)
        var seg = segment.coerceIn(MINE, TOGETHER)
        val segs = SegmentedControl(a, listOf("Mine", "$partner's", "Together"), seg)
        s.col.addView(segs, LinearLayout.LayoutParams(-1, dp(a, 40)).apply { topMargin = dp(a, 14) })

        // ---- quick add ----
        val addCard = Card(a, padDp = 14f)
        val input = field(a, "Add a to-do…").apply { imeOptions = EditorInfo.IME_ACTION_DONE }
        addCard.addView(input)
        val today = Dates.today()
        var day: Long? = null
        var timeOn = false
        var minutes = ((Dates.minuteOfDay(System.currentTimeMillis()) / 30 + 2) * 30).coerceAtMost(23 * 60 + 30)
        val dayChips = ChipFlow(a, multi = false, accent = p.coral)
        val dayLabels = arrayListOf("No day", "Today", "Tomorrow", "Pick a day…")
        dayChips.setItems(dayLabels, setOf(0))
        addCard.addView(dayChips, lpMatch(8, a))
        val timeChip = Chip(a, "⏰ At a time", p.sky)
        val timeRow = hrow(a)
        timeRow.addView(timeChip)
        addCard.addView(timeRow, lpMatch(4, a))
        val stepper = stepper(a, "Time", minutes, 0..(23 * 60 + 45), step = 15, wrap = true, format = { Dates.clock(it, Store.settings.use24h) }) { minutes = it }
        addCard.addView(stepper)
        fun syncAddUi() {
            timeRow.visibility = if (day != null) View.VISIBLE else View.GONE
            stepper.visibility = if (day != null && timeOn) View.VISIBLE else View.GONE
            timeChip.setChecked(timeOn)
        }
        timeChip.pressable(0.92f) { timeOn = !timeOn; syncAddUi() }
        dayChips.onChange = { sel ->
            when (sel.firstOrNull() ?: 0) {
                0 -> day = null
                1 -> day = today
                2 -> day = today + 1
                else -> guard("date picker") {
                    val d0 = LocalDate.ofEpochDay(day ?: today)
                    android.app.DatePickerDialog(a, { _, y, m, dd ->
                        day = LocalDate.of(y, m + 1, dd).toEpochDay()
                        dayLabels[3] = "📅 " + Todos.whenLabel(TodoItem(list = Todos.SHARED, title = "x", epochDay = day), today, false)
                        dayChips.setItems(dayLabels, setOf(when (day) { today -> 1; today + 1 -> 2; else -> 3 }))
                        syncAddUi()
                    }, d0.year, d0.monthValue - 1, d0.dayOfMonth).apply {
                        datePicker.minDate = Dates.startMillis(today)
                        setOnCancelListener { dayChips.setSelected(setOf(when (day) { null -> 0; today -> 1; today + 1 -> 2; else -> 3 })) }
                    }.show()
                }
            }
            syncAddUi()
        }
        syncAddUi()
        fun submit() = guard("add todo") {
            val title = input.text.toString().trim()
            if (title.isEmpty()) { input.shake(); return@guard }
            Store.addTodo(TodoItem(list = listFor(seg), title = title, epochDay = day, timeMinutes = if (day != null && timeOn) minutes else null, by = Flavor.ME))
            input.setText(""); input.jelly(0.5f); input.hapticTap()
        }
        input.setOnEditorActionListener { _, action, ev ->
            if (action == EditorInfo.IME_ACTION_DONE || (ev != null && ev.keyCode == KeyEvent.KEYCODE_ENTER && ev.action == KeyEvent.ACTION_DOWN)) { submit(); true } else false
        }
        val addBtn = PrimaryButton(a, "Add", IconKind.PLUS, p.coral)
        addBtn.onClick = { submit() }
        addCard.addView(addBtn, LinearLayout.LayoutParams(-1, dp(a, 48)).apply { topMargin = dp(a, 10) })
        s.col.add(addCard, 14)
        val readOnly = text(a, TextStyle.CAPTION, p.inkSoft, "Synced from $partner's phone. Only $partner can change this list.")
        s.col.add(readOnly, 14)

        val body = vcol(a)
        s.col.add(body)
        fun applySeg() {
            addCard.visibility = if (seg == PARTNER) View.GONE else View.VISIBLE
            readOnly.visibility = if (seg == PARTNER) View.VISIBLE else View.GONE
            input.hint = if (seg == TOGETHER) "Add to our day plan…" else "Add a to-do…"
        }
        applySeg()
        val force = s.root.bindStore { body.clear(); guard("todo list") { render(a, body, listFor(seg), seg != PARTNER, partner) } }
        segs.onSelect = { i -> seg = i; applySeg(); force() }
        return s.root
    }

    private fun render(a: MainActivity, body: LinearLayout, list: String, editable: Boolean, partner: String) {
        val p = a.pal
        val now = System.currentTimeMillis(); val today = Dates.today(); val use24h = Store.settings.use24h
        val items = Todos.visible(Store.todos, list)
        val next = Todos.next(items, now)
        val accent = when (list) { Todos.SHARED -> p.rose; Flavor.ME -> p.coral; else -> p.teal }
        val groups = Todos.groups(items, today)
        if (groups.isEmpty()) {
            body.add(text(a, TextStyle.BODY, p.inkSoft, when {
                list == Todos.SHARED -> "Nothing planned together yet. Add errands, dates or chores for both of you; $partner sees them too."
                !editable -> "$partner's list is empty. They add to it in their own app."
                else -> "Nothing here yet. Type above and press Enter."
            }).apply { gravity = Gravity.CENTER; setPadding(dp(a, 16), dp(a, 28), dp(a, 16), 0) })
            return
        }
        for (g in groups) {
            val open = g.items.count { !it.done }
            body.add(sectionTitle(a, g.label + if (open > 0 && g.items.size > open) "  ·  $open left" else ""))
            val card = Card(a, padDp = 6f)
            for (t in g.items) guard("todo row") { card.addView(row(a, t, t.id == next?.id, editable, accent, today, use24h)) }
            body.add(card)
        }
    }

    private fun row(a: MainActivity, t: TodoItem, isNext: Boolean, editable: Boolean, accent: Int, today: Long, use24h: Boolean): View {
        val p = a.pal
        val r = hrow(a).apply {
            setPadding(dp(a, 10), dp(a, 10), dp(a, 10), dp(a, 10)); minimumHeight = dp(a, 56)
            background = pillBg(if (isNext) withAlpha(accent, 0.14f) else p.surface, dpf(a, 16f))
        }
        val box = TextView(a).apply {
            text = if (t.done) "✓" else ""; gravity = Gravity.CENTER; textSize = 15f
            setTextColor(onColor(accent))
            background = if (t.done) pillBg(accent, dpf(a, 13f)) else android.graphics.drawable.GradientDrawable().apply {
                cornerRadius = dpf(a, 13f); setStroke(dp(a, 2), if (editable) accent else p.line) }
            contentDescription = if (t.done) "Done" else "Not done"
        }
        r.addView(box, LinearLayout.LayoutParams(dp(a, 26), dp(a, 26)))
        val col = vcol(a).apply { setPadding(dp(a, 12), 0, dp(a, 4), 0) }
        val title = text(a, TextStyle.BODY_STRONG, if (t.done) p.inkSoft else p.ink, t.title).apply {
            maxLines = 3; if (t.done) paintFlags = paintFlags or Paint.STRIKE_THRU_TEXT_FLAG }
        col.addView(title)
        val who = { id: String? -> id?.let { guard("name") { Store.person(it).name } ?: it } }
        val cap = listOfNotNull(
            Todos.whenLabel(t, today, use24h).ifEmpty { null },
            t.note.takeIf { it.isNotBlank() },
            if (t.done && t.list == Todos.SHARED && t.doneBy != null) "done by ${if (t.doneBy == Flavor.ME) "you" else who(t.doneBy)}" else null,
            if (!t.done && t.list == Todos.SHARED && t.by.isNotEmpty() && t.by != Flavor.ME) "added by ${who(t.by)}" else null
        ).joinToString(" · ")
        if (cap.isNotEmpty()) col.addView(text(a, TextStyle.CAPTION, p.inkSoft, cap).apply { maxLines = 3 })
        r.addView(col, lpWeight())
        if (isNext) r.addView(badge(a, "Next", darken(accent, 0.1f)))
        if (!editable) return r.apply { contentDescription = t.title + (if (t.done) ", done" else "") + if (cap.isNotEmpty()) ", $cap" else "" }

        r.pressable(0.97f) {
            val wasDone = t.done
            Store.toggleTodo(t.id)
            if (!wasDone) CheckBurst.play(a, box, accent, 56f) else r.hapticTap()
        }
        r.setOnLongClickListener { guard("edit todo") { edit(a, t) }; true }
        val swipe = SwipeRow(a, r) {
            val old = Store.deleteTodo(t.id)
            if (old != null) Snack.show(a, "Deleted “${old.title.take(40)}”", "🗑️", "Undo") { Store.restoreTodo(old) }
        }
        swipe.collapseOnDelete = false
        swipe.radiusDp = 16f
        return swipe
    }

    /** Long-press: change the title, note, day and time. */
    private fun edit(a: MainActivity, t: TodoItem) {
        val p = a.pal
        val col = vcol(a)
        val title = field(a, "To-do", t.title)
        val note = field(a, "Note (optional)", t.note).apply { isSingleLine = false; maxLines = 4 }
        col.add(title); col.add(note, 10)
        val today = Dates.today()
        var day = t.epochDay
        var time = t.timeMinutes
        val dayChips = ChipFlow(a, multi = false, accent = p.coral)
        val sel = when (day) { null -> 0; today -> 1; today + 1 -> 2; else -> 3 }
        val labels = listOf("No day", "Today", "Tomorrow") + if (sel == 3) listOf(Todos.whenLabel(t.copy(timeMinutes = null), today, false)) else emptyList()
        dayChips.setItems(labels, setOf(sel))
        dayChips.onChange = { s -> day = when (s.firstOrNull() ?: 0) { 0 -> null; 1 -> today; 2 -> today + 1; else -> t.epochDay } }
        col.add(dayChips, 10)
        val timeToggle = toggleRow(a, "At a time", null, time != null) { on -> time = if (on) (time ?: 18 * 60) else null }
        col.add(timeToggle, 4)
        col.add(stepper(a, "Time", t.timeMinutes ?: 18 * 60, 0..(23 * 60 + 45), step = 15, wrap = true, format = { Dates.clock(it, Store.settings.use24h) }) { time = it })
        val save = PrimaryButton(a, "Save", IconKind.CHECK, p.coral)
        col.addView(save, LinearLayout.LayoutParams(-1, dp(a, 52)).apply { topMargin = dp(a, 14) })
        val h = Sheet.show(a, col, "Edit to-do")
        save.onClick = {
            val newTitle = title.text.toString().trim()
            if (newTitle.isEmpty()) title.shake() else {
                Store.updateTodo(t.copy(title = newTitle.take(Todos.MAX_TITLE), note = note.text.toString().trim().take(Todos.MAX_NOTE),
                    epochDay = day, timeMinutes = if (day != null) time else null))
                h.dismiss()
            }
        }
    }

    /** The small card on Today: "Next: Groceries at 6:00 PM · 3 left today"; tap opens the lists. */
    fun card(a: MainActivity): View {
        val p = a.pal
        val r = hrow(a).apply { setPadding(dp(a, 14), dp(a, 12), dp(a, 14), dp(a, 12)); background = pillBg(withAlpha(p.coral, 0.10f), dpf(a, 20f)) }
        r.addView(emojiBubble(a, "📝", p.coral, 40))
        val txt = vcol(a).apply { setPadding(dp(a, 12), 0, 0, 0) }
        val t1 = text(a, TextStyle.BODY_STRONG, p.ink).apply { maxLines = 2 }
        val t2 = text(a, TextStyle.CAPTION, p.inkSoft).apply { maxLines = 2 }
        txt.addView(t1); txt.addView(t2)
        r.addView(txt, lpWeight())
        r.addView(IconView(a, IconKind.CHEVRON_RIGHT, p.inkSoft), LinearLayout.LayoutParams(dp(a, 20), dp(a, 20)))
        var openSeg = MINE
        r.pressable(0.98f) { a.openTodo(openSeg, r) }
        r.bindStore {
            val now = System.currentTimeMillis(); val use24h = Store.settings.use24h
            val mine = Todos.visible(Store.todos, Flavor.ME); val ours = Todos.visible(Store.todos, Todos.SHARED)
            val all = mine + ours
            val line = Todos.summary(all, now, use24h)
            val next = Todos.next(all, now)
            openSeg = if (next?.list == Todos.SHARED) TOGETHER else MINE
            val partner = guard("partner") { Store.person(Flavor.PARTNER).name } ?: "your partner"
            val theirs = Todos.leftToday(Todos.visible(Store.todos, Flavor.PARTNER), Dates.today())
            t1.text = line ?: "Plan your day"
            t2.text = when {
                line == null -> "Your to-dos, $partner's and a shared day plan"
                next?.list == Todos.SHARED -> "On your day plan together" + if (theirs > 0) " · $partner has $theirs today" else ""
                theirs > 0 -> "$partner has $theirs left today"
                else -> "Mine · $partner's · Together"
            }
        }
        return r
    }
}
