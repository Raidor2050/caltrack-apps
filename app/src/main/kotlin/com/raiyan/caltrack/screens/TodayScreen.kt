package com.raiyan.caltrack.screens

import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import com.raiyan.caltrack.MainActivity
import com.raiyan.caltrack.PhotoProvider
import com.raiyan.caltrack.data.*
import com.raiyan.caltrack.engine.*
import com.raiyan.caltrack.ui.*
import java.lang.ref.WeakReference
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Calendar

/** Home: both people's day at a glance, what to do next, and the meals so far. */
object TodayScreen {
    private var pipRef: WeakReference<MascotView>? = null
    private var ringsRef: WeakReference<RingsView>? = null

    /** Pip reacts to a freshly logged meal (cheers and confetti when the day's protein goal is reached). */
    fun celebrate(a: MainActivity) {
        val pip = pipRef?.get() ?: return
        val pr = Store.person(com.raiyan.caltrack.Flavor.ME)
        val t = Store.totalsFor(pr.id, Dates.today())
        pip.postDelayed({
            if (t.protein >= Nutrition.proteinTargetG(pr)) { pip.cheer(); pip.say("Protein goal reached!"); ConfettiView.burstFrom(a, pip) }
            else { pip.hop(); pip.say(listOf("Yum!", "Logged!", "Nice one", "Got it!").random()) }
        }, 380)
    }

    fun build(a: MainActivity): View {
        val p = a.pal
        val settingsBtn = IconButton(a, IconKind.PERSON, "Profiles and settings")
        settingsBtn.onClick = { a.openProfiles() }
        val s = scaffold(a, greeting(), LocalDate.now().format(DateTimeFormatter.ofPattern("EEEE, d MMMM")), trailing = settingsBtn)
        val c = s.col
        val people = Store.people

        // Whose day
        val seg = SegmentedControl(a, people.map { it.name }, people.indexOfFirst { it.id == Store.settings.activePersonId }.coerceAtLeast(0))
        seg.onSelect = { i -> people.getOrNull(i)?.let { Store.setActivePerson(it.id) } }
        c.add(seg, 14)
        val syncLine = text(a, TextStyle.CAPTION, p.inkSoft).apply { setPadding(0, dp(a, 6), 0, 0) }
        syncLine.pressable(0.98f) { a.openProfiles() }
        c.add(syncLine)

        // Fasting status (when the shown person fasts)
        val fastRow = hrow(a).apply { setPadding(dp(a, 14), dp(a, 10), dp(a, 14), dp(a, 10)); background = pillBg(withAlpha(p.plum, 0.10f), dpf(a, 20f)) }
        val fastRing = MiniRing(a, p.plum, 40)
        fastRow.addView(fastRing)
        val fastTxt = vcol(a).apply { setPadding(dp(a, 12), 0, 0, 0) }
        val fastTitle = text(a, TextStyle.BODY_STRONG, p.ink); val fastCap = text(a, TextStyle.CAPTION, p.inkSoft)
        fastTxt.addView(fastTitle); fastTxt.addView(fastCap)
        fastRow.addView(fastTxt, lpWeight())
        fastRow.visibility = View.GONE
        c.add(fastRow, 10)
        fastRow.pressable(0.98f) { fastRing.jelly(); if (Store.activePerson.id == com.raiyan.caltrack.Flavor.ME) a.openFast() }
        fun renderFast() = guard("fasting line") {
            val pr = Store.activePerson
            val w = Fasting.window(pr)
            if (w == null) { fastRow.visibility = View.GONE; return@guard }
            val now = System.currentTimeMillis()
            val open = Fasting.isOpen(pr, now)
            val col = if (open) p.mint else p.plum
            fastRow.background = pillBg(withAlpha(col, 0.12f), dpf(a, 20f))
            fastRing.emoji = if (open) "🍽️" else "⏳"
            fastRing.setProgress(Fasting.progress(pr, now))
            fastTitle.text = Fasting.status(pr, now)
            val use24 = Store.settings.use24h
            fastCap.text = "Eating window ${Dates.clock(w.startHour * 60, use24)}–${Dates.clock(w.endHour * 60, use24)} · ${24 - w.hours}:${w.hours}" +
                (if (!open) " · water, black tea and coffee are fine" else "") +
                (if (pr.id == com.raiyan.caltrack.Flavor.ME) " · tap for the timer" else "")
            if (fastRow.visibility != View.VISIBLE) { fastRow.visibility = View.VISIBLE; fastRow.popIn() }
        }
        val ticker = object : Runnable { override fun run() { renderFast(); fastRow.postDelayed(this, 60_000L) } }
        fastRow.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) { fastRow.removeCallbacks(ticker); fastRow.postDelayed(ticker, 60_000L) }
            override fun onViewDetachedFromWindow(v: View) { fastRow.removeCallbacks(ticker) }
        })

        // Cheat day banner
        val cheatBanner = Card.tinted(a, p.sun, 0.22f)
        val cheatTitle = text(a, TextStyle.SUBTITLE, p.ink); val cheatCap = text(a, TextStyle.CAPTION, p.inkSoft)
        cheatBanner.addView(cheatTitle); cheatBanner.addView(cheatCap, lpMatch(4, a))
        cheatBanner.visibility = View.GONE
        cheatBanner.pressable(0.97f) { cheatBanner.jelly(); ConfettiView.burstFrom(a, cheatBanner, 40) }
        c.add(cheatBanner, 12)

        // Hero: rings + Pip
        val hero = Card(a)
        val heroRow = hrow(a)
        val rings = RingsView(a).apply { setRings(p.coral, p.mint, p.sky) }
        ringsRef = WeakReference(rings)
        heroRow.addView(rings, LinearLayout.LayoutParams(dp(a, 168), dp(a, 168)))
        val side = vcol(a).apply { setPadding(dp(a, 16), 0, 0, 0) }
        val kcalLine = statLine(a, p.coral); val protLine = statLine(a, p.mint); val waterLine = statLine(a, p.sky)
        side.addView(kcalLine.root); side.addView(protLine.root, lpMatch(10, a)); side.addView(waterLine.root, lpMatch(10, a))
        heroRow.addView(side, lpWeight())
        hero.addView(heroRow)
        val pipBox = FrameLayout(a)
        val pip = MascotView(a)
        pipRef = WeakReference(pip)
        pipBox.addView(pip, FrameLayout.LayoutParams(dp(a, 110), dp(a, 110), Gravity.END))
        val pipSays = text(a, TextStyle.BODY_STRONG, p.ink).apply { setPadding(0, dp(a, 8), dp(a, 120), 0) }
        pipBox.addView(pipSays, FrameLayout.LayoutParams(-1, -2, Gravity.CENTER_VERTICAL))
        hero.addView(pipBox, lpMatch(4, a))
        c.add(hero, 14)
        rings.onTap = { pip.nod() }

        // Together with the partner (progress, nudges, hearts)
        val partner0 = guard("partner") { Store.person(com.raiyan.caltrack.Flavor.PARTNER) }
        c.add(sectionTitle(a, "You & ${partner0?.name ?: "your partner"} 💞"))
        c.add(guard("together card") { Together.card(a) } ?: View(a))

        // To-do (own list + the shared day plan); tap opens the lists
        c.add(sectionTitle(a, "To-do 📝", "All lists") { a.openTodo() })
        c.add(guard("todo card") { TodoScreen.card(a) } ?: View(a))

        // Cook-off (shared cheat days)
        val cookTitle = sectionTitle(a, "Cook-off 🍳")
        val cookBox = vcol(a)
        c.add(cookTitle); c.add(cookBox)
        var cookSig: String? = null

        // Up next
        val nextTitle = sectionTitle(a, "Up next")
        c.add(nextTitle)
        val nextRow = hrow(a, Gravity.TOP)
        val nextScroll = hscroll(a, nextRow)
        c.add(nextScroll)

        // Goals
        c.add(sectionTitle(a, "Goals", "All goals") { a.openGoals() })
        val goalsCard = Card(a, padDp = 14f)
        c.add(goalsCard)

        // Meals
        c.add(sectionTitle(a, "Meals"))
        val mealsCol = vcol(a)
        c.add(mealsCol)

        // Water + move
        val duo = hrow(a, Gravity.TOP).apply { setPadding(0, dp(a, 14), 0, 0) }
        val waterCard = Card.tinted(a, p.sky, 0.12f)
        val glass = WaterGlassView(a)
        val waterTxt = text(a, TextStyle.NUMBER_L, p.ink)
        val waterCap = text(a, TextStyle.CAPTION, p.inkSoft)
        val wTop = hrow(a)
        wTop.addView(glass, LinearLayout.LayoutParams(dp(a, 38), dp(a, 64)))
        val wTxt = vcol(a).apply { setPadding(dp(a, 10), 0, 0, 0) }; wTxt.addView(waterTxt); wTxt.addView(waterCap)
        wTop.addView(wTxt, lpWeight())
        waterCard.addView(wTop)
        val addW = PrimaryButton(a, "+250 ml", IconKind.WATER, p.sky)
        waterCard.addView(addW, LinearLayout.LayoutParams(-1, dp(a, 46)).apply { topMargin = dp(a, 10) })
        addW.onClick = {
            Store.addWater(com.raiyan.caltrack.Flavor.ME, 250); pip.drink(); glass.jelly()
        }
        waterCard.pressable(0.98f) { a.openWater(waterCard) }
        duo.addView(waterCard, lpWeight().apply { marginEnd = dp(a, 6) })

        val moveCard = Card.tinted(a, p.plum, 0.12f)
        val moveTitle = text(a, TextStyle.BODY_STRONG, p.ink)
        val moveCap = text(a, TextStyle.CAPTION, p.inkSoft)
        moveCard.addView(IconView(a, IconKind.RUN, p.plum), LinearLayout.LayoutParams(dp(a, 28), dp(a, 28)))
        moveCard.addView(moveTitle, lpMatch(8, a)); moveCard.addView(moveCap)
        val go = PrimaryButton(a, "Start", IconKind.RUN, p.plum)
        moveCard.addView(go, LinearLayout.LayoutParams(-1, dp(a, 46)).apply { topMargin = dp(a, 10) })
        go.onClick = { MoveScreen.startRoutine(a) }
        duo.addView(moveCard, lpWeight().apply { marginStart = dp(a, 6) })
        c.add(duo)

        // Sleep (the shown person's last night; tap opens the Sleep screen)
        val sleepRow = hrow(a).apply { setPadding(dp(a, 14), dp(a, 12), dp(a, 14), dp(a, 12)); background = pillBg(withAlpha(p.plum, 0.10f), dpf(a, 20f)) }
        sleepRow.addView(emojiBubble(a, "🌙", p.plum, 40))
        val sleepTxt = vcol(a).apply { setPadding(dp(a, 12), 0, 0, 0) }
        val sleepTitle = text(a, TextStyle.BODY_STRONG, p.ink); val sleepCap = text(a, TextStyle.CAPTION, p.inkSoft)
        sleepTxt.addView(sleepTitle); sleepTxt.addView(sleepCap)
        sleepRow.addView(sleepTxt, lpWeight())
        sleepRow.addView(IconView(a, IconKind.CHEVRON_RIGHT, p.inkSoft), LinearLayout.LayoutParams(dp(a, 20), dp(a, 20)))
        sleepRow.pressable(0.98f) { a.openSleep(sleepRow) }
        c.add(sleepRow, 12)
        fun renderSleep() = guard("sleep line") {
            val pr = Store.activePerson
            val mine = pr.id == com.raiyan.caltrack.Flavor.ME
            val last = Sleep.lastNight(Store.sleep, pr.id)
            val goal = Store.sleepGoalMin
            sleepTitle.text = when {
                last != null -> (if (mine) "Slept " else "${pr.name} slept ") + Sleep.label(last.second) + if (last.first != Dates.today()) " the night before" else " last night"
                mine -> "How did you sleep?"
                else -> "${pr.name} hasn't logged sleep yet"
            }
            val steps = Store.stepsFor(pr.id, Dates.today())?.steps ?: 0
            sleepCap.text = (if (mine) (if (last == null) "Log last night in a tap" else "Goal ${Sleep.label(goal)}") else "Synced from ${pr.name}'s phone") +
                (if (steps > 0) " · ${Fmt.int(steps.toFloat())} steps today" else "")
        }

        // Tip
        val tip = TipsDb.tips[(Dates.today() % TipsDb.tips.size).toInt()]
        val tipCard = Card.tinted(a, p.sun, 0.14f)
        tipCard.addView(text(a, TextStyle.LABEL, p.inkSoft, "TODAY'S TIP · ${tip.topic.uppercase()}"))
        tipCard.addView(text(a, TextStyle.BODY_STRONG, p.ink, tip.title), lpMatch(6, a))
        tipCard.addView(text(a, TextStyle.BODY, p.inkSoft, tip.body), lpMatch(4, a))
        tipCard.addView(text(a, TextStyle.CAPTION, p.inkSoft, "Source: ${tip.source}"), lpMatch(6, a))
        c.add(tipCard, 16)

        var first = true
        var goalsSig: String? = null; var nextSig: String? = null; var mealsSig: String? = null
        var again: (() -> Unit)? = null
        var warming = false
        fun warmUp(pr: Person) {
            if (warming) return
            warming = true
            val copy = pr.copy()
            Bg.run(null, { Diet.warm(copy) }) { warming = false; again?.invoke() }
        }
        again = s.root.bindStore {
            val pr = Store.activePerson
            val mine = pr.id == com.raiyan.caltrack.Flavor.ME
            val today = Dates.today()
            val t = Store.totalsFor(pr.id, today)
            val target = Nutrition.targetKcal(pr).coerceAtLeast(1)
            val protT = Nutrition.proteinTargetG(pr).coerceAtLeast(1)
            val waterT = Nutrition.waterGoalMl(pr).coerceAtLeast(1)
            rings.setRings(p.coral, p.mint, p.sky)
            rings.setProgress(0, frac(t.kcal.toFloat(), target.toFloat()))
            rings.setProgress(1, frac(t.protein, protT.toFloat()))
            rings.setProgress(2, frac(t.waterMl.toFloat(), waterT.toFloat()))
            val left = target - t.kcal + t.workoutKcal
            rings.setCenter(kotlin.math.abs(left).toFloat(), if (left >= 0) "kcal left" else "kcal over")
            kcalLine.set("Eaten", "${Fmt.int(t.kcal.toFloat())} / ${Fmt.int(target.toFloat())} kcal" + if (t.workoutKcal > 0) " · +${t.workoutKcal} moved" else "")
            protLine.set("Protein", "${Fmt.int(t.protein)} / $protT g")
            waterLine.set("Water", "${Fmt.one(t.waterMl / 1000f)} / ${Fmt.one(waterT / 1000f)} L")

            // Pip's mood
            val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
            // On a cold start the coach's food matching warms up in the background; suggestions follow a moment later.
            val sugg = if (!Diet.isWarm(pr)) { warmUp(pr); emptyList() } else guard("coach") { Coach.suggestions(pr) } ?: emptyList()
            val waterBehind = sugg.any { it.kind == "water" && it.priority >= 2 }
            val mood = when {
                hour >= Store.settings.sleepHour - 1 || hour < 5 -> Mood.SLEEPY
                t.protein >= protT && t.kcal <= target -> Mood.PROUD
                waterBehind -> Mood.THIRSTY
                hour >= 13 && t.kcal < target * 0.3f -> Mood.HUNGRY
                else -> Mood.HAPPY
            }
            pip.setMood(mood)
            pipSays.text = sugg.firstOrNull()?.let { "${it.title}\n${it.whenLabel}" } ?: "Looking good, ${pr.name}."
            val streak = guard("streak") { Store.streak(pr.id) } ?: 0
            if (first && streak >= 2) pip.say("$streak-day streak!")

            // Sync line
            val sy = com.raiyan.caltrack.engine.Sync
            val partner = Store.person(com.raiyan.caltrack.Flavor.PARTNER)
            val lastIn = guard("last sync") { sy.lastReceived(a) } ?: 0L
            syncLine.text = if (lastIn == 0L) "Waiting for ${partner.name}'s app to sync"
                else "💞 ${partner.name}'s data synced " + ago(System.currentTimeMillis() - lastIn)

            renderFast()
            renderSleep()

            // Cheat day
            guard("cheat banner") {
                val shared = Cheat.isSharedCheatDay(Store.people, today)
                if (Cheat.isCheatDay(pr, today)) {
                    cheatTitle.text = if (shared) "🎉 Cheat day for you both!" else "🎉 It's ${pr.name}'s cheat day!"
                    cheatCap.text = if (shared) "Cook something you love for each other and rate it below. Calorie and protein goals take the day off."
                        else "Enjoy a favourite, guilt-free. Calorie and protein goals take the day off. Water still counts 💧"
                    val wasHidden = cheatBanner.visibility != View.VISIBLE
                    cheatBanner.visibility = View.VISIBLE
                    if (wasHidden) cheatBanner.popIn()
                    val sp = a.getSharedPreferences("caltrack_screens", android.content.Context.MODE_PRIVATE)
                    val key = "cheat_confetti_${pr.id}"
                    if (sp.getLong(key, -1L) != today) {
                        sp.edit().putLong(key, today).apply()
                        cheatBanner.postDelayed({ if (cheatBanner.isAttachedToWindow) { ConfettiView.burstFrom(a, cheatBanner); cheatBanner.hapticSuccess() } }, 450)
                    }
                } else cheatBanner.visibility = View.GONE
            }

            // Cook-off
            guard("cook-off") {
                val co = CookOffs.today()
                val show = co != null || Cheat.isSharedCheatDay(Store.people, today)
                val sig = if (!show) "" else (co?.let { it.dishes.toSortedMap().toString() + it.ratings.toSortedMap() } ?: "new") + CookOffs.scoreboard()
                if (sig != cookSig) {
                    cookSig = sig
                    cookBox.clear()
                    cookTitle.visibility = if (show) View.VISIBLE else View.GONE
                    if (show) cookBox.add(cookOffCard(a, co ?: CookOffs.todayOrNew()))
                }
            }
            val vis = if (mine) View.VISIBLE else View.GONE
            nextTitle.visibility = vis; nextScroll.visibility = vis; addW.visibility = vis; go.visibility = vis

            // Goals, suggestions and meals are rebuilt only when what they show changed (a water tap keeps them).
            val gl = Goals.forPerson(pr.id) + Goals.shared()
            val gSig = guard("goal sig") { "${pr.id}|$mine|" + gl.take(3).joinToString(";") { g -> g.toJson().toString() + Goals.progress(g) } } ?: ""
            if (gSig != goalsSig || gSig.isEmpty()) { goalsSig = gSig
            goalsCard.clear()
            if (gl.isEmpty()) {
                goalsCard.addView(text(a, TextStyle.BODY, p.inkSoft, if (mine) "No goals yet. Set one, like working out 3 times a week." else "${pr.name} hasn't set goals yet."))
                if (mine) goalsCard.addView(PrimaryButton(a, "Set a goal", IconKind.PLUS, p.mint, tonal = true).apply { onClick = { a.openGoals() } },
                    LinearLayout.LayoutParams(-1, dp(a, 44)).apply { topMargin = dp(a, 10) })
            }
            gl.take(3).forEach { g -> guard("goal row") { goalsCard.addView(GoalsScreen.row(a, g), lpMatch(4, a)) } }
            }

            // Up next cards
            val nSig = "${pr.id}|" + sugg.take(5).joinToString(";") { "${it.kind}|${it.title}|${it.detail}|${it.whenLabel}|${it.ml}|${it.foodId}|${it.recipeId}" }
            if (nSig != nextSig) {
                nextSig = nSig
                val wasEmpty = nextRow.childCount == 0
                nextRow.clear()
                sugg.take(5).forEach { sg -> guard("suggestion") { nextRow.addView(suggestionCard(a, sg, pip), LinearLayout.LayoutParams(dp(a, 230), -2).apply { marginEnd = dp(a, 10) }) } }
                if (first || wasEmpty) nextRow.staggerIn(50)
            }

            // Meals
            val mSig = "${pr.id}|$mine|${Store.settings.use24h}|" + Store.entriesFor(pr.id, today).joinToString(";") { "${it.id}:${it.kcal}:${it.meal}:${it.name}:${it.photoPaths.size}" } +
                "|" + Store.planFor(today).joinToString(";") { "${it.id}:${it.recipeId}:${it.cooked}:${it.personIds}" } + "|" + pr.hashCode()
            if (mSig != mealsSig) {
                mealsSig = mSig
                mealsCol.clear()
                MealType.values().forEach { m -> guard("meal card") { mealsCol.add(mealCard(a, pr, m, mine), 8) } }
            }

            // Water + move
            glass.setLevel(frac(t.waterMl.toFloat(), waterT.toFloat()).coerceIn(0f, 1f))
            waterTxt.text = "${Fmt.int(t.waterMl.toFloat())} ml"
            waterCap.text = "of ${Fmt.int(waterT.toFloat())} ml · tap for schedule"
            first = false
            guard("move card") {
                val items = Routine.today(pr, today)
                val done = Store.workoutsFor(pr.id, today).isNotEmpty()
                moveTitle.text = if (done) "Moved today ✓" else Routine.title(today)
                moveCap.text = "${Routine.minutes(items)} min · ~${Routine.kcal(items, pr.weightKg)} kcal · ${items.size} moves"
            }
        }
        return s.root
    }

    private fun greeting(): String {
        val h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        val who = Store.person(com.raiyan.caltrack.Flavor.ME).name
        return when { h < 5 -> "Up late, $who"; h < 12 -> "Morning, $who"; h < 17 -> "Hi, $who"; else -> "Evening, $who" }
    }

    private class StatLine(val root: LinearLayout, val label: android.widget.TextView, val value: android.widget.TextView) {
        fun set(l: String, v: String) { label.text = l.uppercase(); value.text = v }
    }

    private fun statLine(a: MainActivity, color: Int): StatLine {
        val root = vcol(a)
        val row = hrow(a)
        row.addView(View(a).apply { background = pillBg(color, dpf(a, 4f)) }, LinearLayout.LayoutParams(dp(a, 8), dp(a, 8)))
        val l = text(a, TextStyle.LABEL, a.pal.inkSoft)
        row.addView(l, lpWrap(a, start = 6))
        root.addView(row)
        val v = text(a, TextStyle.NUMBER, a.pal.ink)
        root.addView(v)
        return StatLine(root, l, v)
    }

    private fun suggestionCard(a: MainActivity, sg: Suggestion, pip: MascotView): View {
        val p = a.pal
        val accent = suggestionAccent(a, sg.kind)
        val card = Card.tinted(a, accent, 0.10f)
        val top = hrow(a)
        top.addView(text(a, TextStyle.TITLE, p.ink, sg.emoji))
        top.gap(8)
        top.addView(badge(a, sg.whenLabel, darken(accent, 0.15f)))
        card.addView(top)
        card.addView(text(a, TextStyle.BODY_STRONG, p.ink, sg.title).apply { maxLines = 2 }, lpMatch(8, a))
        card.addView(text(a, TextStyle.CAPTION, p.inkSoft, sg.detail).apply { maxLines = 4 }, lpMatch(2, a))
        val action: Pair<String, () -> Unit>? = when (sg.kind) {
            "water", "fast" -> "+${sg.ml ?: 250} ml water" to { Store.addWater(com.raiyan.caltrack.Flavor.ME, sg.ml ?: 250); pip.drink() }
            "cheat" -> "Celebrate 🎉" to { ConfettiView.burst(a, a.window.decorView.width / 2f, a.window.decorView.height * 0.4f, 60); pip.cheer() }
            "food" -> {
                val f = (sg.foodId ?: sg.foodIds.firstOrNull())?.let { FoodDb.byId(it) }
                val r = (sg.recipeId ?: sg.recipeIds.firstOrNull())?.let { RecipeDb.byId(it) }
                when {
                    f != null -> "Log ${f.name.take(18)}" to { LogFlow.open(a, emptyList(), null, f) }
                    r != null -> "See recipe" to { PlanScreen.showRecipe(a, r, null) }
                    else -> "Log a meal" to { LogFlow.openChooser(a) }
                }
            }
            "move" -> "Start" to { val ex = sg.exerciseId?.let { ExerciseDb.byId(it) }; if (ex != null) MoveScreen.openExercise(a, ex) else MoveScreen.startRoutine(a) }
            else -> null
        }
        if (action != null) {
            val b = PrimaryButton(a, action.first, null, accent, tonal = true)
            b.onClick = action.second
            card.addView(b, LinearLayout.LayoutParams(-1, dp(a, 44)).apply { topMargin = dp(a, 10) })
        }
        return card
    }

    fun suggestionAccent(a: MainActivity, kind: String): Int {
        val p = a.pal
        return when (kind) { "water" -> p.sky; "food" -> p.coral; "move" -> p.plum; "fast" -> p.teal; "cheat" -> p.rose; else -> p.sun }
    }

    /** Today's cook-off: each person names their own dish and rates the other's 1–5 stars. */
    private fun cookOffCard(a: MainActivity, co: CookOff): View {
        val p = a.pal
        val me = Store.person(com.raiyan.caltrack.Flavor.ME)
        val partner = Store.partnerOf(me.id)
        val pName = partner?.name ?: "your partner"
        val card = Card.tinted(a, p.sun, 0.14f)

        val board = guard("scoreboard") { CookOffs.scoreboard() } ?: emptyMap()
        val head = hrow(a)
        head.addView(text(a, TextStyle.BODY_STRONG, p.ink, "Each of you cooks one dish, then rates the other's."), lpWeight())
        card.addView(head)
        card.addView(badge(a, "🏆 " + Store.people.joinToString(" · ") { "${it.name} ${board[it.id] ?: 0}" }, darken(p.sun, 0.35f)), lpWrap(a, top = 8))

        // My dish (only my own field is editable)
        val myDish = co.dishes[me.id]
        card.addView(text(a, TextStyle.LABEL, p.inkSoft, "YOUR DISH"), lpMatch(14, a))
        val dishRow = hrow(a)
        val f = field(a, "What are you cooking?", myDish ?: "").apply { imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_DONE }
        dishRow.addView(f, lpWeight())
        dishRow.gap(8)
        val ok = IconButton(a, IconKind.CHECK, "Save your dish", p.bg, darken(p.sun, 0.25f), 44f)
        fun saveDish() {
            val name = f.text.toString().trim().take(60)
            if (name.isEmpty()) { f.shake(); return }
            if (name == myDish) return
            CheckBurst.play(a, ok, darken(p.sun, 0.2f)); ok.hapticSuccess()
            CookOffs.setDish(co.epochDay, me.id, name)
            Snack.show(a, "Your dish is in. Good luck, chef!", "👩‍🍳")
        }
        ok.onClick = { saveDish() }
        f.setOnEditorActionListener { _, _, _ -> saveDish(); true }
        dishRow.addView(ok)
        card.addView(dishRow, lpMatch(6, a))
        if (myDish != null) {
            val got = CookOffs.received(co, me.id)
            card.addView(text(a, TextStyle.CAPTION, p.inkSoft,
                if (got == null) "Waiting for $pName's stars ⭐" else "$pName gave your dish " + "★".repeat(got.coerceIn(0, 5)) + "☆".repeat((5 - got).coerceIn(0, 5))), lpMatch(4, a))
        }

        // Partner's dish + my rating
        val theirDish = partner?.let { co.dishes[it.id] }
        card.addView(text(a, TextStyle.LABEL, p.inkSoft, "${pName.uppercase()}'S DISH"), lpMatch(16, a))
        card.addView(text(a, TextStyle.BODY_STRONG, if (theirDish == null) p.inkSoft else p.ink, theirDish ?: "Still in the kitchen… 🍲"), lpMatch(4, a))
        if (theirDish != null) {
            val mine = co.ratings[me.id] ?: 0
            val stars = hrow(a).apply { setPadding(0, dp(a, 6), 0, 0) }
            for (i in 1..5) {
                val st = text(a, TextStyle.TITLE, if (i <= mine) darken(p.sun, 0.1f) else p.line, if (i <= mine) "★" else "☆").apply {
                    gravity = Gravity.CENTER; contentDescription = "Give $i star" + if (i > 1) "s" else ""
                }
                st.pressable(0.8f) { v ->
                    v.jelly(1.2f)
                    if (i != mine) {
                        CookOffs.rate(co.epochDay, me.id, i)
                        Snack.show(a, "You gave $pName's dish $i ★", if (i >= 4) "😍" else "🙂")
                    }
                }
                stars.addView(st, LinearLayout.LayoutParams(dp(a, 44), dp(a, 44)))
            }
            card.addView(stars)
            if (mine == 0) card.addView(text(a, TextStyle.CAPTION, p.inkSoft, "Tap the stars to rate it"), lpMatch(2, a))
        }

        // Result
        val bothRated = co.ratings.size >= 2
        if (bothRated) {
            val w = CookOffs.winner(co)
            val wName = w?.let { id -> Store.people.firstOrNull { it.id == id }?.name }
            val res = Card.tinted(a, p.mint, 0.16f).apply { setPadding(dp(a, 14), dp(a, 12), dp(a, 14), dp(a, 12)) }
            res.addView(text(a, TextStyle.SUBTITLE, p.ink, when {
                w == me.id -> "🏆 You won today's cook-off!"
                wName != null -> "🏆 $wName wins today's cook-off!"
                else -> "🤝 A tie! Two winning chefs."
            }))
            res.addView(text(a, TextStyle.CAPTION, p.inkSoft, if (w != null && w != me.id) "Cheer them on, you'll get them next time 💪" else "Cooked with love 💕"), lpMatch(4, a))
            card.addView(res, lpMatch(14, a))
            val sp = a.getSharedPreferences("caltrack_screens", android.content.Context.MODE_PRIVATE)
            val key = "cookoff_win_${co.epochDay}"
            if (!sp.getBoolean(key, false)) {
                sp.edit().putBoolean(key, true).apply()
                res.postDelayed({ if (res.isAttachedToWindow) { ConfettiView.burstFrom(a, res, 120); res.jelly(); res.hapticSuccess() } }, 400)
            } else res.popIn()
        }
        return card
    }

    fun ago(ms: Long): String = when { ms < 90_000 -> "just now"; ms < 3_600_000 -> "${ms / 60_000} min ago"; ms < 86_400_000 -> "${ms / 3_600_000} h ago"; else -> "${ms / 86_400_000} days ago" }

    private fun mealCard(a: MainActivity, pr: Person, m: MealType, mine: Boolean): View {
        val p = a.pal
        val entries = Store.entriesFor(pr.id, Dates.today(), m)
        val card = Card(a, padDp = 14f)
        val head = hrow(a)
        head.addView(text(a, TextStyle.SUBTITLE, p.ink, "${m.emoji}  ${m.label}"), lpWeight())
        val kcal = entries.sumOf { it.kcal }
        val share = Nutrition.mealKcal(pr, m)
        val outside = share <= 0 && Fasting.enabled(pr)
        head.addView(text(a, TextStyle.NUMBER_SM, p.inkSoft, when { entries.isNotEmpty() -> "$kcal kcal"; outside -> "⏳ fasting"; else -> "~$share kcal" }))
        head.gap(6)
        if (mine) head.addView(IconButton(a, IconKind.PLUS, "Add to ${m.label}", p.coral, withAlpha(p.coral, 0.12f), 38f).apply { onClick = { LogFlow.openChooser(a, m) } })
        card.addView(head)
        val planned = Store.planFor(Dates.today()).firstOrNull { it.meal == m && pr.id in it.personIds }
        if (mine && entries.isEmpty() && planned != null) {
            val r = RecipeDb.byId(planned.recipeId)
            if (r != null) {
                val sv = Planner.servingsFor(pr, r, m)
                val b = PrimaryButton(a, "Ate the plan: ${r.name.take(22)}", null, p.mint, tonal = true)
                b.onClick = { PlanScreen.logRecipe(a, r, m, setOf(pr.id)) }
                card.addView(b, LinearLayout.LayoutParams(-1, dp(a, 44)).apply { topMargin = dp(a, 8) })
                card.addView(text(a, TextStyle.CAPTION, p.inkSoft, "${Fmt.one(sv)} serving · ${(r.kcal * sv).toInt()} kcal"), lpMatch(4, a))
            }
        }
        entries.forEach { e ->
            val del = IconButton(a, IconKind.TRASH, "Delete ${e.name}", p.inkSoft, sizeDp = 38f)
            del.onClick = { Store.removeLog(e.id); Snack.show(a, "Removed ${e.name}", "🗑️") }
            val cap = (if (e.grams > 0) "${e.grams} g · " else "") + (if (e.kcalHigh > e.kcalLow) "${e.kcalLow}–${e.kcalHigh} kcal" else "") +
                (if (e.priceBdt > 0 && e.bought) " · ${money(e.priceBdt)}" else "")
            val row = listRow(a, e.emoji, "${e.name} · ${e.kcal} kcal", cap, p.coral, null)
            if (e.photoPaths.isNotEmpty()) {
                val iv = ImageView(a).apply {
                    scaleType = ImageView.ScaleType.CENTER_CROP; clipToOutline = true
                    background = pillBg(p.surfaceAlt, dpf(a, 22f)); outlineProvider = android.view.ViewOutlineProvider.BACKGROUND
                }
                val path = e.photoPaths.first()
                Bg.thumbInto(iv, path, 160)
                row.removeViewAt(0); row.addView(iv, 0, LinearLayout.LayoutParams(dp(a, 44), dp(a, 44)))
            }
            if (mine) {
                val sw = SwipeRow(a, row) {
                    Store.removeLog(e.id)
                    Snack.show(a, "Removed ${e.name}", "🗑️", "Undo") { Store.addLog(e) }
                }
                sw.contentDescription = "${e.name}, ${e.kcal} kcal. Swipe left to delete"
                card.addView(sw)
            } else card.addView(row)
        }
        if (mine && entries.isNotEmpty() && Store.log.count { it.personId == pr.id } <= 3)
            card.addView(text(a, TextStyle.CAPTION, p.inkSoft, "Swipe a meal left to delete it"), lpMatch(2, a))
        return card
    }
}
