package com.raiyan.caltrack.screens

import android.view.View
import android.widget.LinearLayout
import com.raiyan.caltrack.Flavor
import com.raiyan.caltrack.MainActivity
import com.raiyan.caltrack.engine.*
import com.raiyan.caltrack.ui.*

/** Goals for each person and shared ones, with progress. Each phone edits its own person's goals; the partner's come by sync. */
object GoalsScreen {
    private val celebrated = HashSet<String>()

    /** One goal: emoji, title, progress bar, where it stands. */
    fun row(a: MainActivity, g: Goal): View {
        val p = a.pal
        val pr = Goals.progress(g)
        val accent = if (pr.done) p.mint else if (g.personId == "both") p.sun else a.personColor(Store.person(g.personId))
        val col = vcol(a).apply { setPadding(0, dp(a, 6), 0, dp(a, 6)) }
        val top = hrow(a)
        top.addView(text(a, TextStyle.BODY_STRONG, p.ink, "${g.kind.emoji}  ${Goals.title(g)}").apply { maxLines = 2 }, lpWeight())
        top.addView(text(a, TextStyle.NUMBER_SM, if (pr.done) darken(p.mint, 0.2f) else p.inkSoft, if (pr.done) "Done ✓" else pr.headline))
        col.addView(top)
        val bar = ProgressBarView(a, accent)
        col.addView(bar, LinearLayout.LayoutParams(-1, dp(a, 8)).apply { topMargin = dp(a, 6) })
        bar.setProgress(pr.fraction)
        if (pr.detail.isNotEmpty()) col.addView(text(a, TextStyle.CAPTION, p.inkSoft, pr.detail), lpMatch(4, a))
        return col
    }

    fun build(a: MainActivity): View {
        val p = a.pal
        val s = scaffold(a, "Goals", "Small, specific goals you can hit each week", back = true)
        val body = vcol(a)
        s.col.add(body)
        s.root.bindStore { body.clear(); guard("goals") { render(a, body) } }
        return s.root
    }

    private fun render(a: MainActivity, body: LinearLayout) {
        val p = a.pal
        val me = Store.person(Flavor.ME); val partner = Store.person(Flavor.PARTNER)
        fun section(title: String, goals: List<Goal>, editable: Boolean, empty: String) {
            body.add(sectionTitle(a, title))
            val card = Card(a, padDp = 14f)
            if (goals.isEmpty()) card.addView(text(a, TextStyle.BODY, p.inkSoft, empty))
            goals.forEach { g -> guard("goal row") {
                val r = hrow(a)
                r.addView(row(a, g), lpWeight())
                if (editable && g.id.startsWith(Flavor.ME + ":")) r.addView(IconButton(a, IconKind.TRASH, "Delete goal", p.inkSoft, sizeDp = 38f).apply { onClick = { Store.removeGoal(g.id) } })
                card.addView(r)
                val pr = Goals.progress(g)
                if (pr.done && editable && celebrated.add(g.id + Dates.today())) card.post { if (card.isAttachedToWindow) { ConfettiView.burstFrom(a, card); card.hapticSuccess() } }
            } }
            body.add(card)
        }
        section("${me.name}'s goals", Goals.forPerson(me.id), true, "None yet. Pick one below.")
        section("${partner.name}'s goals", Goals.forPerson(partner.id), false,
            if ((guard("last sync") { Sync.lastReceived(a) } ?: 0L) > 0L) "${partner.name} hasn't set any yet. They set them in their own app." else "Waiting for ${partner.name}'s app to sync.")
        section("Shared", Goals.shared(), true, "A shared goal both of you can see, like staying within the food budget.")

        body.add(sectionTitle(a, "Add a goal"))
        val card = Card(a)
        val kinds = GoalKind.values().toList()
        var kind = GoalKind.WORKOUTS
        val flow = ChipFlow(a, multi = false, accent = p.mint)
        flow.setItems(kinds.map { "${it.emoji} ${it.title}" }, setOf(kinds.indexOf(kind)))
        val target = field(a, "Target", "", number = true, decimal = true)
        val unit = text(a, TextStyle.CAPTION, p.inkSoft)
        fun sync() {
            unit.text = when (kind) {
                GoalKind.WEIGHT -> "Target weight in kg. A safe pace is about 0.5 kg a week."
                GoalKind.BUDGET -> "Uses the weekly food budget from Profiles. Shared by both of you."
                else -> "How many ${kind.unit}"
            }
            target.visibility = if (kind == GoalKind.BUDGET) View.GONE else View.VISIBLE
            target.setText(if (kind == GoalKind.WEIGHT) Fmt.one(me.goalWeightKg) else kind.defaultTarget.toInt().toString())
        }
        flow.onChange = { sel -> kind = kinds[sel.firstOrNull() ?: 0]; sync() }
        card.addView(flow)
        card.addView(target, lpMatch(10, a)); card.addView(unit, lpMatch(4, a))
        val add = PrimaryButton(a, "Add goal", IconKind.PLUS, p.mint)
        add.onClick = {
            val t = if (kind == GoalKind.BUDGET) 1f else target.floatOr(-1f)
            val ok = when (kind) { GoalKind.WEIGHT -> t in 30f..250f; GoalKind.STREAK -> t in 1f..365f; GoalKind.WORKOUTS -> t in 1f..21f; GoalKind.BUDGET -> true; else -> t in 1f..7f }
            if (!ok) target.shake() else {
                val start = if (kind == GoalKind.WEIGHT) (Store.weightsFor(me.id).lastOrNull()?.kg ?: me.weightKg) else 0f
                Store.addGoal(Goal(personId = if (kind == GoalKind.BUDGET) "both" else me.id, kind = kind, target = t, startValue = start))
                if (kind == GoalKind.WEIGHT) { me.goalWeightKg = t; Store.updatePerson(me) }
                Snack.show(a, "Goal added", kind.emoji)
            }
        }
        card.addView(add, LinearLayout.LayoutParams(-1, dp(a, 52)).apply { topMargin = dp(a, 12) })
        sync()
        body.add(card)
    }
}
