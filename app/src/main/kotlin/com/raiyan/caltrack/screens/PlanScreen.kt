package com.raiyan.caltrack.screens

import android.graphics.Paint
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import com.raiyan.caltrack.MainActivity
import com.raiyan.caltrack.data.*
import com.raiyan.caltrack.engine.*
import com.raiyan.caltrack.ui.*
import java.time.LocalDate
import java.time.format.TextStyle as JTextStyle
import java.util.Locale
import kotlin.math.roundToInt

/** The week's shared meal plan and the grocery list built from it. */
object PlanScreen {
    private var mode = 0           // 0 plan, 1 groceries
    private var planning = false
    private var day = Dates.today()
    /** Re-renders the visible plan without touching the Store (day picks are UI state). */
    private var rerender: (() -> Unit)? = null
    /** What's typed in "Add an item", kept when the list re-renders (a tick, or a sync arriving mid-typing). */
    private var groceryDraft = ""

    fun build(a: MainActivity): View {
        val p = a.pal
        val s = scaffold(a, "Plan", "Meals for both of you, sized to each goal")
        val c = s.col
        val seg = SegmentedControl(a, listOf("🍽️ Meal plan", "🛒 Groceries"), mode)
        c.add(seg, 14)
        val body = vcol(a)
        c.add(body, 6)
        var animate = true
        fun render() { body.clear(); if (mode == 0) renderPlan(a, body) else renderGroceries(a, body); if (animate) body.staggerIn(35); animate = false }
        seg.onSelect = { mode = it; animate = true; render() }
        rerender = { if (s.root.isAttachedToWindow) render() }
        s.root.bindStore { render() }
        return s.root
    }

    // ---------------- plan ----------------
    private fun renderPlan(a: MainActivity, body: LinearLayout) {
        val p = a.pal
        val today = Dates.today()
        val start = Dates.weekStart(today, Store.settings.weekStartsOn)
        val week = Store.planWeek(start)
        val people = Store.people

        // Budget strip
        val cost = Budget.planCost(week, people)
        val budget = Store.settings.weeklyFoodBudget
        val bc = Card(a)
        val top = hrow(a)
        val tcol = vcol(a)
        tcol.addView(text(a, TextStyle.LABEL, p.inkSoft, "THIS WEEK'S PLAN COSTS"))
        tcol.addView(text(a, TextStyle.NUMBER_L, p.ink, if (week.isEmpty()) "—" else money(cost)))
        top.addView(tcol, lpWeight())
        top.addView(text(a, TextStyle.CAPTION, p.inkSoft, "of ${money(budget)} budget"))
        bc.addView(top)
        val bar = ProgressBarView(a, if (cost <= budget) p.mint else p.coral)
        bc.addView(bar, LinearLayout.LayoutParams(-1, dp(a, 10)).apply { topMargin = dp(a, 10) })
        bar.setProgress(if (budget > 0) cost / budget.toFloat() else 0f)
        val gen = PrimaryButton(a, if (week.isEmpty()) "Plan our week" else "Re-plan the week", IconKind.SPARKLE, p.coral)
        gen.onClick = {
            if (!planning) {
                planning = true
                gen.setLoading(true)
                // Planning a week scores every recipe for 28 slots: off the main thread, on copies of the profiles.
                val snap = people.map { it.copy() }
                val seed = System.currentTimeMillis() / 1000
                Bg.run(null, { Planner.generateWeek(start, snap, budget, seed = seed) }) { slots ->
                    planning = false
                    if (gen.isAttachedToWindow) gen.setLoading(false)
                    Store.batch { Store.setPlan(slots, start, 7); Store.rebuildGroceries(start, 7) }
                    Snack.show(a, "Week planned · groceries updated", "🗓️")
                }
            }
        }
        bc.addView(gen, LinearLayout.LayoutParams(-1, dp(a, 52)).apply { topMargin = dp(a, 12) })
        if (people.any { it.avoidTags.isEmpty() && it.dislikes.isEmpty() && it.likes.isEmpty() && it.diet == "any" }) {
            val hint = text(a, TextStyle.CAPTION, p.coral, "Add each person's restrictions, likes and dislikes in Profiles so the plan fits you both →")
            hint.pressable(0.98f) { a.openProfiles() }
            bc.addView(hint, lpMatch(10, a))
        }
        body.add(bc, 8)

        // Day strip
        val strip = hrow(a)
        for (i in 0 until 7) {
            val d = start + i
            val ld = LocalDate.ofEpochDay(d)
            val sel = d == day
            val pill = vcol(a).apply {
                gravity = Gravity.CENTER
                background = pillBg(if (sel) p.ink else p.surface, dpf(a, 18f))
                setPadding(0, dp(a, 8), 0, dp(a, 8))
            }
            pill.addView(text(a, TextStyle.LABEL, if (sel) p.bg else p.inkSoft, ld.dayOfWeek.getDisplayName(JTextStyle.SHORT, Locale.getDefault()).uppercase()).apply { gravity = Gravity.CENTER })
            pill.addView(text(a, TextStyle.NUMBER, if (sel) p.bg else p.ink, ld.dayOfMonth.toString()).apply { gravity = Gravity.CENTER })
            if (d == today) pill.addView(View(a).apply { background = pillBg(p.coral, dpf(a, 3f)) }, LinearLayout.LayoutParams(dp(a, 6), dp(a, 6)).apply { gravity = Gravity.CENTER_HORIZONTAL; topMargin = dp(a, 3) })
            pill.pressable { day = d; rerender?.invoke() }
            strip.addView(pill, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = if (i < 6) dp(a, 6) else 0 })
        }
        body.add(strip, 14)
        if (day !in start until start + 7) day = today

        val slots = Store.planFor(day)
        if (slots.isEmpty()) {
            val empty = Card.tinted(a, p.mint, 0.10f)
            empty.addView(text(a, TextStyle.BODY_STRONG, p.ink, "Nothing planned for this day yet."))
            empty.addView(text(a, TextStyle.CAPTION, p.inkSoft, "Tap \"Plan our week\" and I'll pick meals you can both eat, within budget."), lpMatch(4, a))
            body.add(empty, 12)
            return
        }
        val fasters = people.filter { Fasting.enabled(it) }
        MealType.values().forEach { m ->
            val ms = slots.filter { it.meal == m }
            // People who fast through this meal get a calm placeholder instead of an empty slot.
            val skipping = fasters.filter { pr -> m !in Fasting.meals(pr) && ms.none { pr.id in it.personIds } }
            if (ms.isEmpty() && skipping.isEmpty()) return@forEach
            body.add(text(a, TextStyle.LABEL, p.inkSoft, "${m.emoji} ${m.label.uppercase()}"), 16)
            ms.forEach { slot -> guard("slot") { body.add(slotCard(a, slot), 6) } }
            skipping.forEach { pr ->
                val w = Fasting.window(pr)
                val cap = if (w == null) "" else "Eating window opens at ${Dates.clock(w.startHour * 60, Store.settings.use24h)}. Water, black tea and coffee are fine."
                val ph = Card.tinted(a, p.plum, 0.08f).apply { setPadding(dp(a, 14), dp(a, 12), dp(a, 14), dp(a, 12)) }
                ph.addView(listRow(a, "⏳", "${pr.name} is fasting", cap, p.plum))
                body.add(ph, 6)
            }
        }
    }

    private fun slotCard(a: MainActivity, slot: PlanSlot): View {
        val p = a.pal
        val r = RecipeDb.byId(slot.recipeId) ?: return View(a)
        val chips = hrow(a)
        if (slot.cookOff) chips.addView(badge(a, "🍳 Cook-off", darken(p.sun, 0.35f)), lpWrap(a).apply { marginEnd = dp(a, 6) })
        if (slot.cheatMeal) chips.addView(badge(a, "🍕 Cheat meal", darken(p.coral, 0.25f)), lpWrap(a).apply { marginEnd = dp(a, 6) })
        if ("core" in r.tags) chips.addView(badge(a, "🏡 Our staple", darken(p.rose, 0.1f)))
        val people = Store.people
        val card = Card(a, padDp = 14f)
        val row = hrow(a)
        row.addView(emojiBubble(a, r.emoji, p.mint, 52))
        val t = vcol(a).apply { setPadding(dp(a, 12), 0, dp(a, 6), 0) }
        t.addView(text(a, TextStyle.BODY_STRONG, if (slot.cooked) p.inkSoft else p.ink, r.name).apply { if (slot.cooked) paintFlags = paintFlags or Paint.STRIKE_THRU_TEXT_FLAG })
        val whoTxt = if (slot.shared) "Shared" else people.filter { it.id in slot.personIds }.joinToString { it.name }
        t.addView(text(a, TextStyle.CAPTION, p.inkSoft, "$whoTxt · ${r.kcal} kcal/serving · ${r.minutes} min · ${money(Planner.slotCost(slot, people))}"))
        t.addView(text(a, TextStyle.CAPTION, p.inkSoft, Planner.servingsLabel(slot, people)))
        row.addView(t, lpWeight())
        val swap = IconButton(a, IconKind.SWAP, "Swap ${r.name}", p.ink, p.surfaceAlt, 42f)
        swap.onClick = {
            swap.animate().rotationBy(180f).setDuration(320).start()
            val n = Planner.swap(slot, people, Store.plan, Store.settings.weeklyFoodBudget)
            if (n == null) { swap.shake(); Snack.show(a, "No other dish fits everyone here", "🤷") }
            else Store.batch { Store.updateSlot(n); Store.rebuildGroceries(Dates.weekStart(Dates.today(), Store.settings.weekStartsOn)) }
        }
        row.addView(swap)
        if (chips.childCount > 0) card.addView(chips, lpMatch(0, a).apply { bottomMargin = dp(a, 8) })
        card.addView(row)
        card.pressable(0.98f) { showRecipe(a, r, slot) }
        return card
    }

    fun showRecipe(a: MainActivity, r: Recipe, slot: PlanSlot?) {
        val p = a.pal
        val col = vcol(a)
        var h: Sheet.Handle? = null
        val people = Store.people
        val stats = hrow(a)
        listOf("${r.kcal}" to "kcal", "${Fmt.int(r.protein)} g" to "protein", "${Fmt.int(r.fiber)} g" to "fibre", "${r.minutes}′" to "time").forEach { (v, l) ->
            val box = vcol(a).apply { gravity = Gravity.CENTER }
            box.addView(text(a, TextStyle.NUMBER, p.ink, v).apply { gravity = Gravity.CENTER })
            box.addView(text(a, TextStyle.CAPTION, p.inkSoft, l).apply { gravity = Gravity.CENTER })
            stats.addView(box, lpWeight())
        }
        col.add(text(a, TextStyle.CAPTION, p.inkSoft, "Per serving. Recipe makes ${r.serves}."))
        col.add(stats, 10)
        if (slot != null) col.add(text(a, TextStyle.BODY_STRONG, p.mint, Planner.servingsLabel(slot, people)), 12)
        val group = if (slot != null) people.filter { it.id in slot.personIds } else people
        val unfit = group.filter { !Planner.fits(r, it) }
        if (unfit.isNotEmpty()) col.add(text(a, TextStyle.CAPTION, p.coral, "Doesn't fit ${unfit.joinToString { it.name }}'s restrictions."), 8)
        val swaps = Diet.swapsForGroup(r, group)
        if (swaps.isNotEmpty()) {
            val box = Card.tinted(a, p.mint, 0.12f)
            box.addView(text(a, TextStyle.BODY_STRONG, p.ink, "Lactose-free swaps"))
            swaps.forEach { (from, to) -> box.addView(text(a, TextStyle.BODY, p.inkSoft, "$from → $to"), lpMatch(2, a)) }
            col.add(box, 12)
        }
        group.filter { Diet.hasIbs(it) }.forEach { pr ->
            val gut = Diet.gutSwapsFor(r, pr); val c = Diet.cautions(r, pr)
            if (gut.isNotEmpty() || c.isNotEmpty()) {
                val box = Card.tinted(a, p.sun, 0.14f)
                box.addView(text(a, TextStyle.BODY_STRONG, p.ink, "Gentler for ${pr.name}'s gut"))
                gut.forEach { (from, to) -> box.addView(text(a, TextStyle.BODY, p.inkSoft, "$from → $to"), lpMatch(2, a)) }
                if (gut.isEmpty()) box.addView(text(a, TextStyle.BODY, p.inkSoft, "Watch: " + c.joinToString()), lpMatch(2, a))
                box.addView(text(a, TextStyle.CAPTION, p.inkSoft, "General low-FODMAP guidance, not medical advice. Follow their doctor or dietitian."), lpMatch(6, a))
                col.add(box, 10)
            }
        }
        col.add(sectionTitle(a, "Ingredients for ${r.serves}"))
        (if (swaps.isNotEmpty()) Swaps.applyLactose(r.ingredients) else r.ingredients).forEach { ing ->
            val row = hrow(a).apply { setPadding(0, dp(a, 4), 0, dp(a, 4)) }
            row.addView(text(a, TextStyle.BODY, p.ink, ing.name), lpWeight())
            row.addView(text(a, TextStyle.NUMBER_SM, p.inkSoft, "${Fmt.one(ing.qty).removeSuffix(".0")} ${ing.unit} · ${money(ing.priceBdt)}"))
            col.add(row)
        }
        col.add(sectionTitle(a, "Steps"))
        r.steps.forEachIndexed { i, st ->
            val row = hrow(a, Gravity.TOP).apply { setPadding(0, dp(a, 5), 0, dp(a, 5)) }
            row.addView(text(a, TextStyle.NUMBER, p.coral, "${i + 1}"), LinearLayout.LayoutParams(dp(a, 26), -2))
            row.addView(text(a, TextStyle.BODY, p.ink, st), lpWeight())
            col.add(row)
        }
        val ate = PrimaryButton(a, "We ate this", IconKind.CHECK, p.mint)
        ate.onClick = {
            val meal = slot?.meal ?: Planner.defaultMeal(r)
            logRecipe(a, r, meal, setOf(com.raiyan.caltrack.Flavor.ME))
            if (slot != null) { slot.cooked = true; Store.updateSlot(slot) }
            h?.dismiss()
        }
        col.add(ate, 18)
        (ate.layoutParams as LinearLayout.LayoutParams).height = dp(a, 54)
        h = Sheet.show(a, col, "${r.emoji}  ${r.name}")
    }

    /** Log a planned recipe for each person at their own serving size. */
    fun logRecipe(a: MainActivity, r: Recipe, meal: MealType, personIds: Set<String>) {
        val now = System.currentTimeMillis()
        val time = if (Estimate.mealAt(now) == meal) now else Dates.at(Dates.today(), meal.hour)
        var total = 0
        personIds.filter { it == com.raiyan.caltrack.Flavor.ME }.ifEmpty { listOf(com.raiyan.caltrack.Flavor.ME) }.forEach { pid ->
            val pr = Store.person(pid)
            val sv = Planner.servingsFor(pr, r, meal)
            val k = (r.kcal * sv).roundToInt(); total = k
            Store.addLog(LogEntry(personId = pid, timeMillis = time, meal = meal, foodId = null, name = r.name, emoji = r.emoji,
                grams = 0, kcal = k, kcalLow = (k * 0.85f).roundToInt(), kcalHigh = (k * 1.15f).roundToInt(),
                protein = r.protein * sv, carbs = r.carbs * sv, fat = r.fat * sv, fiber = r.fiber * sv,
                priceBdt = 0, source = "plan", bought = false))
        }
        Snack.show(a, "${r.name} logged", r.emoji)
        TodayScreen.celebrate(a)
    }

    // ---------------- groceries ----------------
    private fun renderGroceries(a: MainActivity, body: LinearLayout) {
        val p = a.pal
        val items = Store.groceries
        val head = Card(a)
        val hr = hrow(a)
        val hc = vcol(a)
        hc.addView(text(a, TextStyle.LABEL, p.inkSoft, "LEFT TO BUY"))
        hc.addView(text(a, TextStyle.NUMBER_L, p.ink, money(Groceries.remainingCost(items))))
        hr.addView(hc, lpWeight())
        hr.addView(text(a, TextStyle.CAPTION, p.inkSoft, "${items.count { it.checked }}/${items.size} in basket"))
        head.addView(hr)
        val btns = hrow(a).apply { setPadding(0, dp(a, 12), 0, 0) }
        val rebuild = PrimaryButton(a, "From plan", IconKind.PLAN, p.ink, tonal = true)
        rebuild.onClick = { Store.rebuildGroceries(Dates.weekStart(Dates.today(), Store.settings.weekStartsOn)); Snack.show(a, "List rebuilt from the plan", "🛒") }
        val bought = PrimaryButton(a, "Bought ticked", IconKind.WALLET, p.sun)
        bought.onClick = {
            val ticked = items.filter { it.checked }
            if (ticked.isEmpty()) { bought.shake(); Snack.show(a, "Tick what's in your basket first", "🧺") }
            else askAmount(a, ticked.sumOf { it.priceBdt }) { amt ->
                Store.addExpense(Expense(id = com.raiyan.caltrack.Flavor.ME + ":" + newId(), timeMillis = System.currentTimeMillis(), amountBdt = amt, label = "Groceries (${ticked.size} items)", category = "groceries"))
                Store.clearCheckedGroceries()
                Snack.show(a, "Saved ${money(amt)} to the budget", "💸")
            }
        }
        btns.addView(rebuild, LinearLayout.LayoutParams(0, dp(a, 48), 1f).apply { marginEnd = dp(a, 8) })
        btns.addView(bought, LinearLayout.LayoutParams(0, dp(a, 48), 1f))
        head.addView(btns)
        body.add(head, 8)

        val addRow = hrow(a).apply { setPadding(0, dp(a, 12), 0, 0) }
        val nameF = field(a, "Add an item (e.g. lemons)", groceryDraft)
        nameF.setSelection(nameF.text.length)
        nameF.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(t: CharSequence?, st: Int, c: Int, af: Int) {}
            override fun onTextChanged(t: CharSequence?, st: Int, b: Int, c: Int) {}
            override fun afterTextChanged(e: android.text.Editable?) { groceryDraft = e?.toString() ?: "" }
        })
        val addB = IconButton(a, IconKind.PLUS, "Add item", p.bg, p.ink)
        addB.onClick = {
            val n = nameF.text.toString().trim()
            if (n.isEmpty()) nameF.shake() else { groceryDraft = ""; nameF.setText(""); Store.addGrocery(GroceryItem(n.take(80), 1f, "pc", "Other", 0)) }
        }
        addRow.gap(8); addRow.addView(addB)
        body.add(addRow)

        if (items.isEmpty()) {
            body.add(text(a, TextStyle.BODY, p.inkSoft, "Your list is empty. Plan the week and I'll build it, grouped by aisle."), 16)
            return
        }
        items.groupBy { it.aisle }.forEach { (aisle, list) ->
            body.add(text(a, TextStyle.LABEL, p.inkSoft, aisle.uppercase()), 18)
            val card = Card(a, padDp = 6f)
            list.forEach { g ->
                val row = hrow(a).apply { setPadding(dp(a, 10), dp(a, 4), dp(a, 10), dp(a, 4)); minimumHeight = dp(a, 52) }
                val box = IconView(a, if (g.checked) IconKind.CHECK else IconKind.PLUS, if (g.checked) p.mint else p.line)
                box.background = pillBg(if (g.checked) withAlpha(p.mint, 0.16f) else p.surfaceAlt, dpf(a, 10f))
                row.addView(box, LinearLayout.LayoutParams(dp(a, 30), dp(a, 30)))
                val name = text(a, TextStyle.BODY, if (g.checked) p.inkSoft else p.ink, g.name)
                if (g.checked) name.paintFlags = name.paintFlags or Paint.STRIKE_THRU_TEXT_FLAG
                row.addView(name, lpWeight().apply { marginStart = dp(a, 12) })
                row.addView(text(a, TextStyle.NUMBER_SM, p.inkSoft, Groceries.qtyLabel(g) + if (g.priceBdt > 0) " · ${money(g.priceBdt)}" else ""))
                row.pressable(0.98f) { box.jelly(); Store.toggleGrocery(g.key) }
                row.setOnLongClickListener { guard("edit grocery") { editGrocery(a, g) }; true }
                // Swipe to remove (Undo), as on the to-do lists.
                val swipe = SwipeRow(a, row) {
                    val old = Store.removeGrocery(g.key)
                    if (old != null) Snack.show(a, "Removed “${old.name.take(40)}”", "🗑️", "Undo") { Store.restoreGrocery(old) }
                }
                swipe.collapseOnDelete = false
                swipe.radiusDp = 10f
                card.addView(swipe)
            }
            body.add(card, 6)
        }
    }

    /** Long-press on a grocery line: change its name or amount. */
    private fun editGrocery(a: MainActivity, g: GroceryItem) {
        val col = vcol(a)
        val name = field(a, "Item", g.name)
        val qty = field(a, "Amount (${g.unit})", Groceries.qtyLabel(g.copy(unit = "")).trim(), number = true, decimal = true)
        col.add(name); col.add(qty, 10)
        val save = PrimaryButton(a, "Save", IconKind.CHECK, a.pal.mint)
        col.addView(save, LinearLayout.LayoutParams(-1, dp(a, 52)).apply { topMargin = dp(a, 14) })
        val h = Sheet.show(a, col, "Edit item")
        save.onClick = {
            val n = name.text.toString().trim()
            val q = qty.text.toString().trim().replace(',', '.').toFloatOrNull()
            when {
                n.isEmpty() -> name.shake()
                q == null || q <= 0f || q.isNaN() || q.isInfinite() -> qty.shake()
                else -> { Store.editGrocery(g.key, n, q); h.dismiss() }
            }
        }
    }

    fun askAmount(a: MainActivity, suggested: Int, done: (Int) -> Unit) {
        val col = vcol(a); var h: Sheet.Handle? = null
        val f = field(a, "Amount paid", if (suggested > 0) suggested.toString() else "", number = true)
        col.add(text(a, TextStyle.CAPTION, a.pal.inkSoft, if (suggested > 0) "Estimated ${money(suggested)}. Change it to what you actually paid." else "What did you pay?"))
        col.add(f, 8)
        val ok = PrimaryButton(a, "Save", IconKind.CHECK, a.pal.sun)
        ok.onClick = { val v = f.intOr(-1); if (v < 0) f.shake() else { done(v); h?.dismiss() } }
        col.add(ok, 14); (ok.layoutParams as LinearLayout.LayoutParams).height = dp(a, 52)
        h = Sheet.show(a, col, "Add to budget")
    }
}
