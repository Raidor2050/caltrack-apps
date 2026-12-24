package com.raiyan.caltrack.screens

import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import com.raiyan.caltrack.MainActivity
import com.raiyan.caltrack.engine.*
import com.raiyan.caltrack.ui.*

/** Both people's profiles (body, goal, diet, likes/dislikes), household settings, AI key and data. */
object ProfileScreen {
    private val avoidOptions = listOf("beef", "mutton", "chicken", "fish", "seafood", "pork", "egg", "dairy", "gluten", "nuts", "soy", "spicy", "fried")
    private val diets = listOf("any", "vegetarian", "vegan", "pescatarian")
    private val activities = listOf(1.2f to "Sitting", 1.375f to "Light", 1.55f to "Moderate", 1.725f to "Active")

    fun build(a: MainActivity): View {
        val p = a.pal
        val partnerName = guard("partner name") { Store.person(com.raiyan.caltrack.Flavor.PARTNER).name } ?: "your partner"
        val s = scaffold(a, "Profiles & settings", "Kept on this phone and synced with $partnerName", back = true)
        val c = s.col
        guard("sync card") { syncCard(a, c) }
        Store.people.toList().sortedBy { if (it.id == com.raiyan.caltrack.Flavor.ME) 0 else 1 }.forEach { pr ->
            guard("person card") { personCard(a, c, pr) }
            if (pr.id == com.raiyan.caltrack.Flavor.ME) guard("reminders card") { remindersCard(a, c) }
        }
        householdCard(a, c)
        aiCard(a, c)
        updateCard(a, c)
        dataCard(a, c)
        aboutCard(a, c)
        return s.root
    }

    private fun EditText.onChanged(fn: (String) -> Unit) = addTextChangedListener(object : TextWatcher {
        override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, a: Int) {}
        override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) {}
        override fun afterTextChanged(e: Editable?) { fn(e.toString()) }
    })

    private fun words(s: String): Set<String> = s.split(',', ';', '\n').map { it.trim().lowercase() }.filter { it.isNotEmpty() }.toSet()

    fun personCard(a: MainActivity, c: LinearLayout, pr: Person) {
        val p = a.pal
        val accent = a.personColor(pr)
        c.add(sectionTitle(a, pr.name))
        val card = Card(a)
        if (pr.id != com.raiyan.caltrack.Flavor.ME)
            card.addView(text(a, TextStyle.CAPTION, p.coral, "${pr.name} edits this in their own app. Changes here are replaced at the next sync."), lpMatch(0, a))
        val derived = text(a, TextStyle.BODY, p.ink)
        fun save() {
            Store.updatePerson(pr)
            val bmi = Nutrition.bmi(pr)
            derived.text = "Daily target ${Nutrition.targetKcal(pr)} kcal · protein ${Nutrition.proteinTargetG(pr)} g · water ${Fmt.one(Nutrition.waterGoalMl(pr) / 1000f)} L\n" +
                "BMI ${Fmt.one(bmi)} (${Nutrition.bmiLabel(bmi)}, Asian cut-offs)" +
                (Nutrition.weeksToGoal(pr)?.let { " · goal in ~${Math.round(it)} weeks" } ?: "")
        }

        val name = field(a, "Name", pr.name).apply { onChanged { pr.name = it.trim().ifEmpty { pr.name }; Store.updatePerson(pr) } }
        card.addView(labelled(a, "Name", name))

        val sexes = listOf("female", "male", "unspecified")
        card.addView(labelled(a, "Sex (for the calorie formula)", SegmentedControl(a, listOf("Female", "Male", "Skip"), sexes.indexOf(pr.sex).let { if (it < 0) 2 else it }).apply {
            onSelect = { pr.sex = sexes[it]; save() } }))

        val grid = hrow(a)
        val age = field(a, "Age", pr.ageYears.toString(), number = true).apply { onChanged { pr.ageYears = intOr(pr.ageYears).coerceIn(12, 100); save() } }
        val ht = field(a, "cm", Fmt.int(pr.heightCm), number = true).apply { onChanged { pr.heightCm = floatOr(pr.heightCm).coerceIn(120f, 230f); save() } }
        grid.addView(labelled(a, "Age", age), lpWeight().apply { marginEnd = dp(a, 8) })
        grid.addView(labelled(a, "Height cm", ht), lpWeight())
        card.addView(grid)
        val grid2 = hrow(a)
        val wt = field(a, "kg", Fmt.one(pr.weightKg), number = true, decimal = true).apply { onChanged { pr.weightKg = floatOr(pr.weightKg).coerceIn(30f, 250f); save() } }
        val goal = field(a, "kg", Fmt.one(pr.goalWeightKg), number = true, decimal = true).apply { onChanged { pr.goalWeightKg = floatOr(pr.goalWeightKg).coerceIn(30f, 250f); save() } }
        grid2.addView(labelled(a, "Weight kg", wt), lpWeight().apply { marginEnd = dp(a, 8) })
        grid2.addView(labelled(a, "Goal kg", goal), lpWeight())
        card.addView(grid2)

        val actIdx = activities.indexOfFirst { kotlin.math.abs(it.first - pr.activity) < 0.05f }.let { if (it < 0) 1 else it }
        card.addView(labelled(a, "Day-to-day activity", SegmentedControl(a, activities.map { it.second }, actIdx).apply { onSelect = { pr.activity = activities[it].first; save() } }))
        card.addView(labelled(a, "Exercise level", SegmentedControl(a, listOf("Easy", "Medium", "Hard"), (pr.fitnessLevel - 1).coerceIn(0, 2)).apply { onSelect = { pr.fitnessLevel = it + 1; save() } }))

        card.addView(labelled(a, "Diet", SegmentedControl(a, listOf("Any", "Veg", "Vegan", "Pesc."), diets.indexOf(pr.diet).coerceAtLeast(0)).apply { onSelect = { pr.diet = diets[it]; save() } }))
        val avoid = ChipFlow(a, multi = true, accent = p.coral)
        avoid.setItems(avoidOptions.map { "No $it" }, avoidOptions.indices.filter { avoidOptions[it] in pr.avoidTags }.toSet())
        avoid.onChange = { sel -> pr.avoidTags = sel.map { avoidOptions[it] }.toSet(); save() }
        card.addView(labelled(a, "Never plan (allergies, religion, choice)", avoid))
        val conds = listOf(Person.IBS to "IBS: gentler, low-FODMAP picks", Person.LACTOSE to "Lactose intolerant: lactose-free swaps")
        val condFlow = ChipFlow(a, multi = true, accent = p.mint)
        condFlow.setItems(conds.map { it.second }, conds.indices.filter { conds[it].first in pr.conditions }.toSet())
        condFlow.onChange = { sel -> pr.conditions = sel.map { conds[it].first }.toSet(); save() }
        card.addView(labelled(a, "Gut and digestion", condFlow))
        if (pr.conditions.contains(Person.IBS))
            card.addView(text(a, TextStyle.CAPTION, p.inkSoft, "IBS picks follow general low-FODMAP guidance, not medical advice. Your doctor or dietitian knows best."), lpMatch(4, a))

        val likes = field(a, "e.g. hilsa, dal, mango, spicy", pr.likes.joinToString(", ")).apply { isSingleLine = false; onChanged { pr.likes = words(it); save() } }
        val dislikes = field(a, "e.g. bitter gourd, mushroom", pr.dislikes.joinToString(", ")).apply { isSingleLine = false; onChanged { pr.dislikes = words(it); save() } }
        card.addView(labelled(a, "Likes (comma separated)", likes))
        card.addView(labelled(a, "Dislikes (never planned)", dislikes))

        val over = field(a, "Leave empty for automatic", pr.kcalTargetOverride?.toString() ?: "", number = true).apply {
            onChanged { pr.kcalTargetOverride = it.trim().toIntOrNull()?.takeIf { v -> v in 900..5000 }; save() } }
        card.addView(labelled(a, "Calorie target override", over))

        if (pr.id == com.raiyan.caltrack.Flavor.ME) fastingAndCheat(a, card, pr, accent) { save() }
        else if (pr.fastEnabled || pr.cheatDays.isNotEmpty()) {
            val bits = listOfNotNull(
                Fasting.window(pr)?.let { "Eats ${Dates.clock(it.startHour * 60, Store.settings.use24h)}–${Dates.clock(it.endHour * 60, Store.settings.use24h)}" },
                pr.cheatDays.sorted().takeIf { it.isNotEmpty() }?.joinToString(prefix = "Cheat days: ") { Cheat.dayName(it).take(3) })
            card.addView(text(a, TextStyle.CAPTION, p.inkSoft, bits.joinToString(" · ")), lpMatch(10, a))
        }

        val dbox = Card.tinted(a, accent, 0.12f)
        dbox.addView(derived)
        dbox.addView(text(a, TextStyle.CAPTION, p.inkSoft, "Mifflin-St Jeor estimate with a gentle ~500 kcal deficit when losing. It never goes below 1,200 kcal (women) or 1,500 kcal (men); talk to a doctor before going lower."), lpMatch(6, a))
        card.addView(dbox, lpMatch(14, a))
        save()
        c.add(card)
    }

    private val dayShort = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")

    private fun hourLabel(h: Int): String = Dates.clock(((h % 24) + 24) % 24 * 60, Store.settings.use24h)

    /** Own card only: intermittent fasting window and cheat days. */
    private fun fastingAndCheat(a: MainActivity, card: LinearLayout, pr: Person, accent: Int, save: () -> Unit) {
        val p = a.pal
        card.addView(text(a, TextStyle.LABEL, p.inkSoft, "FASTING & CHEAT DAYS"), lpMatch(18, a))
        val box = vcol(a)
        val preview = text(a, TextStyle.BODY_STRONG, p.ink)
        val meals = text(a, TextStyle.CAPTION, p.inkSoft)
        fun refresh() {
            val w = Fasting.window(pr)
            preview.text = if (w == null) "" else "⏳  " + Fasting.status(pr).ifEmpty { "Eating window set" }
            meals.text = if (w == null) "" else "${w.hours} h eating window · ${24 - w.hours} h fast · meals: " +
                Fasting.meals(pr).joinToString { it.label.lowercase() } + "\nGeneral guidance, not medical advice. Check with your doctor if you have a health condition."
        }
        card.addView(toggleRow(a, "Intermittent fasting", "Plan and remind meals only inside an eating window", pr.fastEnabled, accent) { on ->
            pr.fastEnabled = on; save(); refresh()
            box.visibility = if (on) View.VISIBLE else View.GONE
            if (on) box.popIn()
        })
        val hours = hrow(a)
        hours.addView(stepper(a, "Window opens", pr.eatStartHour, 0..23, wrap = true, format = { hourLabel(it) }) { pr.eatStartHour = it; save(); refresh(); preview.jelly(0.4f) },
            lpWeight().apply { marginEnd = dp(a, 8) })
        hours.addView(stepper(a, "Window closes", pr.eatEndHour, 0..23, wrap = true, format = { hourLabel(it) }) { pr.eatEndHour = it; save(); refresh(); preview.jelly(0.4f) }, lpWeight())
        box.addView(hours)
        val pv = Card.tinted(a, accent, 0.12f).apply { setPadding(dp(a, 14), dp(a, 12), dp(a, 14), dp(a, 12)) }
        pv.addView(preview); pv.addView(meals, lpMatch(4, a))
        box.addView(pv, lpMatch(10, a))
        box.visibility = if (pr.fastEnabled) View.VISIBLE else View.GONE
        card.addView(box)
        refresh()

        val chips = ChipFlow(a, multi = true, accent = p.sun)
        chips.setItems(dayShort, pr.cheatDays.filter { it in 1..7 }.map { it - 1 }.toSet())
        val cheatCap = text(a, TextStyle.CAPTION, p.inkSoft)
        fun cheatText() {
            val partner = Store.partnerOf(pr.id)
            val shared = pr.cheatDays.filter { d -> partner != null && d in partner.cheatDays }.sorted()
            cheatCap.text = when {
                pr.cheatDays.isEmpty() -> "Pick a day to relax. Calorie and protein goals skip it."
                shared.isNotEmpty() -> "🍳 Shared with ${partner?.name}: ${shared.joinToString { Cheat.dayName(it) }}. That's a cook-off day!"
                else -> "Calorie and protein goals skip these days. Pick the same day as ${partner?.name ?: "your partner"} for a cook-off."
            }
        }
        chips.onChange = { sel -> pr.cheatDays = sel.map { it + 1 }.filter { it in 1..7 }.toSet(); save(); cheatText() }
        card.addView(labelled(a, "Cheat days 🎉", chips))
        card.addView(cheatCap, lpMatch(4, a))
        cheatText()
    }

    /** Reminders for this phone's person: meals, water, move, quiet hours, partner nudges. */
    private fun remindersCard(a: MainActivity, c: LinearLayout) {
        val p = a.pal
        val partner = Store.person(com.raiyan.caltrack.Flavor.PARTNER)
        val pr = guard("reminder prefs") { Reminders.prefs(a) } ?: ReminderPrefs()
        fun save() { guard("save reminders") { Reminders.save(a, pr) } }
        c.add(sectionTitle(a, "Reminders 🔔"))
        val card = Card(a)
        if (guard("permission") { Reminders.needsPermission(a) } == true) {
            val warn = Card.tinted(a, p.coral, 0.12f).apply { setPadding(dp(a, 14), dp(a, 12), dp(a, 14), dp(a, 12)) }
            warn.addView(text(a, TextStyle.BODY_STRONG, p.ink, "Turn on notifications to get these"))
            if (hasNotificationRequest(a)) {
                val b = PrimaryButton(a, "Turn on notifications", IconKind.CHECK, p.coral, tonal = true)
                b.onClick = { requestNotifications(a) }
                warn.addView(b, LinearLayout.LayoutParams(-1, dp(a, 44)).apply { topMargin = dp(a, 8) })
            } else warn.addView(text(a, TextStyle.CAPTION, p.inkSoft, "Android settings → Apps → CalTrack → Notifications"), lpMatch(4, a))
            card.addView(warn, lpMatch(0, a).apply { bottomMargin = dp(a, 8) })
        }
        val detail = vcol(a)
        card.addView(toggleRow(a, "Gentle reminders", "Little nudges from Pip to eat, sip and move", pr.enabled, p.coral) { on ->
            pr.enabled = on; save()
            detail.animate().alpha(if (on) 1f else 0.4f).setDuration(220).start()
        })
        card.addView(divider(a))
        detail.addView(toggleRow(a, "🍽️  Meals", "At meal times (inside your eating window when fasting)", pr.meals) { pr.meals = it; save() })
        val interval = listOf(60 to "1 h", 90 to "1.5 h", 120 to "2 h", 180 to "3 h")
        val waterChips = ChipFlow(a, multi = false, accent = p.sky)
        val near = interval.indices.minByOrNull { kotlin.math.abs(interval[it].first - pr.waterEveryMin) } ?: 2
        waterChips.setItems(interval.map { "every ${it.second}" }, setOf(near))
        waterChips.onChange = { sel -> sel.firstOrNull()?.let { pr.waterEveryMin = interval[it].first; save() } }
        waterChips.visibility = if (pr.water) View.VISIBLE else View.GONE
        detail.addView(toggleRow(a, "💧  Water", "Sip reminders through the day", pr.water, p.sky) { on ->
            pr.water = on; save(); waterChips.visibility = if (on) View.VISIBLE else View.GONE; if (on) waterChips.popIn()
        })
        detail.addView(waterChips, lpMatch(2, a))
        val moveStep = stepper(a, "Move reminder at", pr.moveHour, 0..23, wrap = true, format = { hourLabel(it) }) { pr.moveHour = it; save() }
        moveStep.visibility = if (pr.move) View.VISIBLE else View.GONE
        detail.addView(toggleRow(a, "🏃  Move", "A daily nudge to stretch or work out", pr.move, p.plum) { on ->
            pr.move = on; save(); moveStep.visibility = if (on) View.VISIBLE else View.GONE; if (on) moveStep.popIn()
        })
        detail.addView(moveStep)
        val quiet = hrow(a)
        quiet.addView(stepper(a, "Quiet from", pr.quietStart, 0..23, wrap = true, format = { hourLabel(it) }) { pr.quietStart = it; save() }, lpWeight().apply { marginEnd = dp(a, 8) })
        quiet.addView(stepper(a, "Until", pr.quietEnd, 0..23, wrap = true, format = { hourLabel(it) }) { pr.quietEnd = it; save() }, lpWeight())
        detail.addView(quiet, lpMatch(4, a))
        detail.addView(text(a, TextStyle.CAPTION, p.inkSoft, "🌙 No reminders during quiet hours."), lpMatch(4, a))
        detail.addView(divider(a).apply { (layoutParams as LinearLayout.LayoutParams).topMargin = dp(a, 10) })
        detail.addView(toggleRow(a, "💌  Notifications from ${partner.name}", "When ${partner.name} sends you a nudge or a little love", pr.partnerNudges, p.rose) { pr.partnerNudges = it; save() })
        val test = PrimaryButton(a, "Send a test", IconKind.SPARKLE, p.coral, tonal = true)
        test.onClick = {
            guard("test reminder") { Reminders.test(a) }
            test.jelly(); Snack.show(a, "Test reminder sent", "🔔")
        }
        detail.addView(test, LinearLayout.LayoutParams(-1, dp(a, 46)).apply { topMargin = dp(a, 10) })
        detail.alpha = if (pr.enabled) 1f else 0.4f
        card.addView(detail)
        c.add(card)
    }

    private fun hasNotificationRequest(a: MainActivity): Boolean =
        runCatching { a.javaClass.getMethod("requestNotifications") }.isSuccess

    private fun requestNotifications(a: MainActivity) {
        runCatching { a.javaClass.getMethod("requestNotifications").invoke(a) }
    }

    fun syncCard(a: MainActivity, c: LinearLayout) {
        val p = a.pal
        val partner = Store.person(com.raiyan.caltrack.Flavor.PARTNER)
        c.add(sectionTitle(a, "Sync with ${partner.name}"))
        val card = Card.tinted(a, a.personColor(partner), 0.10f)
        c.add(card)
        var showPrivate = false
        fun render() {
            card.clear()
            val priv = guard("sync mode") { Sync.mode(a) } == "private"
            val last = guard("last sync") { Sync.lastReceived(a) } ?: 0L
            val head = hrow(a)
            head.addView(text(a, TextStyle.TITLE, p.ink, if (last > 0L) "💞" else "📡"))
            head.gap(10)
            head.addView(text(a, TextStyle.BODY_STRONG, p.ink,
                if (priv) "Syncing with ${partner.name} using your private code" else "Syncing automatically with ${partner.name}"), lpWeight())
            card.addView(head)
            val st = (if (last == 0L) "Waiting for ${partner.name}'s app to sync."
                else "Last synced " + TodayScreen.ago(System.currentTimeMillis() - last) + ".") +
                Sync.status.let { if (it.isNotEmpty()) " $it" else "" }
            card.addView(text(a, TextStyle.CAPTION, p.inkSoft, st), lpMatch(6, a))
            card.addView(text(a, TextStyle.CAPTION, p.inkSoft, "Meals, water, workouts, weight, goals, the meal plan and the grocery list are shared, encrypted. Meal photos stay on each phone."), lpMatch(4, a))
            val now = PrimaryButton(a, "Sync now", IconKind.SWAP, a.personColor(partner))
            now.onClick = { now.setLoading(true); Sync.syncNow(a) { msg -> now.setLoading(false); Snack.show(a, msg, "🔗"); render() } }
            card.addView(now, LinearLayout.LayoutParams(-1, dp(a, 48)).apply { topMargin = dp(a, 12) })

            if (priv) {
                val code = Sync.code(a)
                if (code != null) {
                    card.addView(text(a, TextStyle.LABEL, p.inkSoft, "PRIVATE CODE"), lpMatch(14, a))
                    card.addView(text(a, TextStyle.NUMBER, p.ink, code).apply { setTextIsSelectable(true) }, lpMatch(4, a))
                    val share = text(a, TextStyle.BODY_STRONG, p.coral, "Send the code to ${partner.name}").apply { setPadding(0, dp(a, 10), 0, dp(a, 4)) }
                    share.pressable {
                        val i = android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain")
                            .putExtra(android.content.Intent.EXTRA_TEXT, "My CalTrack private code: $code\nOpen CalTrack → Profiles → Sync → Use a private code, and type it in.")
                        a.startActivity(android.content.Intent.createChooser(i, "Send the private code"))
                    }
                    card.addView(share)
                }
                val back = PrimaryButton(a, "Back to automatic", IconKind.SPARKLE, p.ink, tonal = true)
                back.onClick = { guard("unpair") { Sync.unpair(a) }; Snack.show(a, "Back to automatic sync", "💞"); showPrivate = false; render() }
                card.addView(back, LinearLayout.LayoutParams(-1, dp(a, 46)).apply { topMargin = dp(a, 10) })
                return
            }
            val toggle = text(a, TextStyle.BODY_STRONG, p.inkSoft, (if (showPrivate) "▾ " else "▸ ") + "Use a private code instead").apply { setPadding(0, dp(a, 14), 0, dp(a, 4)) }
            toggle.pressable(0.98f) { showPrivate = !showPrivate; render() }
            card.addView(toggle)
            if (!showPrivate) return
            val box = vcol(a)
            box.addView(text(a, TextStyle.CAPTION, p.inkSoft, "Optional. A private code that only you two know encrypts what's shared. One of you creates it and sends it to the other."))
            val make = PrimaryButton(a, "Create a private code", IconKind.SPARKLE, a.personColor(partner), tonal = true)
            make.onClick = { guard("pair") { Sync.pair(a, Sync.newCode()) }; render() }
            box.addView(make, LinearLayout.LayoutParams(-1, dp(a, 46)).apply { topMargin = dp(a, 10) })
            val f = field(a, "Or type ${partner.name}'s code")
            box.addView(f, lpMatch(10, a))
            val join = PrimaryButton(a, "Use this code", IconKind.CHECK, p.ink, tonal = true)
            join.onClick = {
                val n = Sync.normalize(f.text.toString())
                if (n == null) f.shake() else { guard("pair") { Sync.pair(a, n) }; Snack.show(a, "Private code on. Syncing…", "🔐"); render() }
            }
            box.addView(join, LinearLayout.LayoutParams(-1, dp(a, 46)).apply { topMargin = dp(a, 8) })
            card.addView(box)
            box.popIn()
        }
        render()
    }

    private fun householdCard(a: MainActivity, c: LinearLayout) {
        val p = a.pal
        val st = Store.settings
        c.add(sectionTitle(a, "Household"))
        val card = Card(a)
        val budget = field(a, "Weekly food budget", st.weeklyFoodBudget.toString(), number = true).apply { onChanged { st.weeklyFoodBudget = intOr(st.weeklyFoodBudget).coerceAtLeast(0); Store.updateSettings(st) } }
        card.addView(labelled(a, "Weekly food budget (${st.currencyCode})", budget))
        val row = hrow(a)
        val sym = field(a, "Symbol", st.currencySymbol).apply { onChanged { if (it.isNotBlank()) { st.currencySymbol = it.trim().take(3); Store.updateSettings(st) } } }
        val code = field(a, "Code", st.currencyCode).apply { onChanged { if (it.isNotBlank()) { st.currencyCode = it.trim().uppercase().take(3); Store.updateSettings(st) } } }
        row.addView(labelled(a, "Currency symbol", sym), lpWeight().apply { marginEnd = dp(a, 8) })
        row.addView(labelled(a, "Code", code), lpWeight())
        card.addView(row)
        val row2 = hrow(a)
        val wake = field(a, "7", st.wakeHour.toString(), number = true).apply { onChanged { st.wakeHour = intOr(st.wakeHour).coerceIn(3, 12); Store.updateSettings(st) } }
        val sleep = field(a, "23", st.sleepHour.toString(), number = true).apply { onChanged { st.sleepHour = intOr(st.sleepHour).coerceIn(18, 24); Store.updateSettings(st) } }
        row2.addView(labelled(a, "Wake hour", wake), lpWeight().apply { marginEnd = dp(a, 8) })
        row2.addView(labelled(a, "Sleep hour", sleep), lpWeight())
        card.addView(row2)
        card.addView(labelled(a, "Clock", SegmentedControl(a, listOf("12-hour", "24-hour"), if (st.use24h) 1 else 0).apply { onSelect = { st.use24h = it == 1; Store.updateSettings(st) } }))
        c.add(card)
    }

    private fun aiCard(a: MainActivity, c: LinearLayout) {
        val p = a.pal
        val st = Store.settings
        c.add(sectionTitle(a, "AI photo estimate (optional)"))
        val card = Card.tinted(a, p.plum, 0.08f)
        card.addView(text(a, TextStyle.BODY, p.ink, "With your own Anthropic API key, the app sends your meal photos to Anthropic to name the dishes and estimate grams and calories. Without it, you pick the food yourself and nothing leaves the phone."))
        card.addView(text(a, TextStyle.CAPTION, p.inkSoft, "Photo estimates can be off by 20–40%. Typing the weight in grams tightens it. Each estimate uses your API credit."), lpMatch(6, a))
        val status = text(a, TextStyle.BODY_STRONG, if (Secrets.hasApiKey(a)) p.mint else p.inkSoft,
            if (Secrets.hasApiKey(a)) "Key saved (encrypted on this phone)" else "No key saved")
        card.addView(status, lpMatch(10, a))
        val key = field(a, "sk-ant-…").apply { inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD }
        card.addView(key, lpMatch(8, a))
        val row = hrow(a).apply { setPadding(0, dp(a, 10), 0, 0) }
        val save = PrimaryButton(a, "Save key", IconKind.CHECK, p.plum)
        save.onClick = {
            val k = key.text.toString().trim()
            if (!k.startsWith("sk-")) key.shake() else {
                Secrets.saveApiKey(a, k); key.setText(""); st.aiEnabled = true; Store.updateSettings(st)
                status.text = "Key saved (encrypted on this phone)"; status.setTextColor(p.mint); Snack.show(a, "AI estimate is on", "✨")
            }
        }
        val clear = PrimaryButton(a, "Remove", IconKind.TRASH, p.ink, tonal = true)
        clear.onClick = { Secrets.clear(a); st.aiEnabled = false; Store.updateSettings(st); status.text = "No key saved"; status.setTextColor(p.inkSoft) }
        row.addView(save, LinearLayout.LayoutParams(0, dp(a, 48), 1f).apply { marginEnd = dp(a, 8) })
        row.addView(clear, LinearLayout.LayoutParams(0, dp(a, 48), 1f))
        card.addView(row)
        val model = field(a, "Model", st.aiModel).apply { onChanged { if (it.isNotBlank()) { st.aiModel = it.trim(); Store.updateSettings(st) } } }
        card.addView(labelled(a, "Model", model))
        card.addView(labelled(a, "Use it", SegmentedControl(a, listOf("Off", "On"), if (st.aiEnabled) 1 else 0).apply { onSelect = { st.aiEnabled = it == 1; Store.updateSettings(st) } }))
        c.add(card)
    }

    private fun updateCard(a: MainActivity, c: LinearLayout) {
        val p = a.pal
        c.add(sectionTitle(a, "App updates"))
        val card = Card(a)
        val status = text(a, TextStyle.BODY, p.ink, "You have version ${Updater.installedName(a)}.")
        card.addView(status)
        val bar = ProgressBarView(a, p.coral).apply { visibility = View.GONE }
        card.addView(bar, LinearLayout.LayoutParams(-1, dp(a, 8)).apply { topMargin = dp(a, 10) })
        val btn = PrimaryButton(a, "Check for updates", IconKind.SWAP, p.coral, tonal = true)
        fun showRelease(rel: Updater.Release) {
            status.text = "Version ${rel.versionName} is ready." + if (rel.notes.isNotBlank()) "\n" + rel.notes else ""
            btn.label = "Download and install"; btn.invalidate()
            btn.onClick = {
                btn.setLoading(true); bar.visibility = View.VISIBLE
                Updater.install(a, rel, { f -> bar.setProgress(f); if (f >= 1f) { btn.setLoading(false); status.text = "Android will ask you to confirm the install." } },
                    { err -> btn.setLoading(false); bar.visibility = View.GONE; status.text = err; btn.shake() })
            }
        }
        btn.onClick = {
            btn.setLoading(true)
            Updater.check(a) { rel, err ->
                btn.setLoading(false)
                when {
                    err != null -> { status.text = err; btn.shake() }
                    rel == null -> { status.text = "You're on the latest version (${Updater.installedName(a)})."; btn.jelly() }
                    else -> showRelease(rel)
                }
            }
        }
        card.addView(btn, LinearLayout.LayoutParams(-1, dp(a, 48)).apply { topMargin = dp(a, 10) })
        val addr = field(a, "Leave empty for the CalTrack download site", Updater.customBase(a) ?: "")
        addr.setOnFocusChangeListener { _, has -> val t = addr.text.toString().trim(); if (!has && (t.isEmpty() || t.startsWith("https://"))) Updater.setBase(a, t) }
        card.addView(labelled(a, "Update address", addr))
        card.addView(text(a, TextStyle.CAPTION, p.inkSoft, "The app checks this address once a day. Android asks you to confirm each install, and the first time it asks you to allow installs from CalTrack."), lpMatch(6, a))
        c.add(card)
    }

    private fun dataCard(a: MainActivity, c: LinearLayout) {
        val p = a.pal
        c.add(sectionTitle(a, "Data"))
        val card = Card(a)
        card.addView(text(a, TextStyle.BODY, p.inkSoft, "Sample data fills about 10 days of meals, water, workouts and spending so you can see the charts. It's only added if nothing is logged yet."))
        val demo = PrimaryButton(a, "Load sample data", IconKind.SPARKLE, p.sun, tonal = true)
        demo.onClick = { if (Store.seedDemoIfEmpty()) Snack.show(a, "Sample data added", "🧪") else { demo.shake(); Snack.show(a, "You already have data, so I left it alone", "🙂") } }
        card.addView(demo, LinearLayout.LayoutParams(-1, dp(a, 48)).apply { topMargin = dp(a, 10) })
        val wipe = PrimaryButton(a, "Delete all history", IconKind.TRASH, p.coral, tonal = true)
        var armed = false
        wipe.onClick = {
            if (!armed) { armed = true; wipe.label = "Tap again to delete everything"; wipe.invalidate(); wipe.shake() }
            else { Store.clearHistory(); armed = false; wipe.label = "Delete all history"; wipe.invalidate(); Snack.show(a, "History deleted", "🗑️") }
        }
        card.addView(wipe, LinearLayout.LayoutParams(-1, dp(a, 48)).apply { topMargin = dp(a, 8) })
        c.add(card)
    }

    private fun aboutCard(a: MainActivity, c: LinearLayout) {
        val p = a.pal
        c.add(sectionTitle(a, "About"))
        val card = Card(a)
        card.addView(text(a, TextStyle.BODY, p.inkSoft,
            "CalTrack 1.0 test build. Nutrition values are estimates from standard food composition tables (USDA FoodData Central, " +
            "the Food Composition Table for Bangladesh by INFS) and rough Dhaka prices. Exercise calories use the Compendium of Physical Activities. " +
            "Ideas inspired by open-source apps OpenNutriTracker, Fud AI, FitBook and Shui; no code was copied.\n\n" +
            "This app gives general guidance, not medical advice."))
        c.add(card)
    }
}
