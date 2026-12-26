package com.raiyan.caltrack.screens

import android.graphics.Bitmap
import android.graphics.drawable.GradientDrawable
import android.text.Editable
import android.text.TextWatcher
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
import kotlin.math.roundToInt

/** One food on the plate while logging. Estimate already accounts for portion, weight and oil. */
class TrayItem(var name: String, var emoji: String, var foodId: String?, var est: Est, var source: String,
               var multiplier: Float = 1f, var grams: Int? = null, var oil: Int = 0)

/**
 * Meal logging: photo(s) first or straight to a food. Photos are kept with the meal; without an API key
 * the user picks the dish (suggestions are ranked by time of day, history and likes). With a key, the
 * optional AI estimate reads all photos together and pre-fills the plate.
 */
object LogFlow {

    fun openChooser(a: MainActivity, meal: MealType? = null) {
        val p = a.pal
        val col = vcol(a)
        var handle: Sheet.Handle? = null
        val row = hrow(a)
        fun big(label: String, icon: IconKind, color: Int, go: () -> Unit) {
            val b = PrimaryButton(a, label, icon, color, tonal = color != p.coral)
            b.onClick = { handle?.dismiss(); go() }
            row.addView(b, LinearLayout.LayoutParams(0, dp(a, 56), 1f).apply { marginEnd = dp(a, 8) })
        }
        big("Snap", IconKind.CAMERA, p.coral) { startWithCamera(a, meal) }
        big("Photo", IconKind.IMAGE, p.sky) { a.pickPhoto { path -> open(a, listOfNotNull(path), meal) } }
        big("Search", IconKind.SEARCH, p.plum) { open(a, emptyList(), meal) }
        col.add(row)
        col.add(text(a, TextStyle.CAPTION, p.inkSoft, "Take more than one photo from different angles for a better estimate."), 10)

        val person = Store.person(com.raiyan.caltrack.Flavor.ME)
        val recents = Store.recentFoods(person.id, 8)
        if (recents.isNotEmpty()) {
            col.add(sectionTitle(a, "Again?"))
            val flow = ChipFlow(a, multi = false, accent = p.coral)
            flow.setItems(recents.map { "${it.emoji} ${it.name}" })
            flow.onChange = { sel ->
                val e = recents[sel.firstOrNull() ?: 0]
                handle?.dismiss()
                relog(a, e)
            }
            col.add(flow)
        }
        col.add(sectionTitle(a, "Or just a number"))
        val quick = hrow(a)
        val kcalField = field(a, "kcal", number = true)
        quick.addView(kcalField, lpWeight())
        val add = PrimaryButton(a, "Add", IconKind.PLUS, p.ink, tonal = true)
        add.onClick = {
            val k = kcalField.intOr(0)
            if (k <= 0) kcalField.shake() else {
                val now = System.currentTimeMillis()
                Store.addLog(LogEntry(personId = person.id, timeMillis = now, meal = meal ?: Estimate.mealAt(now), foodId = null,
                    name = "Quick add", emoji = "⚡", grams = 0, kcal = k, source = "manual", bought = false))
                handle?.dismiss(); Snack.show(a, "Added $k kcal", "⚡")
            }
        }
        quick.addView(add, LinearLayout.LayoutParams(-2, dp(a, 52)).apply { marginStart = dp(a, 8) })
        col.add(quick)
        handle = Sheet.show(a, col, "Log a meal")
    }

    fun startWithCamera(a: MainActivity, meal: MealType? = null) = a.takePhoto { path ->
        if (path != null) open(a, listOf(path), meal) else open(a, emptyList(), meal)
    }

    private fun relog(a: MainActivity, e: LogEntry) {
        val now = System.currentTimeMillis()
        val copy = e.copy(id = newId(), timeMillis = now, meal = Estimate.mealAt(now), photoPaths = emptyList(), personId = com.raiyan.caltrack.Flavor.ME)
        Store.addLog(copy)
        Snack.show(a, "${copy.name} logged · ${copy.kcal} kcal", copy.emoji)
    }

    /** Open the logging screen. */
    fun open(a: MainActivity, photos: List<String>, meal: MealType?, food: Food? = null) {
        a.nav.push(LogScreen(a, photos.toMutableList(), meal ?: Estimate.mealAt(System.currentTimeMillis())).also {
            if (food != null) it.post { it.choosePortion(food) }
        })
    }
}

class LogScreen(private val a: MainActivity, private val photos: MutableList<String>, private var meal: MealType) : FrameLayout(a) {
    private val p = a.pal
    private val tray = mutableListOf<TrayItem>()
    private val people = Store.people
    private var who = setOf(com.raiyan.caltrack.Flavor.ME)
    private var boughtOut = false
    private val photoRow = hrow(a)
    private val trayCol = vcol(a)
    private val totalText = text(a, TextStyle.NUMBER_L, p.ink)
    private val rangeText = text(a, TextStyle.CAPTION, p.inkSoft)
    private val results = vcol(a)
    private val search = field(a, "Search 250+ foods: rice, dal, hilsa…")
    private var category: FoodCategory? = null
    private val aiCard = Card.tinted(a, p.plum, 0.10f)
    private val saveBtn = PrimaryButton(a, "Save meal", IconKind.CHECK, p.coral)
    private val priceField = field(a, "Price", number = true)
    // Search state (declared before init: init renders the first results).
    private val hitCache = HashMap<String, List<Hit>>()
    private var searchGen = 0
    private val searchRun = Runnable { startSearch() }

    init {
        val s = scaffold(a, "Log a meal", "Pick what's on the plate, then set the portion", back = true)
        addView(s.root, LayoutParams(-1, -1))
        val c = s.col

        // Photos
        c.add(sectionTitle(a, "Photos"))
        c.add(hscroll(a, photoRow))
        c.add(text(a, TextStyle.CAPTION, p.inkSoft, "Add a top-down shot and a side angle; they're saved with the meal."), 6)
        renderPhotos()

        // Optional AI
        c.add(aiCard, 12); renderAi()

        // Meal + who
        c.add(sectionTitle(a, "Which meal"))
        val meals = MealType.values().toList()
        c.add(SegmentedControl(a, meals.map { "${it.emoji} ${it.label}" }, meals.indexOf(meal)).apply { onSelect = { meal = meals[it] } })
        if (false) {
            c.add(sectionTitle(a, "Who ate it"))
            val opts = people.map { it.name } + "Both"
            val start = opts.indexOf(Store.activePerson.name).coerceAtLeast(0)
            c.add(SegmentedControl(a, opts, start).apply {
                onSelect = { i -> who = if (i == people.size) people.map { it.id }.toSet() else setOf(people[i].id) }
            })
        }

        // Plate / tray
        c.add(sectionTitle(a, "On the plate"))
        val trayCard = Card(a)
        trayCard.addView(trayCol)
        val totRow = hrow(a).apply { setPadding(0, dp(a, 10), 0, 0) }
        val tcol = vcol(a); tcol.addView(totalText); tcol.addView(rangeText)
        totRow.addView(tcol, lpWeight())
        trayCard.addView(totRow)
        c.add(trayCard)

        // Bought / ate out
        val outRow = hrow(a).apply { setPadding(0, dp(a, 12), 0, 0) }
        val outChip = Chip(a, "🛍️ Bought or ate out", p.sun)
        outChip.onCheckedChange = { boughtOut = it; priceField.visibility = if (it) View.VISIBLE else View.GONE; refreshPrice() }
        outRow.addView(outChip)
        outRow.gap(8)
        priceField.visibility = View.GONE
        outRow.addView(priceField, lpWeight())
        c.add(outRow)

        c.add(saveBtn, 16)
        saveBtn.onClick = { save() }
        (saveBtn.layoutParams as LinearLayout.LayoutParams).height = dp(a, 56)

        // Food search
        c.add(sectionTitle(a, if (photos.isEmpty()) "Find the food" else "What's in the photo?"))
        c.add(search)
        val cats = listOf<FoodCategory?>(null) + FoodCategory.values()
        val catFlow = ChipFlow(a, multi = false, accent = p.plum)
        catFlow.setItems(cats.map { if (it == null) "✨ For you" else "${it.emoji} ${it.label}" }, setOf(0))
        catFlow.onChange = { sel -> category = cats[sel.firstOrNull() ?: 0]; renderResults() }
        c.add(hscroll(a, LinearLayout(a).apply { addView(catFlow, LinearLayout.LayoutParams(dp(a, 1400), -2)) }), 10)
        c.add(results, 6)
        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, a: Int) {}
            override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) {}
            override fun afterTextChanged(e: Editable?) { renderResults(debounce = true) }
        })
        renderTray(); renderResults()
    }

    // ---------- photos ----------
    private fun renderPhotos() {
        photoRow.clear()
        val size = dp(a, 96)
        photos.forEachIndexed { i, path ->
            val iv = ImageView(a).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                clipToOutline = true
                background = pillBg(p.surfaceAlt, dpf(a, 18f))
                outlineProvider = android.view.ViewOutlineProvider.BACKGROUND
                contentDescription = "Meal photo ${i + 1}"
            }
            Bg.thumbInto(iv, path, 300)
            iv.pressable(0.95f) { confirmRemovePhoto(i) }
            photoRow.addView(iv, LinearLayout.LayoutParams(size, size).apply { marginEnd = dp(a, 10) })
            iv.popIn(i * 40L)
        }
        fun tile(icon: IconKind, label: String, go: () -> Unit) {
            val t = vcol(a).apply {
                gravity = Gravity.CENTER
                background = GradientDrawable().apply { cornerRadius = dpf(a, 18f); setColor(p.surface); setStroke(dp(a, 2), p.line) }
            }
            t.addView(IconView(a, icon, p.inkSoft), LinearLayout.LayoutParams(dp(a, 26), dp(a, 26)))
            t.addView(text(a, TextStyle.CAPTION, p.inkSoft, label).apply { gravity = Gravity.CENTER })
            t.pressable { go() }
            photoRow.addView(t, LinearLayout.LayoutParams(size, size).apply { marginEnd = dp(a, 10) })
        }
        tile(IconKind.CAMERA, if (photos.isEmpty()) "Take photo" else "Add angle") { a.takePhoto { it?.let { photos.add(it); renderPhotos(); renderAi() } } }
        tile(IconKind.IMAGE, "Gallery") { a.pickPhoto { it?.let { photos.add(it); renderPhotos(); renderAi() } } }
    }

    private fun confirmRemovePhoto(i: Int) {
        val col = vcol(a)
        var h: Sheet.Handle? = null
        val del = PrimaryButton(a, "Remove this photo", IconKind.TRASH, p.coral, tonal = true)
        del.onClick = { photos.removeAt(i); renderPhotos(); renderAi(); h?.dismiss() }
        col.add(del)
        h = Sheet.show(a, col, "Photo ${i + 1}")
    }

    // ---------- photo recognition ----------
    private var guesses: List<FoodGuess> = emptyList()
    private var guessedFor: List<String> = emptyList()
    private var recognising = false

    private fun renderAi() {
        aiCard.clear()
        aiCard.setOnTouchListener(null); aiCard.setOnClickListener(null); aiCard.isClickable = false
        aiCard.scaleX = 1f; aiCard.scaleY = 1f; aiCard.alpha = 1f
        val head = hrow(a)
        head.addView(IconView(a, IconKind.SPARKLE, p.plum), LinearLayout.LayoutParams(dp(a, 22), dp(a, 22)))
        head.gap(8)
        head.addView(text(a, TextStyle.BODY_STRONG, p.ink, "Photo recognition"), lpWeight())
        aiCard.addView(head)
        if (photos.isEmpty()) {
            aiCard.addView(text(a, TextStyle.CAPTION, p.inkSoft, "Take a photo and I'll suggest the dish, on the phone and offline."), lpMatch(4, a)); return
        }
        if (!com.raiyan.caltrack.ml.FoodModel.ready(a)) {
            aiCard.addView(text(a, TextStyle.CAPTION, p.inkSoft,
                "Recognise dishes on the phone, free and offline. It needs a one-time download of ${com.raiyan.caltrack.ml.FoodModel.SIZE_MB} MB."), lpMatch(4, a))
            val get = PrimaryButton(a, "Get photo recognition", IconKind.SPARKLE, p.plum)
            aiCard.addView(get, LinearLayout.LayoutParams(-1, dp(a, 52)).apply { topMargin = dp(a, 10) })
            val status = text(a, TextStyle.CAPTION, p.inkSoft, "")
            aiCard.addView(status, lpMatch(6, a))
            get.onClick = {
                get.setLoading(true)
                com.raiyan.caltrack.ml.FoodModel.download(a, { pct -> if (isAttachedToWindow) status.text = "Downloading… $pct%" }) { err ->
                    if (!isAttachedToWindow) return@download
                    get.setLoading(false)
                    if (err != null) { status.text = err; aiCard.shake() } else renderAi()
                }
            }
            claudeButton()
            return
        }
        if (guessedFor != photos.toList() && !recognising) {
            recognising = true
            val forPhotos = photos.toList()
            aiCard.addView(text(a, TextStyle.CAPTION, p.inkSoft, "Looking at the photo…"), lpMatch(4, a))
            com.raiyan.caltrack.ml.FoodModel.recognise(a, forPhotos) { list, err ->
                recognising = false
                if (!isAttachedToWindow) return@recognise
                guesses = list; guessedFor = forPhotos
                if (err != null) Snack.show(a, err, "🤔")
                renderAi()
            }
            claudeButton()
            return
        }
        if (guesses.isEmpty()) {
            aiCard.addView(text(a, TextStyle.CAPTION, p.inkSoft, "I couldn't tell what this is. Pick it below."), lpMatch(4, a))
        } else {
            aiCard.addView(text(a, TextStyle.CAPTION, p.inkSoft, "Is it one of these? Tap it, then set the amount."), lpMatch(4, a))
            guesses.forEach { g ->
                val row = hrow(a).apply { setPadding(0, dp(a, 10), 0, dp(a, 10)) }
                row.addView(text(a, TextStyle.BODY, p.ink, g.dish.emoji))
                row.gap(10)
                row.addView(text(a, TextStyle.BODY_STRONG, p.ink, g.food().name).apply { maxLines = 2 }, lpWeight())
                row.addView(text(a, TextStyle.CAPTION, p.inkSoft, FoodGuesses.percent(g.confidence)))
                row.contentDescription = "${g.food().name}, ${FoodGuesses.percent(g.confidence)} sure"
                row.pressable(0.97f) { choosePortion(g.food()) }
                aiCard.addView(row, lpMatch(2, a))
            }
        }
        claudeButton()
    }

    /** The optional Claude estimate, only with the person's own API key. */
    private fun claudeButton() {
        if (!(Store.settings.aiEnabled && Secrets.hasApiKey(a)) || photos.isEmpty()) return
        val grams = field(a, "Total weight in grams (optional)", number = true)
        aiCard.addView(grams, lpMatch(10, a))
        val btn = PrimaryButton(a, "Estimate with Claude", IconKind.SPARKLE, p.plum, tonal = true)
        aiCard.addView(btn, LinearLayout.LayoutParams(-1, dp(a, 52)).apply { topMargin = dp(a, 10) })
        btn.onClick = {
            btn.setLoading(true)
            Vision.estimate(a, photos.toList(), grams.intOr(0).takeIf { it > 0 }, null) { r ->
                btn.setLoading(false)
                if (!r.ok) { Snack.show(a, r.error ?: "Couldn't read the photo", "😕"); aiCard.shake(); return@estimate }
                if (r.items.isEmpty()) { Snack.show(a, "No food spotted. Pick it below.", "🤔"); return@estimate }
                r.items.forEach { v ->
                    val f = v.matchId?.let { FoodDb.byId(it) }
                    val price = if (f != null && f.grams > 0) (f.priceBdt * v.grams.toFloat() / f.grams).roundToInt() else 0
                    tray.add(TrayItem(v.name, f?.emoji ?: "🍽️", f?.id,
                        Est(v.kcal, v.kcalLow, v.kcalHigh, v.protein, v.carbs, v.fat, f?.let { it.fiber * v.grams / maxOf(1, it.grams) } ?: 0f, price, v.grams),
                        "photo_ai", grams = v.grams))
                }
                renderTray()
                if (r.notes.isNotBlank()) Snack.show(a, r.notes.take(80), "✨")
                saveBtn.jelly()
            }
        }
    }

    // ---------- search ----------
    /** One result row, worked out off the main thread. */
    private class Hit(val food: Food, val warn: Boolean, val caption: String)

    private companion object {
        val SPACES = Regex("\\s+")

        /** Pure ranking over the (immutable) food database; safe on any thread. [person] is a copy. */
        fun ranked(q: String, category: FoodCategory?, meal: MealType, person: Person, recentIds: List<String>): List<Food> {
            val mealWords = when (meal) {
                MealType.BREAKFAST -> listOf("breakfast", "egg", "bread", "tea", "oats", "paratha", "ruti")
                MealType.SNACK -> listOf("snack", "fruit", "tea", "biscuit", "nuts")
                else -> listOf("rice", "curry", "dal", "fish", "chicken", "vegetable")
            }
            var list = FoodDb.foods.asSequence()
            category?.let { cat -> list = list.filter { it.category == cat } }
            if (q.isNotEmpty()) {
                val words = q.split(SPACES)
                return list.filter { f -> val t = lowerText(f); words.all { t.contains(it) } }
                    .sortedBy { f -> if (f.name.lowercase().startsWith(q)) 0 else 1 }.take(40).toList()
            }
            return list.map { f ->
                var s = 0.0
                val idx = recentIds.indexOf(f.id); if (idx >= 0) s += 6.0 - idx * 0.2
                val t = lowerText(f)
                if (mealWords.any { t.contains(it) } || f.category == FoodCategory.BREAKFAST && meal == MealType.BREAKFAST) s += 2.0
                s += Diet.likeHitsCached("f:" + f.id, t, person) * 1.5
                if (!Diet.fitsFood(f, person)) s -= 10.0
                f to s
            }.sortedByDescending { it.second }.map { it.first }.take(if (category == null) 24 else 60).toList()
        }

        private val lower = java.util.concurrent.ConcurrentHashMap<String, String>()
        private fun lowerText(f: Food): String = lower.getOrPut(f.id) { Diet.foodText(f).lowercase() }
    }

    private fun searchKey() = search.text.toString().trim().lowercase() + "|" + category + "|" + meal

    /** Shows cached results at once, otherwise ranks in the background (typing is debounced ~120 ms). */
    private fun renderResults(debounce: Boolean = false) {
        removeCallbacks(searchRun)
        val cached = hitCache[searchKey()]
        if (cached != null) { searchGen++; showResults(cached); return }
        if (debounce) postDelayed(searchRun, 120L) else startSearch()
    }

    private fun startSearch() {
        val key = searchKey()
        val q = search.text.toString().trim().lowercase()
        val cat = category; val m = meal
        val person = Store.person(com.raiyan.caltrack.Flavor.ME).copy()
        val recentIds = Store.recentFoods(person.id, 20).mapNotNull { it.foodId }
        val gen = ++searchGen
        Bg.run(this, {
            ranked(q, cat, m, person, recentIds).map { f ->
                val warn = !Diet.fitsFood(f, person)
                val cautions = Diet.cautions(f, person)
                Hit(f, warn, "${f.portion} · ${f.kcal} kcal" + when {
                    warn -> " · doesn't suit your diet"
                    cautions.isNotEmpty() -> " · go easy: " + cautions.take(2).joinToString()
                    else -> ""
                })
            }
        }) { hits ->
            if (hitCache.size > 60) hitCache.clear()
            hitCache[key] = hits
            if (gen == searchGen) showResults(hits)
        }
    }

    private var shown: List<Hit>? = null
    private var rowsGen = 0

    /** Rows are built a few per frame (the first screenful at once), so typing never stalls on a long list. */
    private fun showResults(list: List<Hit>) {
        if (list === shown) return
        shown = list
        val gen = ++rowsGen
        results.clear()
        if (list.isEmpty()) {
            results.add(text(a, TextStyle.BODY, p.inkSoft, "No match. Try another word, or use \"Or just a number\" from the + button."), 8)
            return
        }
        fun addRows(from: Int, n: Int) {
            if (gen != rowsGen) return
            val end = minOf(list.size, from + n)
            for (i in from until end) {
                val h = list[i]; val f = h.food
                results.add(listRow(a, f.emoji, f.name, h.caption, if (h.warn) p.inkSoft else p.coral,
                    trailing = IconView(a, IconKind.PLUS, p.coral).apply { layoutParams = LinearLayout.LayoutParams(dp(a, 22), dp(a, 22)) }) { choosePortion(f) })
            }
            if (end < list.size) results.postOnAnimation { addRows(end, 8) }
        }
        addRows(0, 10)
    }

    // ---------- portion ----------
    fun choosePortion(f: Food, existing: TrayItem? = null) {
        val col = vcol(a)
        var h: Sheet.Handle? = null
        var mult = existing?.multiplier ?: 1f
        var grams: Int? = existing?.grams
        var oil = existing?.oil ?: 1
        val big = CountUpText(a, TextStyle.NUMBER_XL, p.ink).apply { suffix = " kcal" }
        val range = text(a, TextStyle.CAPTION, p.inkSoft)
        val macros = text(a, TextStyle.CAPTION, p.inkSoft)
        fun update(anim: Boolean = true) {
            val e = Estimate.forFood(f, grams, mult, oil)
            big.setValue(e.kcal.toFloat(), anim)
            range.text = "Likely ${e.low}–${e.high} kcal" + if (grams != null) " (weighed, so the range is tight)" else " (weigh it to tighten this)"
            macros.text = "${e.grams} g · protein ${Fmt.one(e.protein)} g · carbs ${Fmt.one(e.carbs)} g · fat ${Fmt.one(e.fat)} g · ~${money(e.priceBdt)}"
        }
        col.add(text(a, TextStyle.CAPTION, p.inkSoft, "Standard portion: ${f.portion}"))
        col.add(big, 6); col.add(range); col.add(macros, 2)

        col.add(sectionTitle(a, "Portion"))
        val mults = listOf(0.5f, 0.75f, 1f, 1.5f, 2f)
        val gramsField = field(a, "Or type the weight in grams", grams?.toString() ?: "", number = true)
        val seg = SegmentedControl(a, mults.map { if (it == 1f) "1×" else "${Fmt.one(it).removeSuffix(".0")}×" },
            mults.indexOf(mult).let { if (it < 0) 2 else it })
        seg.onSelect = { i -> mult = mults[i]; grams = null; gramsField.setText(""); update() }
        col.add(seg)
        val gRow = hrow(a).apply { setPadding(0, dp(a, 10), 0, 0) }
        gRow.addView(IconView(a, IconKind.SCALE, p.sun), LinearLayout.LayoutParams(dp(a, 24), dp(a, 24)))
        gRow.gap(8)
        gRow.addView(gramsField, lpWeight())
        col.add(gRow)
        gramsField.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, a: Int) {}
            override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) {}
            override fun afterTextChanged(e: Editable?) { grams = e.toString().toIntOrNull()?.takeIf { it > 0 }; update() }
        })

        col.add(sectionTitle(a, "How oily"))
        col.add(SegmentedControl(a, listOf("Light", "Normal", "Oily"), oil).apply { onSelect = { oil = it; update() } })

        val add = PrimaryButton(a, if (existing == null) "Add to plate" else "Update", IconKind.CHECK, p.coral)
        add.onClick = {
            val e = Estimate.forFood(f, grams, mult, oil)
            if (existing != null) { existing.est = e; existing.multiplier = mult; existing.grams = grams; existing.oil = oil }
            else tray.add(TrayItem(f.name, f.emoji, f.id.takeUnless { FoodGuesses.isModelFood(it) }, e, if (FoodGuesses.isModelFood(f.id)) "photo_ml" else if (photos.isEmpty()) "pick" else "photo_pick", mult, grams, oil))
            renderTray(); h?.dismiss()
            saveBtn.jelly()
        }
        col.add(add, 18)
        (add.layoutParams as LinearLayout.LayoutParams).height = dp(a, 56)
        update(false)
        h = Sheet.show(a, col, "${f.emoji}  ${f.name}")
    }

    private fun editAiItem(t: TrayItem) {
        val col = vcol(a); var h: Sheet.Handle? = null
        val gramsField = field(a, "Weight in grams", t.est.grams.toString(), number = true)
        col.add(text(a, TextStyle.BODY, p.inkSoft, "Estimated from your photos. If you weighed it, type the grams and the calories rescale with a tighter range."))
        col.add(labelled(a, "Grams", gramsField))
        val ok = PrimaryButton(a, "Update", IconKind.CHECK, p.coral)
        ok.onClick = {
            val g = gramsField.intOr(t.est.grams)
            if (g > 0 && t.est.grams > 0) {
                val k = g.toFloat() / t.est.grams; val e = t.est
                val kcal = (e.kcal * k).roundToInt()
                t.est = Est(kcal, (kcal * 0.88f).roundToInt(), (kcal * 1.12f).roundToInt(), e.protein * k, e.carbs * k, e.fat * k, e.fiber * k, (e.priceBdt * k).roundToInt(), g)
                t.grams = g
            }
            renderTray(); h?.dismiss()
        }
        col.add(ok, 14)
        h = Sheet.show(a, col, "${t.emoji}  ${t.name}")
    }

    private fun renderTray() {
        trayCol.clear()
        if (tray.isEmpty()) {
            trayCol.add(text(a, TextStyle.BODY, p.inkSoft, "Nothing yet. Pick foods below" + if (photos.isNotEmpty()) " or use the photo estimate." else "."))
        }
        tray.forEachIndexed { i, t ->
            val del = IconButton(a, IconKind.CLOSE, "Remove ${t.name}", p.inkSoft, sizeDp = 40f)
            del.onClick = { tray.removeAt(i); renderTray() }
            val cap = "${t.est.grams} g" + (if (t.grams != null) " weighed" else "") + " · ${t.est.low}–${t.est.high} kcal" +
                (if (t.source == "photo_ai" || t.source == "photo_ml") " · from photo" else "")
            val row = listRow(a, t.emoji, "${t.name}  ·  ${t.est.kcal} kcal", cap, p.coral, del) {
                val f = t.foodId?.let { FoodDb.byId(it) }
                if (f != null && t.source != "photo_ai") choosePortion(f, t) else editAiItem(t)
            }
            trayCol.add(row)
            if (i == tray.lastIndex) row.popIn()
        }
        val k = tray.sumOf { it.est.kcal }; val lo = tray.sumOf { it.est.low }; val hi = tray.sumOf { it.est.high }
        totalText.text = "${Fmt.int(k.toFloat())} kcal"
        rangeText.text = if (tray.isEmpty()) "" else "Range ${Fmt.int(lo.toFloat())}–${Fmt.int(hi.toFloat())} kcal · protein ${Fmt.one(tray.sumOf { it.est.protein.toDouble() }.toFloat())} g"
        refreshPrice()
    }

    private fun refreshPrice() {
        if (boughtOut && priceField.text.isEmpty()) {
            val est = tray.sumOf { it.est.priceBdt }
            if (est > 0) priceField.hint = "Price, about ${money(est)}"
        }
    }

    private fun save() {
        if (tray.isEmpty()) { saveBtn.shake(); Snack.show(a, "Add at least one food first", "🍽️"); return }
        val now = System.currentTimeMillis()
        val time = if (Estimate.mealAt(now) == meal) now else Dates.at(Dates.today(), meal.hour)
        val typedPrice = priceField.intOr(-1)
        val autoTotal = tray.sumOf { it.est.priceBdt }.coerceAtLeast(1)
        who.forEach { pid ->
            tray.forEach { t ->
                val price = if (!boughtOut) 0 else if (typedPrice >= 0) (typedPrice * t.est.priceBdt.toFloat() / autoTotal / maxOf(1, who.size)).roundToInt() else t.est.priceBdt
                Store.addLog(LogEntry(personId = pid, timeMillis = time, meal = meal, foodId = t.foodId, name = t.name, emoji = t.emoji,
                    grams = t.est.grams, kcal = t.est.kcal, kcalLow = t.est.low, kcalHigh = t.est.high, protein = t.est.protein,
                    carbs = t.est.carbs, fat = t.est.fat, fiber = t.est.fiber, priceBdt = price, photoPaths = photos.toList(),
                    source = if (t.source == "photo_pick") "pick" else t.source, bought = boughtOut))
            }
        }
        saveBtn.hapticSuccess()
        val total = tray.sumOf { it.est.kcal }
        a.nav.pop()
        CheckBurst.play(a)
        Snack.show(a, "${meal.label} logged · $total kcal" + if (who.size > 1) " each" else "", tray.first().emoji)
        TodayScreen.celebrate(a)
    }
}
