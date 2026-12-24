package com.raiyan.caltrack.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Build
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** Baseline offset that vertically centres text drawn with [p] (compute once, not in onDraw). */
fun centerDy(p: Paint): Float { val fm = p.fontMetrics; return -(fm.ascent + fm.descent) / 2f }

/** Applies a soft, warm elevation shadow. */
fun View.softShadow(elevationDp: Float) {
    elevation = dpf(context, elevationDp)
    if (Build.VERSION.SDK_INT >= 28) {
        val s = Theme.c(context).shadow
        outlineSpotShadowColor = s; outlineAmbientShadowColor = s
    }
}

/** Rounded surface (vertical LinearLayout) with a soft shadow. Use [Card.tinted] for a flat accent wash. */
open class Card(ctx: Context, tint: Int? = null, radiusDp: Float = Theme.R_CARD, elevated: Boolean = tint == null, padDp: Float = 18f) : LinearLayout(ctx) {
    private val bg = GradientDrawable()
    init {
        orientation = VERTICAL
        bg.cornerRadius = dpf(ctx, radiusDp)
        bg.setColor(tint ?: Theme.c(ctx).surface)
        background = bg
        val p = dp(ctx, padDp)
        setPadding(p, p, p, p)
        if (elevated) softShadow(3f)
        // touch-point ripple, only visible while the card is pressable (pressed state)
        val mask = GradientDrawable().apply { cornerRadius = dpf(ctx, radiusDp); setColor(0xFFFFFFFF.toInt()) }
        foreground = RippleDrawable(ColorStateList.valueOf(withAlpha(Theme.c(ctx).ink, if (Theme.c(ctx).isDark) 0.12f else 0.07f)), null, mask)
    }
    /** Change the fill colour. */
    fun setFill(color: Int) = bg.setColor(color)

    /** Non-clickable cards ignore the pressed state a clickable parent pushes down (no stray ripples). */
    override fun setPressed(pressed: Boolean) { super.setPressed(pressed && isClickable) }

    companion object {
        /** Flat card washed with [accent] (opaque blend so shadows never bleed through). */
        fun tinted(ctx: Context, accent: Int, amount: Float = 0.12f): Card =
            Card(ctx, blend(Theme.c(ctx).surface, accent, amount), elevated = false)
    }
}

/** Selectable pill. Selection fill grows as a circle from the touch point. 48dp touch height. */
class Chip(ctx: Context, label: String, accent: Int = Theme.c(ctx).coral) : View(ctx) {
    private val pal = Theme.c(ctx)
    var accent: Int = accent
        set(v) { field = v; invalidate() }
    var label: String = label
        set(v) { field = v; textW = textPaint.measureText(v); contentDescription = v; requestLayout(); invalidate() }
    /** Called after the user (or [setChecked]) toggles. */
    var onCheckedChange: ((Boolean) -> Unit)? = null
    var isChecked = false; private set

    private val textPaint = Theme.textPaint(ctx, TextStyle.BODY_STRONG, pal.ink, Paint.Align.CENTER).apply { textSize = sp(ctx, 14f) }
    private val track = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = pal.surfaceAlt }
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = dpf(ctx, 1f); color = pal.line }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val pill = RectF()
    private val clip = Path()
    private var textW = textPaint.measureText(label)
    private val textDy = centerDy(textPaint)
    private var originX = -1f
    private val sel = Spring(520f, 0.82f) { invalidate() }
    private val padH = dpf(ctx, 16f)
    private val pillH = dpf(ctx, 36f)

    init { contentDescription = label; Motion.sync(ctx) }

    /** Set selection, animating the fill unless [animate] is false. */
    fun setChecked(checked: Boolean, animate: Boolean = true, notify: Boolean = false) {
        if (checked == isChecked) return
        isChecked = checked
        isSelected = checked
        if (animate && isAttachedToWindow) sel.animateTo(if (checked) 1f else 0f) else sel.snapTo(if (checked) 1f else 0f)
        if (notify) onCheckedChange?.invoke(checked)
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN) originX = event.x
        return super.dispatchTouchEvent(event)
    }

    override fun onMeasure(w: Int, h: Int) {
        val dw = (textW + padH * 2).toInt()
        setMeasuredDimension(resolveSize(dw, w), resolveSize(dp(context, Theme.TOUCH_MIN), h))
    }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        val top = (h - pillH) / 2f
        pill.set(0f, top, w.toFloat(), top + pillH)
        clip.reset(); clip.addRoundRect(pill, pillH / 2, pillH / 2, Path.Direction.CW)
    }

    override fun onDraw(c: Canvas) {
        val p = sel.value
        val r = pillH / 2
        c.drawRoundRect(pill, r, r, track)
        if (p < 1f) { stroke.alpha = ((1f - p) * 255).toInt(); c.drawRoundRect(pill, r, r, stroke) }
        if (p > 0.001f) {
            val ox = if (originX < 0) width / 2f else originX
            val maxR = max(hypot(ox, pillH), hypot(width - ox, pillH))
            fill.color = accent
            c.save(); c.clipPath(clip)
            c.drawCircle(ox, pill.centerY(), maxR * min(1f, p * 1.05f), fill)
            c.restore()
        }
        textPaint.color = blend(pal.ink, onColor(accent), p)
        c.drawText(label, width / 2f, pill.centerY() + textDy, textPaint)
    }

    override fun getAccessibilityClassName(): CharSequence = "android.widget.CheckBox"
    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        info.isCheckable = true; info.isChecked = isChecked
    }
}

/** Wrapping flow of [Chip]s with multi- or single-select. `setItems(labels, selected)`; listen with [onChange]. */
class ChipFlow(ctx: Context, var multi: Boolean = true, var accent: Int = Theme.c(ctx).coral) : ViewGroup(ctx) {
    var hGap = dp(ctx, 8); var vGap = dp(ctx, 2)
    /** Selected indices after each user change. */
    var onChange: ((Set<Int>) -> Unit)? = null
    private val chips = ArrayList<Chip>()

    /** Current selection. */
    val selected: Set<Int> get() { val s = LinkedHashSet<Int>(); chips.forEachIndexed { i, c -> if (c.isChecked) s.add(i) }; return s }

    /** Replace all chips. */
    fun setItems(labels: List<String>, selected: Set<Int> = emptySet()) {
        removeAllViews(); chips.clear()
        labels.forEachIndexed { i, l ->
            val chip = Chip(context, l, accent)
            chip.setChecked(i in selected, animate = false)
            chip.pressable(0.92f) { toggle(i) }
            chips.add(chip); addView(chip)
        }
    }

    /** Programmatically set selection. */
    fun setSelected(sel: Set<Int>, animate: Boolean = true) { chips.forEachIndexed { i, c -> c.setChecked(i in sel, animate) } }

    private fun toggle(i: Int) {
        val c = chips[i]
        if (multi) c.setChecked(!c.isChecked)
        else {
            if (c.isChecked) return
            chips.forEach { if (it !== c) it.setChecked(false) }
            c.setChecked(true)
        }
        onChange?.invoke(selected)
    }

    override fun onMeasure(wSpec: Int, hSpec: Int) {
        val mode = MeasureSpec.getMode(wSpec)
        val maxW = if (mode == MeasureSpec.UNSPECIFIED) Int.MAX_VALUE else MeasureSpec.getSize(wSpec) - paddingLeft - paddingRight
        var x = 0; var y = 0; var rowH = 0; var widest = 0
        val cs = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)
        for (i in 0 until childCount) {
            val ch = getChildAt(i)
            if (ch.visibility == GONE) continue
            val lp = ch.layoutParams
            val ws = if (lp != null && lp.width > 0) MeasureSpec.makeMeasureSpec(lp.width, MeasureSpec.EXACTLY)
                else if (maxW == Int.MAX_VALUE) cs else MeasureSpec.makeMeasureSpec(maxW, MeasureSpec.AT_MOST)
            val hs = if (lp != null && lp.height > 0) MeasureSpec.makeMeasureSpec(lp.height, MeasureSpec.EXACTLY) else cs
            ch.measure(ws, hs)
            val cw = ch.measuredWidth; val chh = ch.measuredHeight
            if (x > 0 && x + cw > maxW) { y += rowH + vGap; x = 0; rowH = 0 }
            x += cw + hGap; rowH = max(rowH, chh); widest = max(widest, x - hGap)
        }
        val totalH = y + rowH + paddingTop + paddingBottom
        val totalW = widest + paddingLeft + paddingRight
        setMeasuredDimension(resolveSize(totalW, wSpec), resolveSize(totalH, hSpec))
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val maxW = r - l - paddingLeft - paddingRight
        var x = 0; var y = 0; var rowH = 0
        for (i in 0 until childCount) {
            val ch = getChildAt(i)
            if (ch.visibility == GONE) continue
            val cw = ch.measuredWidth; val chh = ch.measuredHeight
            if (x > 0 && x + cw > maxW) { y += rowH + vGap; x = 0; rowH = 0 }
            ch.layout(paddingLeft + x, paddingTop + y, paddingLeft + x + cw, paddingTop + y + chh)
            x += cw + hGap; rowH = max(rowH, chh)
        }
    }
}

/** Segmented control with a spring thumb that stretches while it travels. */
class SegmentedControl(ctx: Context, items: List<String>, selected: Int = 0) : View(ctx) {
    private val pal = Theme.c(ctx)
    var items: List<String> = items
        set(v) { field = v; requestLayout(); invalidate() }
    var selectedIndex = selected; private set
    var onSelect: ((Int) -> Unit)? = null
    private val pos = Spring(560f, 0.72f, 0.0005f) { invalidate() }
    private val track = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = pal.surfaceAlt }
    private val thumb = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = if (pal.isDark) pal.line else pal.surface
        setShadowLayer(dpf(ctx, 4f), 0f, dpf(ctx, 1.5f), withAlpha(pal.shadow, 0.18f))
    }
    private val tp = Theme.textPaint(ctx, TextStyle.BODY_STRONG, pal.ink, Paint.Align.CENTER).apply { textSize = sp(ctx, 14f) }
    private val rect = RectF()
    private val inset = dpf(ctx, 3f)
    private val trackH = dpf(ctx, 40f)
    private val textDy = centerDy(tp)

    init { pos.snapTo(selected.toFloat()); Motion.sync(ctx); updateDesc() }

    /** Select [i], animating the thumb. */
    fun select(i: Int, animate: Boolean = true, notify: Boolean = false) {
        if (i !in items.indices) return
        selectedIndex = i
        if (animate) pos.animateTo(i.toFloat()) else pos.snapTo(i.toFloat())
        updateDesc()
        if (notify) onSelect?.invoke(i)
    }

    private fun updateDesc() { contentDescription = "${items.getOrElse(selectedIndex) { "" }}, ${selectedIndex + 1} of ${items.size}" }

    override fun onMeasure(w: Int, h: Int) {
        var maxT = 0f
        for (s in items) maxT = max(maxT, tp.measureText(s))
        val dw = ((maxT + dpf(context, 32f)) * items.size).toInt()
        setMeasuredDimension(resolveSize(dw, w), resolveSize(dp(context, Theme.TOUCH_MIN), h))
    }

    override fun onDraw(c: Canvas) {
        val n = items.size
        if (n == 0) return
        val top = (height - trackH) / 2f
        rect.set(0f, top, width.toFloat(), top + trackH)
        c.drawRoundRect(rect, trackH / 2, trackH / 2, track)
        val segW = width / n.toFloat()
        val p = pos.value
        val stretch = min(abs(pos.velocity) * segW * 0.045f, segW * 0.35f)
        val cx = (p + 0.5f) * segW
        val tw = segW - inset * 2 + stretch
        val th = trackH - inset * 2 - stretch * 0.12f
        rect.set(cx - tw / 2, height / 2f - th / 2, cx + tw / 2, height / 2f + th / 2)
        c.drawRoundRect(rect, th / 2, th / 2, thumb)
        val by = height / 2f + textDy
        for (i in 0 until n) {
            tp.color = blend(pal.ink, pal.inkSoft, min(1f, abs(p - i)))
            c.drawText(items[i], (i + 0.5f) * segW, by, tp)
        }
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> return true
            MotionEvent.ACTION_UP -> {
                val i = (e.x / (width / items.size.toFloat())).toInt().coerceIn(0, items.size - 1)
                if (i != selectedIndex) { hapticTap(); select(i, notify = true) }
                performClick(); return true
            }
        }
        return super.onTouchEvent(e)
    }

    override fun performClick(): Boolean = super.performClick()
}

/** Big pill button (coral by default) with optional icon, tonal variant and loading dots. */
class PrimaryButton(ctx: Context, label: String, icon: IconKind? = null, color: Int = Theme.c(ctx).coral, private val tonal: Boolean = false) : View(ctx) {
    private val pal = Theme.c(ctx)
    var label = label
        set(v) { field = v; contentDescription = v; requestLayout(); invalidate() }
    var icon = icon
        set(v) { field = v; requestLayout(); invalidate() }
    var color = color
        set(v) { field = v; invalidate() }
    /** Click callback (ignored while loading). */
    var onClick: (() -> Unit)? = null
    var isLoading = false; private set
    private val load = Spring(400f, 0.85f) { invalidate() }
    private val bg = Paint(Paint.ANTI_ALIAS_FLAG)
    private val fg = Paint(Paint.ANTI_ALIAS_FLAG)
    private val tp = Theme.textPaint(ctx, TextStyle.SUBTITLE, 0, Paint.Align.LEFT).apply { textSize = sp(ctx, 16f) }
    private val rect = RectF()
    private val iconSize = dpf(ctx, 20f)
    private val gap = dpf(ctx, 8f)
    private val textDy = centerDy(tp)

    init {
        contentDescription = label
        minimumHeight = dp(ctx, 56)
        pressable(0.95f) { if (!isLoading && isEnabled) onClick?.invoke() }
    }

    /** Show bouncing dots instead of the label. */
    fun setLoading(loading: Boolean) {
        if (loading == isLoading) return
        isLoading = loading
        load.animateTo(if (loading) 1f else 0f)
        invalidate()
    }

    override fun setEnabled(enabled: Boolean) { super.setEnabled(enabled); alpha = if (enabled) 1f else 0.45f }

    private fun contentW(): Float = tp.measureText(label) + (if (icon != null) iconSize + gap else 0f)

    override fun onMeasure(w: Int, h: Int) {
        val dw = (contentW() + dpf(context, 56f)).toInt()
        setMeasuredDimension(resolveSize(dw, w), resolveSize(dp(context, 56), h))
    }

    override fun onDraw(c: Canvas) {
        val base = if (tonal) blend(pal.surface, color, 0.14f) else color
        val ink = if (tonal) color else onColor(color)
        bg.color = base
        rect.set(0f, 0f, width.toFloat(), height.toFloat())
        c.drawRoundRect(rect, height / 2f, height / 2f, bg)
        val l = load.value
        val cy = height / 2f
        if (l < 0.99f) {
            val a = 1f - l
            val dy = -l * dpf(context, 8f)
            var x = (width - contentW()) / 2f
            fg.color = withAlpha(ink, a)
            tp.color = withAlpha(ink, a)
            val ic = icon
            if (ic != null) { Icons.draw(c, ic, x + iconSize / 2, cy + dy, iconSize, fg, 2.2f); x += iconSize + gap }
            c.drawText(label, x, cy + dy + textDy, tp)
        }
        if (l > 0.01f) {
            fg.style = Paint.Style.FILL
            fg.color = withAlpha(ink, l)
            val t = SystemClock.uptimeMillis() / 1000f
            val r = dpf(context, 4f)
            for (i in -1..1) {
                val ph = t * 7f - i * 0.9f
                val bounce = (sin(ph.toDouble()).toFloat()).coerceAtLeast(0f)
                c.drawCircle(width / 2f + i * r * 3.5f, cy + (1f - l) * r * 2 - bounce * r * 1.6f, r, fg)
            }
            if (isLoading || load.isRunning) postInvalidateOnAnimation()
        }
    }
}

/** Round 48dp icon button. Always pass a [description] for TalkBack. */
class IconButton(ctx: Context, kind: IconKind, description: String, tint: Int = Theme.c(ctx).ink, fillColor: Int = Theme.c(ctx).surfaceAlt, private val sizeDp: Float = 48f) : View(ctx) {
    var kind = kind
        set(v) { field = v; invalidate() }
    var tint = tint
        set(v) { field = v; invalidate() }
    var fillColor = fillColor
        set(v) { field = v; invalidate() }
    var onClick: (() -> Unit)? = null
    private val bg = Paint(Paint.ANTI_ALIAS_FLAG)
    private val fg = Paint(Paint.ANTI_ALIAS_FLAG)

    init { contentDescription = description; pressable(0.88f) { onClick?.invoke() } }

    override fun onMeasure(w: Int, h: Int) {
        val s = dp(context, max(sizeDp, Theme.TOUCH_MIN))
        setMeasuredDimension(resolveSize(s, w), resolveSize(s, h))
    }

    override fun onDraw(c: Canvas) {
        val r = min(width, height) / 2f - dpf(context, 2f)
        bg.color = fillColor
        if ((fillColor ushr 24) != 0) c.drawCircle(width / 2f, height / 2f, r, bg)
        fg.color = tint
        Icons.draw(c, kind, width / 2f, height / 2f, r * 0.95f, fg, 2.2f)
    }
}

/** Rounded progress bar with spring fill and optional target marker. Values >1 turn [overColor]. */
class ProgressBarView(ctx: Context, color: Int = Theme.c(ctx).coral) : View(ctx) {
    private val pal = Theme.c(ctx)
    var color = color
        set(v) { field = v; invalidate() }
    var overColor = pal.coral
    /** Marker fraction 0..1, or null to hide. */
    var target: Float? = null
        set(v) { field = v; invalidate() }
    private val prog = Spring(180f, 0.78f, 0.0005f) { invalidate() }
    private val track = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = pal.surfaceAlt }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val mark = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = pal.ink; strokeWidth = dpf(ctx, 2f); strokeCap = Paint.Cap.ROUND }
    private val rect = RectF()
    private val barH = dpf(ctx, 10f)
    val progress get() = prog.target

    init { Motion.sync(ctx) }

    /** Set progress (0..1, may exceed 1). */
    fun setProgress(p: Float, animate: Boolean = true) {
        if (animate) prog.animateTo(p) else prog.snapTo(p)
        contentDescription = "${(p * 100).toInt()} percent"
    }

    override fun onMeasure(w: Int, h: Int) {
        setMeasuredDimension(resolveSize(dp(context, 200), w), resolveSize(dp(context, 16), h))
    }

    override fun onDraw(c: Canvas) {
        val top = (height - barH) / 2f
        rect.set(0f, top, width.toFloat(), top + barH)
        c.drawRoundRect(rect, barH / 2, barH / 2, track)
        val p = prog.value
        if (p > 0.001f) {
            val f = min(p, 1f)
            fill.color = if (prog.target > 1f) blend(color, overColor, Motion.clamp01((p - 1f) * 8f)) else color
            rect.set(0f, top, max(barH, width * f), top + barH)
            c.drawRoundRect(rect, barH / 2, barH / 2, fill)
        }
        val t = target
        if (t != null) {
            val x = (width * Motion.clamp01(t)).coerceIn(mark.strokeWidth, width - mark.strokeWidth)
            c.drawLine(x, top - dpf(context, 2.5f), x, top + barH + dpf(context, 2.5f), mark)
        }
    }
}

/** Small stat card: label, big counting value, delta line. */
class StatTile(ctx: Context, label: String, val accent: Int = Theme.c(ctx).coral) : LinearLayout(ctx) {
    private val pal = Theme.c(ctx)
    val labelView: TextView = text(ctx, TextStyle.LABEL, pal.inkSoft, label.uppercase())
    val valueView = CountUpText(ctx, TextStyle.NUMBER_L, pal.ink)
    val deltaView: TextView = text(ctx, TextStyle.CAPTION, pal.inkSoft)

    init {
        orientation = VERTICAL
        background = GradientDrawable().apply { cornerRadius = dpf(ctx, 20f); setColor(pal.surface) }
        softShadow(2f)
        val p = dp(ctx, 14)
        setPadding(p, p, p, p)
        val row = LinearLayout(ctx).apply { orientation = HORIZONTAL; gravity = android.view.Gravity.CENTER_VERTICAL }
        val dot = View(ctx).apply { background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(accent) } }
        row.addView(dot, LayoutParams(dp(ctx, 8), dp(ctx, 8)).apply { rightMargin = dp(ctx, 6) })
        row.addView(labelView)
        addView(row)
        addView(valueView, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply { topMargin = dp(ctx, 6) })
        addView(deltaView)
    }

    /** Animate the big number; [suffix] like " kcal". */
    fun setValue(v: Float, suffix: String = "", format: (Float) -> String = { Fmt.int(it) }, animate: Boolean = true) {
        valueView.suffix = suffix; valueView.format = format; valueView.setValue(v, animate)
    }

    /** Delta line; [good] true = mint, false = coral, null = neutral. */
    fun setDelta(textValue: String, good: Boolean? = null) {
        deltaView.text = textValue
        deltaView.setTextColor(when (good) { true -> pal.mint; false -> pal.coral; null -> pal.inkSoft })
    }
}
