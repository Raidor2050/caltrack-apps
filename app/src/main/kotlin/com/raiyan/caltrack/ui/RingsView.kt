package com.raiyan.caltrack.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * Up to 3 concentric progress rings (outer = index 0). Progress >1 draws a darker second lap.
 * Centre shows a counting number + label. `setRings(coral, mint, sky)`, `setProgress(0, 0.8f)`.
 */
class RingsView(ctx: Context) : android.view.View(ctx) {
    private val pal = Theme.c(ctx)
    private val colors = intArrayOf(pal.coral, pal.mint, pal.sky)
    private var count = 3
    /** Under-damped so a fill sweeps a little past its value and settles back (overshoot + settle). */
    private val springs = Array(3) { Spring(110f, 0.62f, 0.0005f) { invalidate() } }
    private val rects = Array(3) { RectF() }
    private val track = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val arc = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val head = Paint(Paint.ANTI_ALIAS_FLAG)
    private val numPaint = Theme.textPaint(ctx, TextStyle.NUMBER_XL, pal.ink, Paint.Align.CENTER)
    private val labelPaint = Theme.textPaint(ctx, TextStyle.CAPTION, pal.inkSoft, Paint.Align.CENTER)
    /** Ring thickness and gap in dp. */
    var strokeDp = 14f
        set(v) { field = v; layoutRings(); invalidate() }
    var gapDp = 5f
        set(v) { field = v; layoutRings(); invalidate() }
    /** Tap on the rings. */
    var onTap: (() -> Unit)? = null
    private var centerText = ""
    private var centerLabel = ""
    private var centerFormat: (Float) -> String = { Fmt.int(it) }
    private val centerSpring = Spring(90f, 1f, 0.5f) { v -> centerText = centerFormat(v); invalidate() }
    private var numDy = 0f; private var labelDy = 0f

    init { Motion.sync(ctx); pressable(0.96f) { onTap?.invoke() } }

    /** Ring colours, outer first (1–3). */
    fun setRings(vararg c: Int) {
        count = c.size.coerceIn(1, 3)
        for (i in 0 until count) colors[i] = c[i]
        layoutRings(); invalidate()
    }

    /** Progress of ring [index] (0..2 laps). Staggered when animated. */
    fun setProgress(index: Int, value: Float, animate: Boolean = true) {
        if (index !in 0 until 3) return
        val v = value.coerceIn(0f, 2f)
        if (!animate) { springs[index].snapTo(v); return }
        postDelayed({ springs[index].animateTo(v) }, index * 90L)
    }

    /** Big centre number (counts up) and small label under it. */
    fun setCenter(value: Float, label: String, format: (Float) -> String = { Fmt.int(it) }, animate: Boolean = true) {
        centerFormat = format; centerLabel = label
        if (animate) centerSpring.animateTo(value) else centerSpring.snapTo(value)
        contentDescription = "${format(value)} $label"
    }

    override fun onMeasure(w: Int, h: Int) {
        val d = dp(context, 220)
        val mw = resolveSize(d, w); val mh = resolveSize(d, h)
        val s = min(mw, mh)
        setMeasuredDimension(if (MeasureSpec.getMode(w) == MeasureSpec.EXACTLY) mw else s, if (MeasureSpec.getMode(h) == MeasureSpec.EXACTLY) mh else s)
    }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) = layoutRings()

    private fun layoutRings() {
        val sw = dpf(context, strokeDp); val gap = dpf(context, gapDp)
        val cx = width / 2f; val cy = height / 2f
        val outer = min(width, height) / 2f - sw / 2f - dpf(context, 2f)
        for (i in 0 until 3) {
            val r = outer - i * (sw + gap)
            rects[i].set(cx - r, cy - r, cx + r, cy + r)
        }
        track.strokeWidth = sw; arc.strokeWidth = sw
        val inner = outer - (count - 1) * (sw + gap) - sw / 2f
        numPaint.textSize = (inner * 0.52f).coerceAtMost(sp(context, 44f)).coerceAtLeast(sp(context, 16f))
        labelPaint.textSize = (inner * 0.17f).coerceIn(sp(context, 10f), sp(context, 13f))
        val fm = numPaint.fontMetrics
        val gapBelow = numPaint.textSize * 0.26f
        numDy = -(fm.ascent + fm.descent) / 2f - (labelPaint.textSize + gapBelow) / 2f
        labelDy = numDy + gapBelow + labelPaint.textSize
    }

    override fun onDraw(c: Canvas) {
        val sw = arc.strokeWidth
        for (i in 0 until count) {
            val col = colors[i]
            track.color = withAlpha(col, if (pal.isDark) 0.22f else 0.15f)
            c.drawOval(rects[i], track)
            val p = springs[i].value
            if (p > 0.002f) {
                arc.color = col
                c.drawArc(rects[i], -90f, min(p, 1f) * 360f, false, arc)
                if (p > 1f) {
                    val lap = min(p - 1f, 1f)
                    // soft shadow at the leading tip so the overlap reads as a second lap
                    val ang = Math.toRadians((-90f + lap * 360f).toDouble())
                    val r = rects[i].width() / 2f
                    val hx = rects[i].centerX() + r * cos(ang).toFloat()
                    val hy = rects[i].centerY() + r * sin(ang).toFloat()
                    head.color = withAlpha(0xFF000000.toInt(), 0.18f)
                    c.drawCircle(hx, hy + sw * 0.08f, sw * 0.56f, head)
                    arc.color = darken(col, 0.22f)
                    c.drawArc(rects[i], -90f, lap * 360f, false, arc)
                }
            }
        }
        val cx = width / 2f; val cy = height / 2f
        if (centerText.isNotEmpty()) c.drawText(centerText, cx, cy + numDy, numPaint)
        if (centerLabel.isNotEmpty()) c.drawText(centerLabel, cx, cy + labelDy, labelPaint)
    }
}
