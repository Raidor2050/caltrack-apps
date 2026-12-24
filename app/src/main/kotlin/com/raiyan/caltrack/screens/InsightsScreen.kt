package com.raiyan.caltrack.screens

import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import com.raiyan.caltrack.MainActivity
import com.raiyan.caltrack.engine.*
import com.raiyan.caltrack.ui.*
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/** Budget, money ↔ calories, trends and weight. */
object InsightsScreen {
    private var range = 1          // 0: 7 days, 1: 14, 2: 30
    private var scope = 0          // 0 household, 1..n person

    fun build(a: MainActivity): View {
        val p = a.pal
        val s = scaffold(a, "Insights", "Where the food money goes, and what it buys")
        val c = s.col
        val people = Store.people
        val scopeSeg = SegmentedControl(a, listOf("Both") + people.map { it.name }, scope)
        val rangeSeg = SegmentedControl(a, listOf("7 days", "14 days", "30 days"), range)
        c.add(scopeSeg, 14); c.add(rangeSeg, 8)
        val body = vcol(a)
        c.add(body)
        var animate = true
        fun render() { body.clear(); renderBody(a, body); if (animate) body.staggerIn(30); animate = false }
        scopeSeg.onSelect = { scope = it; animate = true; render() }
        rangeSeg.onSelect = { range = it; animate = true; render() }
        s.root.bindStore { render() }
        return s.root
    }

    private fun renderBody(a: MainActivity, body: LinearLayout) {
        val p = a.pal
        val people = Store.people
        val days = intArrayOf(7, 14, 30)[range]
        val today = Dates.today()
        val from = today - days + 1
        val pid = if (scope == 0) null else people.getOrNull(scope - 1)?.id
        val stats = Budget.dailyStats(pid, from, today)
        val labels = stats.map { LocalDate.ofEpochDay(it.epochDay).let { d -> if (days <= 7) d.dayOfWeek.name.take(1) else d.dayOfMonth.toString() } }

        // ---- Budget
        val bs = Budget.budgetStatus()
        val bc = Card(a)
        val row = hrow(a)
        val t1 = StatTile(a, "Spent this week", p.sun).apply { setValue(bs.spent.toFloat(), "", { money(it.toInt()) }) }
        val t2 = StatTile(a, "Projected", if (bs.onTrack) p.mint else p.coral).apply {
            setValue(bs.projected.toFloat(), "", { money(it.toInt()) }); setDelta(if (bs.onTrack) "within ${money(bs.weekly)}" else "${money(bs.projected - bs.weekly)} over", bs.onTrack)
        }
        row.addView(t1, lpWeight()); row.addView(t2, lpWeight())
        bc.addView(row)
        val bar = ProgressBarView(a, p.sun).apply { target = if (bs.weekly > 0) bs.projected / bs.weekly.toFloat() else null }
        bc.addView(bar, LinearLayout.LayoutParams(-1, dp(a, 10)).apply { topMargin = dp(a, 12) })
        bar.setProgress(if (bs.weekly > 0) bs.spent / bs.weekly.toFloat() else 0f)
        bc.addView(text(a, TextStyle.CAPTION, p.inkSoft, "Plan still to buy: ${money(maxOf(0, bs.projected - bs.spent))} · weekly budget ${money(bs.weekly)}"), lpMatch(8, a))
        val br = hrow(a).apply { setPadding(0, dp(a, 12), 0, 0) }
        val addE = PrimaryButton(a, "Add spend", IconKind.WALLET, p.sun)
        addE.onClick = { addExpense(a) }
        val setB = PrimaryButton(a, "Set budget", IconKind.EDIT, p.ink, tonal = true)
        setB.onClick = {
            PlanScreen.askAmount(a, Store.settings.weeklyFoodBudget) { v -> Store.settings.weeklyFoodBudget = v; Store.updateSettings(Store.settings) }
        }
        br.addView(addE, LinearLayout.LayoutParams(0, dp(a, 48), 1f).apply { marginEnd = dp(a, 8) })
        br.addView(setB, LinearLayout.LayoutParams(0, dp(a, 48), 1f))
        bc.addView(br)
        body.add(sectionTitle(a, "Food budget"))
        body.add(bc)

        val hasData = stats.any { it.kcal > 0 || it.spendBdt > 0 }
        if (!hasData) {
            val empty = Card.tinted(a, p.plum, 0.10f)
            empty.addView(text(a, TextStyle.BODY_STRONG, p.ink, "Charts fill in as you log meals and spending."))
            empty.addView(text(a, TextStyle.CAPTION, p.inkSoft, "Want a preview? Load sample data in Profiles → Data."), lpMatch(4, a))
            body.add(empty, 14)
        }

        // ---- Money vs calories
        body.add(sectionTitle(a, "Money vs calories"))
        val mc = Card(a)
        val mrow = hrow(a)
        val per100 = Budget.takaPer100Kcal(stats)
        val perTaka = Budget.kcalPerTaka(stats)
        mrow.addView(StatTile(a, "Taka per 100 kcal", p.sun).apply { setValue(per100, "", { Store.settings.currencySymbol + Fmt.one(it) }) }, lpWeight())
        mrow.addView(StatTile(a, "kcal per taka", p.coral).apply { setValue(perTaka, "", { Fmt.one(it) }) }, lpWeight())
        mc.addView(mrow)
        val spendDays = stats.filter { it.spendBdt > 0 && it.kcal > 0 }
        val sc = ScatterView(a).apply { xFormat = { money(it.toInt()) } }
        mc.addView(sc, LinearLayout.LayoutParams(-1, dp(a, 220)).apply { topMargin = dp(a, 12) })
        sc.setData(spendDays.map { it.spendBdt.toFloat() }, spendDays.map { it.kcal.toFloat() },
            spendDays.map { LocalDate.ofEpochDay(it.epochDay).format(DateTimeFormatter.ofPattern("d MMM")) }, "Spent per day", "kcal")
        val insight = when {
            spendDays.size < 4 -> "Each dot is a day. A few more days of spending and meals will show whether spending more means eating more."
            sc.r > 0.4f -> "On days you spend more, you eat noticeably more (r = ${Fmt.one(sc.r)}). Eating out is the usual cause."
            sc.r < -0.2f -> "Spending more hasn't meant more calories (r = ${Fmt.one(sc.r)})."
            else -> "Spending and calories aren't strongly linked so far (r = ${Fmt.one(sc.r)})."
        }
        mc.addView(text(a, TextStyle.CAPTION, p.inkSoft, insight), lpMatch(8, a))
        body.add(mc)

        // ---- Daily spend
        val sp = Card(a)
        sp.addView(text(a, TextStyle.BODY_STRONG, p.ink, "Daily food spend"))
        val bars = BarChartView(a).apply { valueFormat = { money(it.toInt()) } }
        sp.addView(bars, LinearLayout.LayoutParams(-1, dp(a, 190)).apply { topMargin = dp(a, 8) })
        bars.setData(listOf(stats.map { it.spendBdt.toFloat() }), labels, listOf(p.sun), goal = Store.settings.weeklyFoodBudget / 7f, highlight = stats.lastIndex)
        sp.addView(text(a, TextStyle.CAPTION, p.inkSoft, "Line = daily share of the weekly budget"), lpMatch(4, a))
        body.add(sp, 10)

        // ---- Calories trend
        body.add(sectionTitle(a, "Calories"))
        val cc = Card(a)
        val line = LineChartView(a)
        cc.addView(line, LinearLayout.LayoutParams(-1, dp(a, 210)))
        if (pid == null) {
            val series = people.map { pr -> Budget.dailyStats(pr.id, from, today).map { it.kcal.toFloat() } }
            line.seriesNames = people.map { it.name }
            line.setData(series, labels, people.map { a.personColor(it) })
            cc.addView(text(a, TextStyle.CAPTION, p.inkSoft, people.joinToString(" · ") { "${it.name}: target ${Nutrition.targetKcal(it)} kcal" }), lpMatch(6, a))
        } else {
            val pr = Store.person(pid)
            val target = Nutrition.targetKcal(pr).toFloat()
            line.seriesNames = listOf("Eaten", "Target")
            line.setData(listOf(stats.map { it.kcal.toFloat() }, stats.map { target }), labels, listOf(p.coral, withAlpha(p.inkSoft, 0.6f)))
            val logged = stats.filter { it.kcal > 0 }
            if (logged.isNotEmpty()) {
                val avg = logged.sumOf { it.kcal } / logged.size
                cc.addView(text(a, TextStyle.CAPTION, p.inkSoft, "Average on logged days: $avg kcal (${if (avg <= target) "under" else "over"} target by ${kotlin.math.abs(avg - target.toInt())})"), lpMatch(6, a))
            }
        }
        body.add(cc)

        // ---- Macros today + water
        if (pid != null) {
            val pr = Store.person(pid)
            val t = Store.totalsFor(pid, today)
            val dc = Card(a)
            val drow = hrow(a)
            val donut = DonutView(a)
            drow.addView(donut, LinearLayout.LayoutParams(dp(a, 120), dp(a, 120)))
            donut.setData(listOf(t.protein * 4, t.carbs * 4, t.fat * 9), listOf(p.mint, p.sun, p.plum))
            donut.setCenter("${t.kcal}", "kcal today")
            val leg = vcol(a).apply { setPadding(dp(a, 16), 0, 0, 0) }
            val m = Nutrition.macros(pr)
            listOf(Triple("Protein", "${Fmt.int(t.protein)} / ${m.proteinG} g", p.mint), Triple("Carbs", "${Fmt.int(t.carbs)} / ${m.carbsG} g", p.sun),
                Triple("Fat", "${Fmt.int(t.fat)} / ${m.fatG} g", p.plum), Triple("Fibre", "${Fmt.int(t.fiber)} / ${m.fiberG} g", p.teal)).forEach { (l, v, col) ->
                val r = hrow(a).apply { setPadding(0, dp(a, 3), 0, dp(a, 3)) }
                r.addView(View(a).apply { background = pillBg(col, dpf(a, 4f)) }, LinearLayout.LayoutParams(dp(a, 8), dp(a, 8)))
                r.addView(text(a, TextStyle.BODY, p.ink, l), lpWeight().apply { marginStart = dp(a, 8) })
                r.addView(text(a, TextStyle.NUMBER_SM, p.inkSoft, v))
                leg.addView(r)
            }
            drow.addView(leg, lpWeight())
            dc.addView(drow)
            body.add(sectionTitle(a, "Today's macros"))
            body.add(dc)
        }

        val wc = Card(a)
        wc.addView(text(a, TextStyle.BODY_STRONG, p.ink, "Water"))
        val wb = BarChartView(a).apply { valueFormat = { Fmt.one(it / 1000f) + " L" } }
        wc.addView(wb, LinearLayout.LayoutParams(-1, dp(a, 160)).apply { topMargin = dp(a, 8) })
        val goal = if (pid != null) Nutrition.waterGoalMl(Store.person(pid)).toFloat() else people.sumOf { Nutrition.waterGoalMl(it) }.toFloat()
        wb.setData(listOf(stats.map { it.waterMl.toFloat() }), labels, listOf(p.sky), goal = goal, highlight = stats.lastIndex)
        body.add(wc, 14)

        // ---- Weight
        if (pid != null) weightCard(a, body, Store.person(pid))

        // ---- Cheapest protein
        body.add(sectionTitle(a, "Best protein for the money"))
        val pc = Card(a, padDp = 12f)
        val who = pid?.let { Store.person(it) }
        Budget.cheapestProtein(6, who).forEach { v ->
            pc.addView(listRow(a, v.food.emoji, v.food.name, "${v.food.portion} · ${Fmt.one(v.food.protein)} g protein for ${money(v.food.priceBdt)}", p.mint,
                badge(a, "${Store.settings.currencySymbol}${Fmt.one(v.takaPer10gProtein)}/10 g", darken(p.mint, 0.2f))))
        }
        body.add(pc)

        // ---- Recent spending
        val recent = Store.expenses.sortedByDescending { it.timeMillis }.take(6)
        if (recent.isNotEmpty()) {
            body.add(sectionTitle(a, "Recent spending"))
            val ec = Card(a, padDp = 12f)
            recent.forEach { e ->
                val del = IconButton(a, IconKind.TRASH, "Delete ${e.label}", p.inkSoft, sizeDp = 38f)
                del.onClick = { Store.removeExpense(e.id) }
                val emoji = when (e.category) { "groceries" -> "🛒"; "eating_out" -> "🍽️"; "snacks" -> "🍿"; else -> "💸" }
                ec.addView(listRow(a, emoji, "${e.label} · ${money(e.amountBdt)}",
                    LocalDate.ofEpochDay(Dates.epochDay(e.timeMillis)).format(DateTimeFormatter.ofPattern("EEE d MMM")), p.sun, del))
            }
            body.add(ec)
        }
    }

    private fun weightCard(a: MainActivity, body: LinearLayout, pr: Person) {
        val p = a.pal
        body.add(sectionTitle(a, "${pr.name}'s weight"))
        val c = Card(a)
        val ws = Store.weightsFor(pr.id).takeLast(30)
        val bmi = Nutrition.bmi(pr)
        val top = hrow(a)
        top.addView(StatTile(a, "Now", a.personColor(pr)).apply { setValue(pr.weightKg, " kg", { Fmt.one(it) }) }, lpWeight())
        top.addView(StatTile(a, "BMI (Asian cut-offs)", p.plum).apply { setValue(bmi, "", { Fmt.one(it) }); setDelta(Nutrition.bmiLabel(bmi), bmi < 23f) }, lpWeight())
        c.addView(top)
        if (ws.size >= 2) {
            val l = LineChartView(a).apply { valueFormat = { Fmt.one(it) + " kg" } }
            c.addView(l, LinearLayout.LayoutParams(-1, dp(a, 160)).apply { topMargin = dp(a, 10) })
            l.setData(listOf(ws.map { it.kg }), ws.map { LocalDate.ofEpochDay(Dates.epochDay(it.timeMillis)).dayOfMonth.toString() }, listOf(a.personColor(pr)))
        }
        Nutrition.weeksToGoal(pr)?.let { w ->
            c.addView(text(a, TextStyle.CAPTION, p.inkSoft, "At about 0.5 kg a week, ${Fmt.one(pr.goalWeightKg)} kg is roughly ${Math.round(w)} weeks away."), lpMatch(8, a))
        }
        Store.adaptiveFor(pr)?.let { ad ->
            val box = Card.tinted(a, p.mint, 0.12f)
            box.addView(text(a, TextStyle.BODY, p.ink, ad.message))
            val use = PrimaryButton(a, "Use ${ad.kcal} kcal", IconKind.CHECK, p.mint, tonal = true)
            if (pr.id != com.raiyan.caltrack.Flavor.ME) use.visibility = View.GONE
            use.onClick = { pr.kcalTargetOverride = ad.kcal; Store.updatePerson(pr); Snack.show(a, "Target set to ${ad.kcal} kcal", "🎯") }
            box.addView(use, LinearLayout.LayoutParams(-1, dp(a, 44)).apply { topMargin = dp(a, 8) })
            c.addView(box, lpMatch(10, a))
        }
        val log = PrimaryButton(a, "Log today's weight", IconKind.SCALE, a.personColor(pr), tonal = true)
        log.onClick = {
            val col = vcol(a); var h: Sheet.Handle? = null
            val f = field(a, "kg", Fmt.one(pr.weightKg), number = true, decimal = true)
            col.add(text(a, TextStyle.CAPTION, p.inkSoft, "Weigh at the same time each day, ideally in the morning. Weekly averages matter more than any single day."))
            col.add(f, 8)
            val ok = PrimaryButton(a, "Save", IconKind.CHECK, a.personColor(pr))
            ok.onClick = {
                val kg = f.floatOr(-1f)
                if (kg < 25f || kg > 300f) f.shake() else {
                    Store.addWeight(WeightEntry(personId = pr.id, timeMillis = System.currentTimeMillis(), kg = kg))
                    pr.weightKg = kg; Store.updatePerson(pr); h?.dismiss()
                }
            }
            col.add(ok, 12); (ok.layoutParams as LinearLayout.LayoutParams).height = dp(a, 52)
            h = Sheet.show(a, col, "${pr.name}'s weight")
        }
        if (pr.id == com.raiyan.caltrack.Flavor.ME) c.addView(log, LinearLayout.LayoutParams(-1, dp(a, 46)).apply { topMargin = dp(a, 12) })
        body.add(c)
    }

    fun addExpense(a: MainActivity) {
        val p = a.pal
        val col = vcol(a); var h: Sheet.Handle? = null
        val cats = listOf("groceries" to "🛒 Groceries", "eating_out" to "🍽️ Eating out", "snacks" to "🍿 Snacks", "other" to "💸 Other")
        var cat = 0
        col.add(SegmentedControl(a, cats.map { it.second.substringBefore(' ') }, 0).apply { onSelect = { cat = it } })
        val amt = field(a, "Amount (${Store.settings.currencySymbol})", number = true)
        val label = field(a, "What for (optional)")
        col.add(amt, 12); col.add(label, 8)
        val ok = PrimaryButton(a, "Save", IconKind.CHECK, p.sun)
        ok.onClick = {
            val v = amt.intOr(-1)
            if (v <= 0) amt.shake() else {
                Store.addExpense(Expense(id = com.raiyan.caltrack.Flavor.ME + ":" + newId(), timeMillis = System.currentTimeMillis(), amountBdt = v,
                    label = label.text.toString().trim().ifEmpty { cats[cat].second.substringAfter(' ') }, category = cats[cat].first))
                h?.dismiss(); Snack.show(a, "Saved ${money(v)}", "💸")
            }
        }
        col.add(ok, 14); (ok.layoutParams as LinearLayout.LayoutParams).height = dp(a, 52)
        h = Sheet.show(a, col, "Add food spending")
    }
}
