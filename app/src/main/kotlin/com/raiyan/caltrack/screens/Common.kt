package com.raiyan.caltrack.screens

import android.app.Activity
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.raiyan.caltrack.MainActivity
import com.raiyan.caltrack.engine.Person
import com.raiyan.caltrack.engine.Store
import com.raiyan.caltrack.ui.*

/** Shortcuts used by every screen. Screens are plain Views built in code. */
val Context.pal: Palette get() = Theme.c(this)
val Context.main: MainActivity get() = this as MainActivity

fun Context.personColor(p: Person): Int = if (p.colorIndex % 2 == 0) pal.teal else pal.rose

fun money(v: Int): String = Store.settings.currencySymbol + Fmt.int(v.toFloat())

fun lpMatch(top: Int = 0, ctx: Context? = null): LinearLayout.LayoutParams =
    LinearLayout.LayoutParams(-1, -2).apply { if (ctx != null) topMargin = dp(ctx, top) }

fun lpWrap(ctx: Context, top: Int = 0, start: Int = 0, gravity: Int = -1): LinearLayout.LayoutParams =
    LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(ctx, top); marginStart = dp(ctx, start); if (gravity >= 0) this.gravity = gravity }

fun lpWeight(w: Float = 1f): LinearLayout.LayoutParams = LinearLayout.LayoutParams(0, -2, w)

fun vcol(ctx: Context): LinearLayout = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
fun hrow(ctx: Context, gravity: Int = Gravity.CENTER_VERTICAL): LinearLayout =
    LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; this.gravity = gravity }

fun LinearLayout.add(v: View, top: Int = 0): View { addView(v, lpMatch(top, context)); return v }
fun LinearLayout.addWrap(v: View, top: Int = 0, start: Int = 0): View { addView(v, lpWrap(context, top, start)); return v }
fun LinearLayout.gap(dpV: Int) { addView(View(context), LinearLayout.LayoutParams(dp(context, dpV), dp(context, dpV))) }
fun LinearLayout.spacer() { addView(View(context), LinearLayout.LayoutParams(0, 1, 1f)) }

/**
 * Keeps a view in sync with the Store while it's on screen. Calls [refresh] when attached (only if the Store changed
 * since the last refresh), then at most once per frame however many changes arrive (a sync applies several at once).
 * A failing refresh is logged, never fatal.
 */
fun View.bindStore(refresh: () -> Unit): () -> Unit {
    var seen = -1L
    var at = 0L
    var queued = false
    val view = this
    fun runNow(force: Boolean = false) {
        queued = false
        val t0 = android.os.SystemClock.uptimeMillis()
        // Time-based bits (suggestions, "synced 2 min ago") still refresh when coming back after a while.
        if (!view.isAttachedToWindow || (!force && seen == Store.version && t0 - at < 30_000L)) return
        seen = Store.version; at = t0
        runCatching(refresh).onFailure { android.util.Log.e("CalTrack", "screen refresh failed", it) }
        val ms = android.os.SystemClock.uptimeMillis() - t0
        if (ms > 32) android.util.Log.w("CalTrack", "slow refresh ${ms}ms in ${refresh.javaClass.name.substringAfterLast('.').substringBefore('$')}")
    }
    val tick = Runnable { runNow(force = false) }
    val l: () -> Unit = { if (!queued && view.isAttachedToWindow) { queued = true; view.postOnAnimation(tick) } }
    addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
        override fun onViewAttachedToWindow(v: View) { Store.addListener(l); runNow() }
        override fun onViewDetachedFromWindow(v: View) { Store.removeListener(l); v.removeCallbacks(tick); queued = false }
    })
    // Forces one refresh on the next frame (for changes that aren't Store changes, e.g. a background result).
    return { if (view.isAttachedToWindow) view.postOnAnimation { runNow(force = true) } }
}

/** A scrolling screen with a large title. Returns (root, column). */
class ScreenScaffold(val root: FrameLayout, val scroll: ScrollView, val col: LinearLayout, val header: LinearLayout)

fun scaffold(ctx: Context, title: String, subtitle: String? = null, back: Boolean = false, trailing: View? = null): ScreenScaffold {
    val p = ctx.pal
    val root = FrameLayout(ctx).apply { setBackgroundColor(p.bg) }
    val scroll = SpringScrollView(ctx).apply { isVerticalScrollBarEnabled = false; clipToPadding = false; overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS }
    val col = vcol(ctx).apply { val h = dp(ctx, 20); setPadding(h, dp(ctx, 8), h, dp(ctx, 140)) }
    val header = hrow(ctx)
    if (back) {
        header.addView(IconButton(ctx, IconKind.BACK, "Back").apply { onClick = { (ctx as Activity).onBackPressed() } })
        header.gap(8)
    }
    val titles = vcol(ctx)
    titles.addView(text(ctx, if (back) TextStyle.TITLE else TextStyle.HEADLINE, p.ink, title))
    if (subtitle != null) titles.addView(text(ctx, TextStyle.CAPTION, p.inkSoft, subtitle))
    header.addView(titles, lpWeight())
    if (trailing != null) header.addView(trailing)
    col.add(header)
    scroll.addView(col, FrameLayout.LayoutParams(-1, -2))
    root.addView(scroll, FrameLayout.LayoutParams(-1, -1))
    EdgeToEdge.applyInsets(scroll, top = true, bottom = false)
    return ScreenScaffold(root, scroll, col, header)
}

fun sectionTitle(ctx: Context, title: String, action: String? = null, onAction: (() -> Unit)? = null): View {
    val row = hrow(ctx)
    row.addView(text(ctx, TextStyle.SUBTITLE, ctx.pal.ink, title), lpWeight())
    if (action != null) {
        val a = text(ctx, TextStyle.BODY_STRONG, ctx.pal.coral, action).apply {
            setPadding(dp(ctx, 10), dp(ctx, 10), 0, dp(ctx, 10))
        }
        a.pressable { onAction?.invoke() }
        row.addView(a)
    }
    row.setPadding(0, dp(ctx, 22), 0, dp(ctx, 6))
    return row
}

fun pillBg(color: Int, radius: Float): GradientDrawable = GradientDrawable().apply { setColor(color); cornerRadius = radius }

/** Small rounded label, e.g. "320 kcal". */
fun badge(ctx: Context, label: String, color: Int): TextView = text(ctx, TextStyle.NUMBER_SM, color, label).apply {
    background = pillBg(withAlpha(color, 0.12f), dpf(ctx, 10f))
    setPadding(dp(ctx, 8), dp(ctx, 3), dp(ctx, 8), dp(ctx, 3))
}

fun emojiBubble(ctx: Context, emoji: String, tint: Int, sizeDp: Int = 44): TextView = TextView(ctx).apply {
    text = emoji; textSize = sizeDp * 0.45f; gravity = Gravity.CENTER
    background = pillBg(withAlpha(tint, 0.14f), dpf(ctx, sizeDp / 2f))
    layoutParams = LinearLayout.LayoutParams(dp(ctx, sizeDp), dp(ctx, sizeDp))
}

/** A plain list row: emoji bubble, title + caption, trailing view. */
fun listRow(ctx: Context, emoji: String, title: String, caption: String?, tint: Int, trailing: View? = null, onClick: (() -> Unit)? = null): LinearLayout {
    val row = hrow(ctx).apply { setPadding(0, dp(ctx, 8), 0, dp(ctx, 8)); minimumHeight = dp(ctx, 56) }
    row.addView(emojiBubble(ctx, emoji, tint))
    val t = vcol(ctx).apply { setPadding(dp(ctx, 12), 0, dp(ctx, 8), 0) }
    t.addView(text(ctx, TextStyle.BODY_STRONG, ctx.pal.ink, title).apply { maxLines = 2 })
    if (!caption.isNullOrEmpty()) t.addView(text(ctx, TextStyle.CAPTION, ctx.pal.inkSoft, caption).apply { maxLines = 2 })
    row.addView(t, lpWeight())
    if (trailing != null) row.addView(trailing)
    if (onClick != null) row.pressable(0.97f) { onClick() }
    return row
}

fun divider(ctx: Context): View = View(ctx).apply {
    setBackgroundColor(ctx.pal.line)
    layoutParams = LinearLayout.LayoutParams(-1, maxOf(1, dp(ctx, 1) / 2)).apply { topMargin = dp(ctx, 2); bottomMargin = dp(ctx, 2) }
}

fun hscroll(ctx: Context, content: LinearLayout): HorizontalScrollView = HorizontalScrollView(ctx).apply {
    isHorizontalScrollBarEnabled = false; clipToPadding = false; overScrollMode = View.OVER_SCROLL_NEVER
    addView(content)
}

/** Rounded text field. */
fun field(ctx: Context, hint: String, value: String = "", number: Boolean = false, decimal: Boolean = false): EditText = EditText(ctx).apply {
    setText(value); this.hint = hint
    applyStyle(TextStyle.BODY, ctx.pal.ink)
    setHintTextColor(ctx.pal.inkSoft)
    background = pillBg(ctx.pal.surfaceAlt, dpf(ctx, 14f))
    setPadding(dp(ctx, 14), dp(ctx, 12), dp(ctx, 14), dp(ctx, 12))
    isSingleLine = true
    if (number) inputType = InputType.TYPE_CLASS_NUMBER or (if (decimal) InputType.TYPE_NUMBER_FLAG_DECIMAL else 0)
}

fun labelled(ctx: Context, label: String, v: View): LinearLayout = vcol(ctx).apply {
    addView(text(ctx, TextStyle.LABEL, ctx.pal.inkSoft, label.uppercase()))
    addView(v, lpMatch(6, ctx))
    setPadding(0, dp(ctx, 10), 0, 0)
}

fun EditText.intOr(d: Int): Int = text.toString().trim().toIntOrNull() ?: d
fun EditText.floatOr(d: Float): Float = text.toString().trim().replace(',', '.').toFloatOrNull() ?: d

fun clockLabel(millis: Long): String = com.raiyan.caltrack.engine.Dates.clock(
    com.raiyan.caltrack.engine.Dates.minuteOfDay(millis), Store.settings.use24h)

fun ViewGroup.clear() = removeAllViews()

val TRANSPARENT = Color.TRANSPARENT

/** a / b as a finite fraction (0 when b is 0 or either side isn't a number). Keeps synced data from producing NaN rings. */
fun frac(a: Float, b: Float): Float { val r = if (b == 0f || b.isNaN()) 0f else a / b; return if (r.isNaN() || r.isInfinite()) 0f else r }
fun frac(a: Int, b: Int): Float = frac(a.toFloat(), b.toFloat())

/** Runs [block]; on any error logs it and returns null instead of crashing the screen. */
inline fun <T> guard(what: String, block: () -> T): T? = try { block() } catch (e: Throwable) {
    android.util.Log.w("CalTrack", "screen part failed: $what", e); null
}

/** A springy on/off switch. */
class ToggleSwitch(ctx: Context, checked: Boolean, private val accent: Int = Theme.c(ctx).mint) : View(ctx) {
    var isOn = checked; private set
    var onChange: ((Boolean) -> Unit)? = null
    private val pal = Theme.c(ctx)
    private val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
    private val rect = android.graphics.RectF()
    private var pos = if (checked) 1f else 0f
    private var squish = 0f
    private val spring = Spring(520f, 0.62f, 0.002f) { v -> pos = v; invalidate() }
    private val press = Spring(900f, 0.7f, 0.002f) { v -> squish = v; invalidate() }

    init {
        spring.snapTo(pos)
        isClickable = true; isFocusable = true
        contentDescription = null
        setOnClickListener { set(!isOn, animate = true, notify = true); hapticTap() }
        setOnTouchListener { _, e ->
            when (e.actionMasked) {
                android.view.MotionEvent.ACTION_DOWN -> press.animateTo(1f)
                android.view.MotionEvent.ACTION_UP, android.view.MotionEvent.ACTION_CANCEL -> press.animateTo(0f)
            }
            false
        }
    }

    fun set(on: Boolean, animate: Boolean = true, notify: Boolean = false) {
        val changed = on != isOn
        isOn = on
        if (animate) spring.animateTo(if (on) 1f else 0f) else spring.snapTo(if (on) 1f else 0f)
        if (changed) sendAccessibilityEvent(android.view.accessibility.AccessibilityEvent.TYPE_VIEW_CLICKED)
        if (changed && notify) onChange?.invoke(on)
    }

    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(dp(context, 52), dp(context, 32))

    override fun onDraw(c: android.graphics.Canvas) {
        val w = width.toFloat(); val h = height.toFloat(); val r = h / 2f
        val t = pos.coerceIn(0f, 1f)
        paint.color = blend(pal.line, accent, t)
        rect.set(0f, 0f, w, h); c.drawRoundRect(rect, r, r, paint)
        val inset = dpf(context, 4f)
        val tr = r - inset
        val stretch = tr * 0.5f * squish
        val cx = inset + tr + (w - 2 * inset - 2 * tr) * pos
        paint.color = 0xFFFFFFFF.toInt()
        rect.set(cx - tr - stretch * (1 - t), r - tr, cx + tr + stretch * t, r + tr)
        c.drawRoundRect(rect, tr, tr, paint)
    }

    override fun getAccessibilityClassName(): CharSequence = "android.widget.Switch"
    override fun onInitializeAccessibilityNodeInfo(info: android.view.accessibility.AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info); info.isCheckable = true; info.isChecked = isOn
    }
    override fun onDetachedFromWindow() { spring.cancel(); press.cancel(); super.onDetachedFromWindow() }
}

/** A row: title + optional caption on the left, a [ToggleSwitch] on the right. Tapping the row flips it. */
fun toggleRow(ctx: Context, title: String, caption: String?, on: Boolean, accent: Int = ctx.pal.mint, onChange: (Boolean) -> Unit): LinearLayout {
    val row = hrow(ctx).apply { setPadding(0, dp(ctx, 8), 0, dp(ctx, 8)); minimumHeight = dp(ctx, 52) }
    val t = vcol(ctx)
    t.addView(text(ctx, TextStyle.BODY_STRONG, ctx.pal.ink, title))
    if (!caption.isNullOrEmpty()) t.addView(text(ctx, TextStyle.CAPTION, ctx.pal.inkSoft, caption))
    row.addView(t, lpWeight().apply { marginEnd = dp(ctx, 10) })
    val sw = ToggleSwitch(ctx, on, accent).apply { contentDescription = title }
    sw.onChange = onChange
    row.addView(sw)
    row.setOnClickListener { sw.performClick() }
    return row
}

/** − value + stepper. [format] turns the value into its label; the value springs on change. */
fun stepper(ctx: Context, label: String, value: Int, range: IntRange, step: Int = 1, wrap: Boolean = false,
            format: (Int) -> String = { it.toString() }, onChange: (Int) -> Unit): LinearLayout {
    val p = ctx.pal
    var v = value.coerceIn(range.first, range.last)
    val col = vcol(ctx).apply { setPadding(0, dp(ctx, 10), 0, 0) }
    col.addView(text(ctx, TextStyle.LABEL, p.inkSoft, label.uppercase()))
    val row = hrow(ctx).apply { background = pillBg(p.surfaceAlt, dpf(ctx, 14f)); setPadding(dp(ctx, 4), dp(ctx, 4), dp(ctx, 4), dp(ctx, 4)) }
    val minus = text(ctx, TextStyle.TITLE, p.ink, "−").apply { gravity = Gravity.CENTER; contentDescription = "Less $label" }
    val plus = text(ctx, TextStyle.TITLE, p.ink, "+").apply { gravity = Gravity.CENTER; contentDescription = "More $label" }
    val tv = text(ctx, TextStyle.NUMBER, p.ink, format(v)).apply { gravity = Gravity.CENTER }
    fun bump(d: Int) {
        val n = v + d
        val next = when { n in range -> n; wrap -> if (n > range.last) range.first else range.last; else -> n.coerceIn(range.first, range.last) }
        if (next == v) { tv.shake(4f); return }
        v = next; tv.text = format(v); tv.jelly(0.6f); onChange(v)
        tv.contentDescription = "$label ${format(v)}"
    }
    minus.pressable(0.85f) { bump(-step) }; plus.pressable(0.85f) { bump(step) }
    row.addView(minus, LinearLayout.LayoutParams(dp(ctx, 44), dp(ctx, 40)))
    row.addView(tv, lpWeight())
    row.addView(plus, LinearLayout.LayoutParams(dp(ctx, 44), dp(ctx, 40)))
    col.addView(row, lpMatch(6, ctx))
    return col
}

/** A small animated progress ring (no centre text), e.g. for the fasting status line. */
class MiniRing(ctx: Context, private val color: Int, private val sizeDp: Int = 40) : View(ctx) {
    private val pal = Theme.c(ctx)
    private val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { style = android.graphics.Paint.Style.STROKE; strokeCap = android.graphics.Paint.Cap.ROUND }
    private val rect = android.graphics.RectF()
    private var shown = 0f
    private val spring = Spring(140f, 0.8f, 0.001f) { v -> shown = v; invalidate() }
    var emoji: String = ""
        set(v) { field = v; invalidate() }
    private val emojiPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { textAlign = android.graphics.Paint.Align.CENTER }

    fun setProgress(f: Float) { val v = if (f.isNaN()) 0f else f.coerceIn(0f, 1f); spring.animateTo(v) }
    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(dp(context, sizeDp), dp(context, sizeDp))
    override fun onDraw(c: android.graphics.Canvas) {
        val s = dpf(context, 4.5f)
        paint.strokeWidth = s
        rect.set(s / 2 + 1, s / 2 + 1, width - s / 2 - 1, height - s / 2 - 1)
        paint.color = withAlpha(color, 0.18f); c.drawArc(rect, 0f, 360f, false, paint)
        paint.color = color; c.drawArc(rect, -90f, 360f * shown.coerceIn(0f, 1f), false, paint)
        if (emoji.isNotEmpty()) { emojiPaint.textSize = height * 0.38f; c.drawText(emoji, width / 2f, height / 2f + emojiPaint.textSize * 0.36f, emojiPaint) }
    }
    override fun onDetachedFromWindow() { spring.cancel(); super.onDetachedFromWindow() }
}
