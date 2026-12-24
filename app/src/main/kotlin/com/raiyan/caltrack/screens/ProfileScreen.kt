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
        val s = scaffold(a, "Profiles & settings", "Kept on this phone, and shared with your partner only if you pair", back = true)
        val c = s.col
        syncCard(a, c)
        Store.people.sortedBy { if (it.id == com.raiyan.caltrack.Flavor.ME) 0 else 1 }.forEach { pr -> personCard(a, c, pr) }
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
        if (pr.id != com.raiyan.caltrack.Flavor.ME && Sync.isPaired(a))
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

        val dbox = Card.tinted(a, accent, 0.12f)
        dbox.addView(derived)
        dbox.addView(text(a, TextStyle.CAPTION, p.inkSoft, "Mifflin-St Jeor estimate with a gentle ~500 kcal deficit when losing. It never goes below 1,200 kcal (women) or 1,500 kcal (men); talk to a doctor before going lower."), lpMatch(6, a))
        card.addView(dbox, lpMatch(14, a))
        save()
        c.add(card)
    }

    fun syncCard(a: MainActivity, c: LinearLayout) {
        val p = a.pal
        val partner = Store.person(com.raiyan.caltrack.Flavor.PARTNER)
        c.add(sectionTitle(a, "Sync with ${partner.name}"))
        val card = Card.tinted(a, a.personColor(partner), 0.10f)
        c.add(card)
        fun render() {
            card.clear()
            val code = Sync.code(a)
            if (code == null) {
                card.addView(text(a, TextStyle.BODY, p.ink, "Pair your two apps to see each other's meals, water, workouts, weight and goals, and to share the meal plan and grocery list."))
                card.addView(text(a, TextStyle.CAPTION, p.inkSoft, "One of you creates a code and sends it to the other. Your data is encrypted with that code before it goes through ntfy.sh, a free relay that needs no account; the relay can't read it and drops it after about 12 hours."), lpMatch(6, a))
                val make = PrimaryButton(a, "Create a pairing code", IconKind.SPARKLE, a.personColor(partner))
                make.onClick = { Sync.pair(a, Sync.newCode()); render() }
                card.addView(make, LinearLayout.LayoutParams(-1, dp(a, 50)).apply { topMargin = dp(a, 12) })
                val f = field(a, "Or type ${partner.name}'s code")
                card.addView(f, lpMatch(12, a))
                val join = PrimaryButton(a, "Pair with this code", IconKind.CHECK, p.ink, tonal = true)
                join.onClick = { val n = Sync.normalize(f.text.toString()); if (n == null) f.shake() else { Sync.pair(a, n); Snack.show(a, "Paired. Syncing…", "🔗"); render() } }
                card.addView(join, LinearLayout.LayoutParams(-1, dp(a, 48)).apply { topMargin = dp(a, 8) })
                return
            }
            card.addView(text(a, TextStyle.LABEL, p.inkSoft, "PAIRING CODE"))
            card.addView(text(a, TextStyle.NUMBER_L, p.ink, code).apply { setTextIsSelectable(true) }, lpMatch(4, a))
            val st = text(a, TextStyle.CAPTION, p.inkSoft, when {
                Sync.lastReceived(a) == 0L -> "Waiting for ${partner.name}'s app to sync with this code."
                else -> "${partner.name}'s data synced " + TodayScreen.ago(System.currentTimeMillis() - Sync.lastReceived(a)) + "."
            } + if (Sync.status.isNotEmpty()) " " + Sync.status else "")
            card.addView(st, lpMatch(6, a))
            val row = hrow(a).apply { setPadding(0, dp(a, 12), 0, 0) }
            val share = PrimaryButton(a, "Send code", IconKind.SPARKLE, a.personColor(partner))
            share.onClick = {
                val i = android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain")
                    .putExtra(android.content.Intent.EXTRA_TEXT, "My CalTrack pairing code: $code\nOpen CalTrack → Profiles → Sync, and type it in.")
                a.startActivity(android.content.Intent.createChooser(i, "Send the pairing code"))
            }
            val now = PrimaryButton(a, "Sync now", IconKind.SWAP, p.ink, tonal = true)
            now.onClick = { now.setLoading(true); Sync.syncNow(a) { msg -> now.setLoading(false); Snack.show(a, msg, "🔗"); render() } }
            row.addView(share, LinearLayout.LayoutParams(0, dp(a, 48), 1f).apply { marginEnd = dp(a, 8) })
            row.addView(now, LinearLayout.LayoutParams(0, dp(a, 48), 1f))
            card.addView(row)
            val off = text(a, TextStyle.BODY_STRONG, p.coral, "Stop syncing").apply { setPadding(0, dp(a, 14), 0, dp(a, 4)) }
            off.pressable { Sync.unpair(a); render() }
            card.addView(off)
            card.addView(text(a, TextStyle.CAPTION, p.inkSoft, "Only someone with this code can read what's shared. Meal photos stay on each phone."), lpMatch(2, a))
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
