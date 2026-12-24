package com.raiyan.caltrack.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import com.raiyan.caltrack.data.PoseAnim
import kotlin.random.Random

private fun Context.findActivity(): Activity? {
    var c: Context? = this
    while (c is ContextWrapper) { if (c is Activity) return c; c = c.baseContext }
    return null
}

/** Scrolling demo of every kit component with sample data (for eyeballing the kit). */
fun buildGallery(ctx: Context): View {
    Motion.sync(ctx)
    val pal = Theme.c(ctx)
    val act = ctx.findActivity()
    val root = FrameLayout(ctx).apply { setBackgroundColor(pal.bg) }
    val scroll = SpringScrollView(ctx).apply { isVerticalScrollBarEnabled = false; clipToPadding = false }
    val col = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(ctx, 18), dp(ctx, 16), dp(ctx, 18), dp(ctx, 120))
    }
    scroll.addView(col, FrameLayout.LayoutParams(-1, -2))
    root.addView(scroll, FrameLayout.LayoutParams(-1, -1))
    EdgeToEdge.applyInsets(col, top = true, bottom = true)

    fun lp(top: Int = 14) = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(ctx, top) }
    fun wrap(top: Int = 10, gravity: Int = Gravity.NO_GRAVITY) = LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(ctx, top); this.gravity = gravity }
    fun card(title: String, caption: String): Card {
        val c = Card(ctx)
        c.addView(text(ctx, TextStyle.TITLE, pal.ink, title))
        c.addView(text(ctx, TextStyle.CAPTION, pal.inkSoft, caption), lp(2))
        col.addView(c, lp(16))
        return c
    }
    fun flow() = ChipFlow(ctx).apply { hGap = dp(ctx, 8); vGap = dp(ctx, 8) }

    // ---- header ----
    col.addView(text(ctx, TextStyle.LABEL, pal.coral, "CALTRACK · UI KIT"))
    col.addView(text(ctx, TextStyle.DISPLAY, pal.ink, "Hello, Raiyan\n& Afra"), lp(4))
    col.addView(text(ctx, TextStyle.BODY, pal.inkSoft, "Every motion means something: feedback, continuity or attention."), lp(6))

    // ---- Pip ----
    val pipCard = card("Pip", "Tap Pip. Moods change face and tint; actions use squash & stretch.")
    val pip = MascotView(ctx)
    pipCard.addView(pip, wrap(8, Gravity.CENTER_HORIZONTAL).apply { width = dp(ctx, 200); height = dp(ctx, 250) })
    val moods = ChipFlow(ctx, multi = false, accent = pal.coral)
    moods.setItems(Mood.values().map { it.name.lowercase().replaceFirstChar { c -> c.uppercase() } }, setOf(0))
    moods.onChange = { s -> s.firstOrNull()?.let { pip.setMood(Mood.values()[it]) } }
    pipCard.addView(moods, lp(10))
    val acts = flow()
    val actions = listOf<Pair<String, () -> Unit>>(
        "Hop" to { pip.hop() }, "Cheer" to { pip.cheer() }, "Drink" to { pip.drink() },
        "Wave" to { pip.wave() }, "Nod" to { pip.nod() },
        "Say hi" to { pip.say("Lunch idea: lentil bowl, 520 kcal 🥗") },
        "Fill" to { pip.waterLevel = if (pip.waterLevel > 0f) 0f else 0.6f }
    )
    for ((label, fn) in actions) {
        val b = PrimaryButton(ctx, label, null, pal.coral, tonal = true)
        b.onClick = fn
        acts.addView(b, android.view.ViewGroup.LayoutParams(-2, dp(ctx, 48)))
    }
    pipCard.addView(acts, lp(8))

    // ---- rings ----
    val ringCard = card("Rings", "Calories, protein, water. Tap to randomise; >100% laps darker.")
    val rings = RingsView(ctx)
    rings.setRings(pal.coral, pal.mint, pal.sky)
    rings.setProgress(0, 0.72f); rings.setProgress(1, 1.18f); rings.setProgress(2, 0.45f)
    rings.setCenter(1460f, "kcal left")
    rings.onTap = {
        rings.setProgress(0, Random.nextFloat() * 1.4f); rings.setProgress(1, Random.nextFloat() * 1.4f); rings.setProgress(2, Random.nextFloat())
        rings.setCenter(Random.nextInt(200, 2200).toFloat(), "kcal left")
    }
    ringCard.addView(rings, wrap(10, Gravity.CENTER_HORIZONTAL))

    // ---- buttons ----
    val btnCard = card("Buttons", "Press for squish + overshoot. The camera button shows loading.")
    val snap = PrimaryButton(ctx, "Snap a meal", IconKind.CAMERA)
    snap.onClick = { snap.setLoading(true); snap.postDelayed({ snap.setLoading(false); snap.jelly() }, 1600L) }
    btnCard.addView(snap, lp(12))
    btnCard.addView(PrimaryButton(ctx, "Plan the week", IconKind.PLAN, pal.plum, tonal = true), lp(10))
    val icons = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
    listOf(IconKind.SEARCH to "Search", IconKind.EDIT to "Edit", IconKind.TRASH to "Delete", IconKind.SWAP to "Swap", IconKind.SETTINGS to "Settings").forEach { (k, d) ->
        icons.addView(IconButton(ctx, k, d), LinearLayout.LayoutParams(-2, -2).apply { rightMargin = dp(ctx, 6) })
    }
    btnCard.addView(icons, lp(12))

    // ---- chips & segmented ----
    val chipCard = card("Choices", "Dietary needs (multi) and whose plan (segmented).")
    val diet = ChipFlow(ctx, multi = true, accent = pal.mint)
    diet.setItems(listOf("🌱 Vegetarian", "🥛 Lactose-free", "🌾 Gluten-free", "🥜 No nuts", "🌶 Spicy ok", "🐟 Pescatarian", "🍫 Sweet tooth"), setOf(0, 3))
    diet.onChange = { s -> act?.let { a -> Snack.show(a, "${s.size} preferences", "🥗") } }
    chipCard.addView(diet, lp(10))
    val seg = SegmentedControl(ctx, listOf("Raiyan", "Both", "Afra"), 1)
    seg.onSelect = { i -> seg.jelly(0.4f); pip.setMood(if (i == 1) Mood.HAPPY else Mood.PROUD) }
    chipCard.addView(seg, lp(12))

    // ---- progress + stats ----
    val statCard = card("Today", "Progress bars with target markers and counting stat tiles.")
    val pb1 = ProgressBarView(ctx, pal.coral).apply { target = 0.85f }
    val pb2 = ProgressBarView(ctx, pal.sun).apply { target = 0.7f }
    statCard.addView(text(ctx, TextStyle.CAPTION, pal.inkSoft, "Calories"), lp(12)); statCard.addView(pb1, lp(4))
    statCard.addView(text(ctx, TextStyle.CAPTION, pal.inkSoft, "Food budget"), lp(10)); statCard.addView(pb2, lp(4))
    pb1.setProgress(0.62f); pb2.setProgress(1.08f)
    val tiles = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
    val t1 = StatTile(ctx, "Spent", pal.sun).apply { setValue(18.4f, "", { Fmt.money(it) }); setDelta("−$3.10 vs avg", true) }
    val t2 = StatTile(ctx, "Protein", pal.mint).apply { setValue(86f, " g"); setDelta("+12 g", true) }
    tiles.addView(t1, LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = dp(ctx, 6) })
    tiles.addView(t2, LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = dp(ctx, 6) })
    statCard.addView(tiles, lp(14))

    // ---- water ----
    val waterCard = card("Water", "Tap +250 ml: drops fall in and the surface sloshes.")
    val waterRow = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
    val glass = WaterGlassView(ctx)
    glass.setLevel(0.35f, animate = false)
    val waterNum = CountUpText(ctx, TextStyle.NUMBER_L).apply { suffix = " ml"; setValue(875f, false) }
    val waterSide = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
    waterSide.addView(waterNum)
    waterSide.addView(text(ctx, TextStyle.CAPTION, pal.inkSoft, "of 2,500 ml"))
    val add = PrimaryButton(ctx, "+250 ml", IconKind.WATER, pal.sky)
    add.onClick = {
        val nl = (glass.levelValue + 0.1f).let { if (it > 1.001f) 0f else it }
        glass.setLevel(nl); waterNum.setValue(nl * 2500f)
        if (nl >= 1f && act != null) { ConfettiView.burstFrom(act, glass); Snack.show(act, "Hydration goal hit!", "💧") }
    }
    waterSide.addView(add, wrap(12))
    waterRow.addView(glass)
    waterRow.addView(waterSide, LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = dp(ctx, 16) })
    waterCard.addView(waterRow, lp(10))

    // ---- stick figure ----
    val moveCard = card("Move", "Jumping jacks. Tap the figure to pause; ghost shows the last key frame.")
    val jj = PoseAnim(1100, listOf(
        floatArrayOf(50f, 18f, 50f, 28f, 43f, 42f, 41f, 55f, 57f, 42f, 59f, 55f, 50f, 58f, 47f, 75f, 46f, 92f, 53f, 75f, 54f, 92f),
        floatArrayOf(50f, 15f, 50f, 25f, 38f, 15f, 32f, 4f, 62f, 15f, 68f, 4f, 50f, 55f, 41f, 73f, 34f, 92f, 59f, 73f, 66f, 92f)
    ))
    val fig = StickFigureView(ctx, jj, pal.plum)
    fig.pressable(0.96f) { fig.toggle() }
    fig.contentDescription = "Jumping jacks demo, tap to pause"
    moveCard.addView(fig, wrap(6, Gravity.CENTER_HORIZONTAL).apply { width = dp(ctx, 180); height = dp(ctx, 180) })

    // ---- charts ----
    val days = listOf("M", "T", "W", "T", "F", "S", "S")
    val lineCard = card("Calories, 2 weeks", "Drag across to scrub. Coral = Raiyan, rose = Afra.")
    val line = LineChartView(ctx)
    val l14 = (1..14).map { "${it}" }
    line.seriesNames = listOf("R", "A")
    line.setData(
        listOf(listOf(2100f, 1980f, 2250f, 1900f, 1850f, 2400f, 2050f, 1950f, 1880f, 1990f, 1820f, 1790f, 2150f, 1860f),
            listOf(1700f, 1650f, 1800f, 1580f, 1620f, 1900f, 1700f, 1600f, 1550f, 1640f, 1500f, 1520f, 1750f, 1560f)),
        l14, listOf(pal.coral, pal.rose)
    )
    lineCard.addView(line, lp(10).apply { height = dp(ctx, 200) })

    val barCard = card("Food spend", "Daily spend vs goal; today highlighted. Tap a bar.")
    val bars = BarChartView(ctx)
    bars.valueFormat = { Fmt.money(it) }
    bars.setData(listOf(listOf(14f, 22f, 9f, 31f, 18f, 26f, 12f)), days, listOf(pal.sun), goal = 20f, highlight = 6)
    barCard.addView(bars, lp(10).apply { height = dp(ctx, 190) })

    val scCard = card("Money vs calories", "Each dot is a day. Trend line + correlation r.")
    val sc = ScatterView(ctx)
    sc.xFormat = { Fmt.money(it) }; sc.yFormat = { Fmt.int(it) + " kcal" }
    sc.setData(listOf(9f, 12f, 14f, 18f, 22f, 26f, 31f, 16f, 20f, 11f), listOf(1650f, 1720f, 1800f, 1900f, 2050f, 2150f, 2400f, 1850f, 1980f, 1700f),
        (1..10).map { "Day $it" }, "spent", "kcal")
    scCard.addView(sc, lp(10).apply { height = dp(ctx, 210) })

    val donutCard = card("Macros", "Protein · carbs · fat split for today.")
    val donutRow = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
    val donut = DonutView(ctx)
    donut.setData(listOf(30f, 45f, 25f), listOf(pal.mint, pal.sun, pal.plum))
    donut.setCenter("1,840", "kcal")
    donutRow.addView(donut, LinearLayout.LayoutParams(dp(ctx, 150), dp(ctx, 150)))
    val legend = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
    listOf(Triple("Protein", "30%", pal.mint), Triple("Carbs", "45%", pal.sun), Triple("Fat", "25%", pal.plum)).forEach { (n, v, c) ->
        val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        row.addView(View(ctx).apply { background = android.graphics.drawable.GradientDrawable().apply { cornerRadius = dpf(ctx, 4f); setColor(c) } }, LinearLayout.LayoutParams(dp(ctx, 12), dp(ctx, 12)))
        row.addView(text(ctx, TextStyle.BODY_STRONG, pal.ink, "  $n  "))
        row.addView(text(ctx, TextStyle.NUMBER, pal.inkSoft, v))
        legend.addView(row, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(ctx, 6) })
    }
    donutRow.addView(legend, LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = dp(ctx, 18) })
    donutCard.addView(donutRow, lp(10))

    // ---- icons ----
    val iconCard = card("Icons", "Path-drawn, 24-unit grid.")
    val grid = flow()
    for (k in IconKind.values()) {
        val cell = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; setPadding(dp(ctx, 4), dp(ctx, 6), dp(ctx, 4), dp(ctx, 6)) }
        cell.addView(IconView(ctx, k, pal.ink, 26f))
        cell.addView(text(ctx, TextStyle.CAPTION, pal.inkSoft, k.name.lowercase().replace('_', ' ')).apply { textSize = 9f })
        grid.addView(cell, android.view.ViewGroup.LayoutParams(dp(ctx, 60), -2))
    }
    iconCard.addView(grid, lp(10))

    // ---- overlays ----
    val ovCard = card("Overlays & feedback", "Sheet, snack, confetti, error shake, success jelly.")
    val ov = flow()
    fun ovBtn(label: String, color: Int, fn: (View) -> Unit) {
        val b = PrimaryButton(ctx, label, null, color, tonal = true)
        b.onClick = { fn(b) }
        ov.addView(b, android.view.ViewGroup.LayoutParams(-2, dp(ctx, 48)))
    }
    ovBtn("Sheet", pal.plum) {
        if (act != null) {
            val body = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
            body.addView(text(ctx, TextStyle.BODY, pal.inkSoft, "Drag me down, tap outside or press back."))
            val pick = ChipFlow(ctx, multi = false, accent = pal.coral).apply { setItems(listOf("Breakfast", "Lunch", "Dinner", "Snack"), setOf(1)) }
            body.addView(pick, lp(12))
            for (i in 1..12) body.addView(text(ctx, TextStyle.BODY_STRONG, pal.ink, "Food item $i · ${120 + i * 35} kcal"), lp(14))
            lateinit var h: Sheet.Handle
            val done = PrimaryButton(ctx, "Done", IconKind.CHECK)
            done.onClick = { h.dismiss(); Snack.show(act, "Saved", "✅") }
            body.addView(done, lp(18))
            h = Sheet.show(act, body, "Log a meal")
        }
    }
    ovBtn("Snack", pal.ink) { act?.let { a -> Snack.show(a, "Breakfast logged · 420 kcal", "🍳") } }
    ovBtn("Confetti", pal.coral) { v -> act?.let { a -> ConfettiView.burstFrom(a, v) } }
    ovBtn("Shake", pal.rose) { v -> v.shake() }
    ovBtn("Jelly", pal.mint) { v -> v.jelly() }
    ovCard.addView(ov, lp(10))

    // ---- motion kit v2 ----
    val odoCard = card("Odometer", "Each digit rolls on its own spring, in the direction the number moved.")
    val odo = OdometerText(ctx, TextStyle.NUMBER_XL, pal.ink).apply { suffix = " kcal"; setValue(1460, animate = false) }
    odoCard.addView(odo, wrap(10))
    val odoRow = flow()
    listOf("+ 85" to 85, "+ 420" to 420, "− 250" to -250, "Random" to 0).forEach { (l, d) ->
        val b = PrimaryButton(ctx, l, null, pal.coral, tonal = true)
        b.onClick = { odo.setValue(if (d == 0) Random.nextInt(0, 3200) else (odo.value + d).coerceAtLeast(0)) }
        odoRow.addView(b, android.view.ViewGroup.LayoutParams(-2, dp(ctx, 48)))
    }
    odoCard.addView(odoRow, lp(8))

    val swipeCard = card("Swipe to delete", "Drag a row left. Past the line it commits; a short swipe leaves Delete open. Undo puts it back.")
    listOf("🥣  Oat porridge · 320 kcal", "🍌  Banana · 105 kcal", "🧃  Orange juice · 110 kcal").forEach { label ->
        val rowCard = Card(ctx, pal.surfaceAlt, radiusDp = 18f, elevated = false, padDp = 16f)
        rowCard.addView(text(ctx, TextStyle.BODY_STRONG, pal.ink, label))
        rowCard.pressable(0.98f) { act?.let { a -> Snack.show(a, "Tapped $label", "") } }
        lateinit var row: SwipeRow
        row = SwipeRow(ctx, rowCard) {
            act?.let { a -> Snack.show(a, "Removed", "🗑️", "Undo") { row.restore() } }
        }
        row.radiusDp = 18f
        swipeCard.addView(row, lp(10))
    }

    val doneCard = card("Saved!", "CheckBurst after a save. Shimmer skeleton while something loads.")
    val doneRow = flow()
    val skel = Shimmer.skeleton(ctx, 2)
    val save = PrimaryButton(ctx, "Save meal", IconKind.CHECK, pal.mint)
    save.onClick = { act?.let { a -> CheckBurst.play(a, save) } }
    doneRow.addView(save, android.view.ViewGroup.LayoutParams(-2, dp(ctx, 56)))
    val load = PrimaryButton(ctx, "Toggle loading", null, pal.sky, tonal = true)
    load.onClick = { skel.visibility = if (skel.visibility == View.VISIBLE) View.GONE else View.VISIBLE }
    doneRow.addView(load, android.view.ViewGroup.LayoutParams(-2, dp(ctx, 56)))
    doneCard.addView(doneRow, lp(10))
    doneCard.addView(skel, lp(14))

    val pagerCard = card("Step pager", "Swipe or tap Next. The dot stretches like a worm as you travel.")
    val pages = listOf(
        Triple("📸", "Snap your plate", "Add more angles or type a weight for a closer estimate."),
        Triple("🥗", "Plan for two", "Lactose-free and gut-gentle swaps; dislikes never planned."),
        Triple("💧", "Sip on schedule", "Pip nudges you when it's time for water.")
    ).map { (e, t, b) ->
        LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(ctx, 8), dp(ctx, 12), dp(ctx, 8), dp(ctx, 4))
            addView(text(ctx, TextStyle.DISPLAY, pal.ink, e))
            addView(text(ctx, TextStyle.TITLE, pal.ink, t), LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(ctx, 6) })
            addView(text(ctx, TextStyle.BODY, pal.inkSoft, b).apply { gravity = Gravity.CENTER }, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(ctx, 4) })
        }
    }
    val pager = StepPager(ctx, pages)
    pagerCard.addView(pager, lp(6))
    val pagerBtns = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
    val back = PrimaryButton(ctx, "Back", null, pal.ink, tonal = true).apply { onClick = { pager.prev() } }
    val next = PrimaryButton(ctx, "Next", IconKind.CHEVRON_RIGHT, pal.coral).apply { onClick = { if (!pager.next()) act?.let { a -> CheckBurst.play(a, this) } } }
    pager.onPageChanged = { i -> next.label = if (i == pager.pageCount - 1) "Start" else "Next" }
    pagerBtns.addView(back, LinearLayout.LayoutParams(0, dp(ctx, 52), 1f).apply { rightMargin = dp(ctx, 6) })
    pagerBtns.addView(next, LinearLayout.LayoutParams(0, dp(ctx, 52), 1f).apply { leftMargin = dp(ctx, 6) })
    pagerCard.addView(pagerBtns, lp(8))

    val morphCard = card("Container transform", "Tap a tile: it grows into its screen. Back shrinks it home.")
    val host = FrameLayout(ctx).apply { clipChildren = true; setBackgroundColor(pal.surfaceAlt) }
    host.outlineProvider = android.view.ViewOutlineProvider.BACKGROUND
    host.background = android.graphics.drawable.GradientDrawable().apply { cornerRadius = dpf(ctx, 18f); setColor(pal.surfaceAlt) }
    host.clipToOutline = true
    val mini = Navigator(host)
    val tilesRow = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; setPadding(dp(ctx, 12), dp(ctx, 12), dp(ctx, 12), dp(ctx, 12)) }
    listOf(Triple("Breakfast", "420 kcal", pal.sun), Triple("Lunch", "610 kcal", pal.mint)).forEachIndexed { i, (n, k, c) ->
        val tile = Card(ctx, blend(pal.surface, c, 0.18f), radiusDp = Theme.R_CARD, elevated = false, padDp = 14f)
        tile.addView(text(ctx, TextStyle.SUBTITLE, pal.ink, n))
        tile.addView(text(ctx, TextStyle.NUMBER, pal.inkSoft, k))
        tile.pressable(0.97f) {
            val detail = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL; setBackgroundColor(blend(pal.surface, c, 0.18f))
                setPadding(dp(ctx, 18), dp(ctx, 16), dp(ctx, 18), dp(ctx, 16))
                addView(text(ctx, TextStyle.HEADLINE, pal.ink, n))
                addView(text(ctx, TextStyle.BODY, pal.inkSoft, "$k · tap Back to shrink into the tile again."), LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(ctx, 6) })
                val b = PrimaryButton(ctx, "Back", IconKind.BACK, pal.ink, tonal = true)
                b.onClick = { mini.pop() }
                addView(b, LinearLayout.LayoutParams(-2, dp(ctx, 48)).apply { topMargin = dp(ctx, 14) })
            }
            mini.push(detail, Transition.CONTAINER, origin = tile)
        }
        tilesRow.addView(tile, LinearLayout.LayoutParams(0, dp(ctx, 150), 1f).apply { if (i == 0) rightMargin = dp(ctx, 6) else leftMargin = dp(ctx, 6) })
    }
    mini.replaceRoot(tilesRow, Transition.NONE)
    morphCard.addView(host, lp(10).apply { height = dp(ctx, 240) })

    // ---- bottom nav ----
    val nav = BottomNav(ctx, listOf(NavTab(IconKind.HOME, "Today"), NavTab(IconKind.PLAN, "Plan"), NavTab(IconKind.CHART, "Insights"), NavTab(IconKind.RUN, "Move")))
    nav.onSelect = { i -> act?.let { a -> Snack.show(a, listOf("Today", "Plan", "Insights", "Move")[i], "") } }
    nav.onCenter = { pip.cheer() }
    nav.setOnApplyWindowInsetsListener { _, insets -> nav.setBottomInset(EdgeToEdge.bars(insets).bottom); insets }
    root.addView(nav, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))

    col.post { col.staggerIn(55L) }
    return root
}
