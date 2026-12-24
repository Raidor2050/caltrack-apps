package com.raiyan.caltrack.ui

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.animation.DecelerateInterpolator
import android.view.animation.LinearInterpolator
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** Shared chart plumbing: palette, label/grid paints, reveal animator, value bubble. */
abstract class ChartBase(ctx: Context) : View(ctx) {
    protected val pal = Theme.c(ctx)
    protected val d = ctx.resources.displayMetrics.density
    protected val labelPaint = Theme.textPaint(ctx, TextStyle.CAPTION, pal.inkSoft, Paint.Align.CENTER).apply { textSize = sp(ctx, 11f) }
    protected val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = pal.line; strokeWidth = d; style = Paint.Style.STROKE }
    private val bubbleBg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = pal.ink }
    private val bubbleText = Theme.textPaint(ctx, TextStyle.NUMBER_SM, pal.bg, Paint.Align.CENTER)
    private val bubbleRect = RectF()
    private val bubbleDy = centerDy(bubbleText)
    protected val labelDy = centerDy(labelPaint)
    /** Reveal progress 0..1. */
    protected var progress = 1f
    private var animator: ValueAnimator? = null
    protected open val revealMs = 900L
    protected open val linearReveal = false
    protected val slop = ViewConfiguration.get(ctx).scaledTouchSlop

    init { Motion.sync(ctx) }

    /** Replay the entrance animation. */
    fun animateIn(delayMs: Long = 0L) {
        animator?.cancel()
        Motion.sync(context)
        if (Motion.reduced) { progress = 1f; invalidate(); return }
        progress = 0f
        animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = revealMs; startDelay = delayMs
            interpolator = if (linearReveal) LinearInterpolator() else DecelerateInterpolator(1.6f)
            addUpdateListener { a -> progress = a.animatedValue as Float; invalidate() }
            start()
        }
        invalidate()
    }

    protected fun drawBubble(c: Canvas, cx: Float, bottomY: Float, text: String) {
        val w = bubbleText.measureText(text) + d * 20f
        val h = d * 26f
        val left = (cx - w / 2f).coerceIn(d * 2f, max(d * 2f, width - w - d * 2f))
        val top = max(0f, bottomY - h)
        bubbleRect.set(left, top, left + w, top + h)
        c.drawRoundRect(bubbleRect, h / 2f, h / 2f, bubbleBg)
        c.drawText(text, bubbleRect.centerX(), bubbleRect.centerY() + bubbleDy, bubbleText)
    }

    override fun onMeasure(w: Int, h: Int) {
        setMeasuredDimension(resolveSize(dp(context, 320), w), resolveSize(dp(context, 200), h))
    }

    override fun onDetachedFromWindow() { animator?.end(); super.onDetachedFromWindow() }
}

/**
 * 1–3 series with smooth monotone curves, draw-on reveal left→right, gradient under series 0,
 * touch-scrub with guide + bubble. `setData(listOf(cals), labels, listOf(coral))`.
 */
class LineChartView(ctx: Context) : ChartBase(ctx) {
    private var series: List<FloatArray> = emptyList()
    private var labels: List<String> = emptyList()
    private var colors = IntArray(0)
    /** Format for the bubble / axis values. */
    var valueFormat: (Float) -> String = { Fmt.int(it) }
    /** Start the y axis at zero. */
    var fromZero = false
    /** Optional series names for the bubble. */
    var seriesNames: List<String> = emptyList()
    private val paths = ArrayList<Path>()
    private val fill = Path()
    private var xs = FloatArray(0)
    private var ys: List<FloatArray> = emptyList()
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val axisText = Theme.textPaint(ctx, TextStyle.NUMBER_SM, pal.inkSoft, Paint.Align.RIGHT).apply { textSize = sp(ctx, 10f) }
    private var scrub = -1
    private var bubble = ""
    private var minV = 0f; private var maxV = 1f
    private var plotL = 0f; private var plotR = 0f; private var plotT = 0f; private var plotB = 0f
    private var downX = 0f; private var downY = 0f; private var scrubbing = false
    private val gridLabels = arrayOf("", "", "")
    private val clearScrub = Runnable { scrub = -1; invalidate() }
    override val linearReveal = false
    override val revealMs = 1000L

    /** Replace data. Each series must match labels.size. */
    fun setData(series: List<List<Float>>, labels: List<String>, colors: List<Int>, animate: Boolean = true) {
        this.series = series.take(3).map { it.toFloatArray() }
        this.labels = labels
        this.colors = IntArray(this.series.size) { colors.getOrElse(it) { pal.accents[it % 7] } }
        scrub = -1
        build()
        if (animate) animateIn() else { progress = 1f; invalidate() }
        contentDescription = "Line chart, ${labels.size} points"
    }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) = build()

    private fun build() {
        paths.clear(); fill.reset()
        val n = series.firstOrNull()?.size ?: 0
        if (width == 0 || n == 0) return
        plotL = d * 8f; plotR = width - d * 34f; plotT = d * 34f; plotB = height - d * 26f
        var mn = Float.MAX_VALUE; var mx = -Float.MAX_VALUE
        for (s in series) for (v in s) { mn = min(mn, v); mx = max(mx, v) }
        if (fromZero) mn = min(0f, mn)
        if (mx - mn < 1e-3f) { mx += 1f; mn -= if (fromZero) 0f else 1f }
        val pad = (mx - mn) * 0.08f
        minV = if (fromZero && mn >= 0f) mn else mn - pad; maxV = mx + pad
        for (i in 0..2) gridLabels[i] = valueFormat(minV + (maxV - minV) * i / 2f)
        xs = FloatArray(n) { i -> if (n == 1) (plotL + plotR) / 2f else plotL + (plotR - plotL) * i / (n - 1) }
        ys = series.map { s -> FloatArray(n) { i -> plotB - (s.getOrElse(i) { minV } - minV) / (maxV - minV) * (plotB - plotT) } }
        for ((si, y) in ys.withIndex()) {
            val p = Path()
            monotone(p, xs, y)
            paths.add(p)
            if (si == 0) {
                fill.set(p); fill.lineTo(xs[n - 1], plotB); fill.lineTo(xs[0], plotB); fill.close()
                fillPaint.shader = LinearGradient(0f, plotT, 0f, plotB, withAlpha(colors[0], 0.28f), withAlpha(colors[0], 0f), Shader.TileMode.CLAMP)
            }
        }
        stroke.strokeWidth = d * 3f
    }

    /** Fritsch–Carlson monotone cubic through the points. */
    private fun monotone(p: Path, x: FloatArray, y: FloatArray) {
        val n = x.size
        p.moveTo(x[0], y[0])
        if (n == 1) { p.lineTo(x[0] + 0.1f, y[0]); return }
        val dl = FloatArray(n - 1) { (y[it + 1] - y[it]) / (x[it + 1] - x[it]) }
        val m = FloatArray(n)
        m[0] = dl[0]; m[n - 1] = dl[n - 2]
        for (i in 1 until n - 1) m[i] = if (dl[i - 1] * dl[i] <= 0f) 0f else (dl[i - 1] + dl[i]) / 2f
        for (i in 0 until n - 1) {
            if (dl[i] == 0f) { m[i] = 0f; m[i + 1] = 0f; continue }
            val a = m[i] / dl[i]; val b = m[i + 1] / dl[i]
            val s = a * a + b * b
            if (s > 9f) { val t = 3f / sqrt(s); m[i] = t * a * dl[i]; m[i + 1] = t * b * dl[i] }
        }
        for (i in 0 until n - 1) {
            val h = (x[i + 1] - x[i]) / 3f
            p.cubicTo(x[i] + h, y[i] + m[i] * h, x[i + 1] - h, y[i + 1] - m[i + 1] * h, x[i + 1], y[i + 1])
        }
    }

    override fun onDraw(c: Canvas) {
        if (paths.isEmpty()) return
        val n = xs.size
        for (i in 0..2) {
            val y = plotB - (plotB - plotT) * i / 2f
            c.drawLine(plotL, y, plotR, y, gridPaint)
            c.drawText(gridLabels[i], width.toFloat() - d * 2f, y + d * 4f, axisText)
        }
        val step = max(1, ceil(n / 7f).toInt())
        var i = 0
        while (i < n) { c.drawText(labels.getOrElse(i) { "" }, xs[i], height - d * 8f, labelPaint); i += step }

        val revealX = plotL + (plotR - plotL + d * 8f) * progress
        c.save(); c.clipRect(0f, 0f, revealX, height.toFloat())
        c.drawPath(fill, fillPaint)
        for (s in paths.size - 1 downTo 0) { stroke.color = colors[s]; c.drawPath(paths[s], stroke) }
        c.restore()
        if (progress >= 1f && scrub < 0) {
            for (s in ys.indices) {
                dotPaint.color = pal.surface; c.drawCircle(xs[n - 1], ys[s][n - 1], d * 6f, dotPaint)
                dotPaint.color = colors[s]; c.drawCircle(xs[n - 1], ys[s][n - 1], d * 4f, dotPaint)
            }
        }
        if (scrub in 0 until n) {
            val x = xs[scrub]
            stroke.color = withAlpha(pal.ink, 0.25f); stroke.strokeWidth = d * 1.5f
            c.drawLine(x, plotT - d * 4f, x, plotB, stroke)
            stroke.strokeWidth = d * 3f
            for (s in ys.indices) {
                dotPaint.color = pal.surface; c.drawCircle(x, ys[s][scrub], d * 7f, dotPaint)
                dotPaint.color = colors[s]; c.drawCircle(x, ys[s][scrub], d * 4.5f, dotPaint)
            }
            drawBubble(c, x, plotT - d * 6f, bubble)
        }
    }

    private fun scrubAt(x: Float) {
        if (xs.isEmpty()) return
        var best = 0; var bd = Float.MAX_VALUE
        for (i in xs.indices) { val dd = abs(xs[i] - x); if (dd < bd) { bd = dd; best = i } }
        if (best != scrub) {
            scrub = best
            val sb = StringBuilder(labels.getOrElse(best) { "" })
            for ((si, s) in series.withIndex()) {
                sb.append(if (si == 0) "  " else " · ")
                seriesNames.getOrNull(si)?.let { sb.append(it).append(' ') }
                sb.append(valueFormat(s.getOrElse(best) { 0f }))
            }
            bubble = sb.toString()
            hapticTap()
            announceForAccessibility(bubble)
            invalidate()
        }
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { downX = e.x; downY = e.y; scrubbing = false; removeCallbacks(clearScrub); return true }
            MotionEvent.ACTION_MOVE -> {
                if (!scrubbing && abs(e.x - downX) > slop && abs(e.x - downX) > abs(e.y - downY)) {
                    scrubbing = true; parent?.requestDisallowInterceptTouchEvent(true)
                }
                if (scrubbing) scrubAt(e.x)
                return true
            }
            MotionEvent.ACTION_UP -> {
                if (!scrubbing) { if (scrub >= 0 && abs(xs.getOrElse(scrub) { -1e6f } - e.x) < d * 12f) { scrub = -1; invalidate() } else scrubAt(e.x); performClick() }
                postDelayed(clearScrub, 2500L)
                parent?.requestDisallowInterceptTouchEvent(false)
                return true
            }
            MotionEvent.ACTION_CANCEL -> { postDelayed(clearScrub, 1200L); return true }
        }
        return super.onTouchEvent(e)
    }

    override fun performClick(): Boolean = super.performClick()
}

/**
 * Single or grouped bars that spring up with a stagger, an optional dashed goal line and a highlighted
 * index (today). `setData(listOf(spend), labels, listOf(sun), goal = 20f, highlight = 6)`.
 */
class BarChartView(ctx: Context) : ChartBase(ctx) {
    private var series: List<FloatArray> = emptyList()
    private var labels: List<String> = emptyList()
    private var colors = IntArray(0)
    private var goal: Float? = null
    /** Highlighted group (e.g. today); -1 = none. */
    var highlight = -1; private set
    var valueFormat: (Float) -> String = { Fmt.int(it) }
    /** Tap on a group. */
    var onBarTap: ((Int) -> Unit)? = null
    private val bar = Paint(Paint.ANTI_ALIAS_FLAG)
    private val goalPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeWidth = d * 1.5f; color = pal.inkSoft
        pathEffect = DashPathEffect(floatArrayOf(d * 5f, d * 4f), 0f)
    }
    private val goalText = Theme.textPaint(ctx, TextStyle.LABEL, pal.inkSoft, Paint.Align.RIGHT)
    private val strong = Theme.textPaint(ctx, TextStyle.CAPTION, pal.ink, Paint.Align.CENTER).apply { textSize = sp(ctx, 11f); typeface = Theme.typeface("sans-serif-medium") }
    private val r = RectF()
    private val goalPath = Path()
    private var maxV = 1f
    private var bubble = ""
    private val stagger = 0.06f
    override val linearReveal = true
    override val revealMs get() = 650L + (labels.size * 60L)

    /** Replace data: series[s][group]. */
    fun setData(series: List<List<Float>>, labels: List<String>, colors: List<Int>, goal: Float? = null, highlight: Int = -1, animate: Boolean = true) {
        this.series = series.take(4).map { it.toFloatArray() }
        this.labels = labels
        this.colors = IntArray(this.series.size) { colors.getOrElse(it) { pal.accents[it % 7] } }
        this.goal = goal
        var mx = goal ?: 0f
        for (s in this.series) for (v in s) mx = max(mx, v)
        maxV = if (mx <= 0f) 1f else mx * 1.12f
        setHighlight(highlight)
        if (animate) animateIn() else { progress = 1f; invalidate() }
        contentDescription = "Bar chart, ${labels.size} bars"
    }

    /** Highlight a group and show its value bubble. */
    fun setHighlight(i: Int) {
        highlight = i
        bubble = if (i >= 0) {
            val sb = StringBuilder()
            for ((si, s) in series.withIndex()) { if (si > 0) sb.append(" · "); sb.append(valueFormat(s.getOrElse(i) { 0f })) }
            sb.toString()
        } else ""
        invalidate()
    }

    override fun onDraw(c: Canvas) {
        val n = labels.size
        if (n == 0 || series.isEmpty()) return
        val top = d * 34f; val bottom = height - d * 26f
        val l = d * 4f; val rr = width - d * 4f
        val groupW = (rr - l) / n
        val k = series.size
        val gap = d * 3f
        val bw = min((groupW * 0.62f - gap * (k - 1)) / k, d * 22f)
        val totalW = bw * k + gap * (k - 1)
        c.drawLine(l, bottom, rr, bottom, gridPaint)
        val span = 1f + stagger * (n - 1) * 1f
        var hiTop = bottom
        for (g in 0 until n) {
            val local = Motion.clamp01((progress * span - g * stagger) / 1f)
            val e = Motion.springEase(local)
            val gx = l + groupW * g + (groupW - totalW) / 2f
            for (s in 0 until k) {
                val v = series[s].getOrElse(g) { 0f }
                val h = (v / maxV) * (bottom - top) * e
                val x = gx + s * (bw + gap)
                val col = colors[s]
                bar.color = if (highlight < 0 || highlight == g) col else blend(col, pal.bg, 0.45f)
                r.set(x, bottom - max(h, if (v > 0f) bw * 0.3f * e else 0f), x + bw, bottom)
                if (r.height() > 0.5f) c.drawRoundRect(r, bw / 2f, bw / 2f, bar)
                if (g == highlight) hiTop = min(hiTop, r.top)
            }
            val lp = if (g == highlight) strong else labelPaint
            c.drawText(labels[g], l + groupW * g + groupW / 2f, height - d * 8f, lp)
        }
        val gl = goal
        if (gl != null && gl > 0f) {
            val y = bottom - gl / maxV * (bottom - top)
            goalPath.reset(); goalPath.moveTo(l, y); goalPath.lineTo(l + (rr - l) * Motion.clamp01(progress * 1.4f), y)
            c.drawPath(goalPath, goalPaint)
            c.drawText("GOAL", rr, y - d * 5f, goalText)
        }
        if (highlight in 0 until n && bubble.isNotEmpty() && progress > 0.6f) {
            drawBubble(c, l + groupW * highlight + groupW / 2f, hiTop - d * 6f, bubble)
        }
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> return true
            MotionEvent.ACTION_UP -> {
                val n = labels.size
                if (n > 0) {
                    val g = ((e.x - d * 4f) / ((width - d * 8f) / n)).toInt().coerceIn(0, n - 1)
                    hapticTap(); setHighlight(g); onBarTap?.invoke(g)
                    announceForAccessibility("${labels[g]} $bubble")
                }
                performClick(); return true
            }
        }
        return super.onTouchEvent(e)
    }

    override fun performClick(): Boolean = super.performClick()
}

/**
 * Scatter (e.g. money spent vs calories per day) with least-squares trend line and Pearson r.
 * Tap a point to see its label and values.
 */
class ScatterView(ctx: Context) : ChartBase(ctx) {
    private var xs = FloatArray(0); private var ys = FloatArray(0)
    private var labels: List<String> = emptyList()
    var color = pal.sun
    var trendColor = pal.plum
    var xFormat: (Float) -> String = { Fmt.int(it) }
    var yFormat: (Float) -> String = { Fmt.int(it) }
    var xTitle = ""; var yTitle = ""
    /** Trend: y = slope * x + intercept; r = Pearson correlation. */
    var slope = 0f; private set
    var intercept = 0f; private set
    var r = 0f; private set
    private var rText = ""
    private var x0 = 0f; private var x1 = 1f; private var y0 = 0f; private var y1 = 1f
    private var pl = 0f; private var pr = 0f; private var pt = 0f; private var pb = 0f
    private var sel = -1
    private var bubble = ""
    private val pt0 = Paint(Paint.ANTI_ALIAS_FLAG)
    private val trend = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val titleL = Theme.textPaint(ctx, TextStyle.LABEL, pal.inkSoft, Paint.Align.LEFT)
    private val titleR = Theme.textPaint(ctx, TextStyle.LABEL, pal.inkSoft, Paint.Align.RIGHT)
    private val rPaint = Theme.textPaint(ctx, TextStyle.NUMBER_SM, pal.plum, Paint.Align.RIGHT)
    override val revealMs = 1100L

    fun setData(xs: List<Float>, ys: List<Float>, labels: List<String> = emptyList(), xTitle: String = "", yTitle: String = "", animate: Boolean = true) {
        val n = min(xs.size, ys.size)
        this.xs = FloatArray(n) { xs[it] }; this.ys = FloatArray(n) { ys[it] }
        this.labels = labels; this.xTitle = xTitle; this.yTitle = yTitle
        sel = -1
        fit()
        if (animate) animateIn() else { progress = 1f; invalidate() }
        contentDescription = "Scatter plot, $n points, correlation $rText"
    }

    private fun fit() {
        val n = xs.size
        if (n == 0) { rText = ""; return }
        var mx = 0f; var my = 0f
        for (i in 0 until n) { mx += xs[i]; my += ys[i] }
        mx /= n; my /= n
        var sxx = 0f; var sxy = 0f; var syy = 0f
        for (i in 0 until n) { val a = xs[i] - mx; val b = ys[i] - my; sxx += a * a; sxy += a * b; syy += b * b }
        slope = if (sxx > 0f) sxy / sxx else 0f
        intercept = my - slope * mx
        r = if (sxx > 0f && syy > 0f) sxy / sqrt(sxx * syy) else 0f
        val ar = (abs(r) * 100f + 0.5f).toInt()
        rText = "r = " + (if (r < 0f && ar > 0) "-" else "") + (if (ar >= 100) "1.00" else "0." + ar.toString().padStart(2, '0'))
        var a = Float.MAX_VALUE; var b = -Float.MAX_VALUE; var c0 = Float.MAX_VALUE; var c1 = -Float.MAX_VALUE
        for (i in 0 until n) { a = min(a, xs[i]); b = max(b, xs[i]); c0 = min(c0, ys[i]); c1 = max(c1, ys[i]) }
        val px = max((b - a) * 0.1f, 1e-3f); val py = max((c1 - c0) * 0.12f, 1e-3f)
        x0 = a - px; x1 = b + px; y0 = c0 - py; y1 = c1 + py
    }

    private fun sx(v: Float) = pl + (v - x0) / (x1 - x0) * (pr - pl)
    private fun sy(v: Float) = pb - (v - y0) / (y1 - y0) * (pb - pt)

    override fun onDraw(c: Canvas) {
        pl = d * 10f; pr = width - d * 10f; pt = d * 30f; pb = height - d * 24f
        c.drawLine(pl, pb, pr, pb, gridPaint)
        c.drawLine(pl, pt, pl, pb, gridPaint)
        if (xTitle.isNotEmpty()) c.drawText(xTitle.uppercase(), pr, height - d * 8f, titleR)
        if (yTitle.isNotEmpty()) c.drawText(yTitle.uppercase(), pl, pt - d * 10f, titleL)
        val n = xs.size
        if (n == 0) return
        // trend line draws on after the points
        val tp = Motion.clamp01((progress - 0.45f) / 0.55f)
        if (n >= 2 && tp > 0f) {
            trend.color = trendColor; trend.strokeWidth = d * 2.5f
            val ax = x0; val bx = x0 + (x1 - x0) * tp
            c.save(); c.clipRect(pl, pt - d * 4f, pr, pb)
            c.drawLine(sx(ax), sy(slope * ax + intercept), sx(bx), sy(slope * bx + intercept), trend)
            c.restore()
            rPaint.alpha = (tp * 255).toInt()
            c.drawText(rText, pr, pt - d * 10f, rPaint)
        }
        for (i in 0 until n) {
            val local = Motion.clamp01((progress * 1.6f - i * (0.8f / n)) / 0.5f)
            val e = Motion.springEase(local)
            if (e <= 0f) continue
            val x = sx(xs[i]); val y = sy(ys[i])
            val big = i == sel
            pt0.color = withAlpha(color, 0.22f); c.drawCircle(x, y, d * (if (big) 13f else 9f) * e, pt0)
            pt0.color = if (big) darken(color, 0.15f) else color; c.drawCircle(x, y, d * (if (big) 6.5f else 5f) * e, pt0)
        }
        if (sel in 0 until n) drawBubble(c, sx(xs[sel]), sy(ys[sel]) - d * 14f, bubble)
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> return true
            MotionEvent.ACTION_UP -> {
                var best = -1; var bd = d * 32f
                for (i in xs.indices) { val dd = hypot(sx(xs[i]) - e.x, sy(ys[i]) - e.y); if (dd < bd) { bd = dd; best = i } }
                sel = if (best == sel) -1 else best
                if (sel >= 0) {
                    val lab = labels.getOrNull(sel)
                    bubble = (if (lab != null) "$lab  " else "") + xFormat(xs[sel]) + " · " + yFormat(ys[sel])
                    hapticTap(); announceForAccessibility(bubble)
                }
                invalidate(); performClick(); return true
            }
        }
        return super.onTouchEvent(e)
    }

    override fun performClick(): Boolean = super.performClick()
}

/** Macro split donut with animated sweep and centre label. */
class DonutView(ctx: Context) : ChartBase(ctx) {
    private var values = FloatArray(0)
    private var colors = IntArray(0)
    private var total = 0f
    private val arc = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.BUTT }
    private val track = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val oval = RectF()
    private val num = Theme.textPaint(ctx, TextStyle.NUMBER_L, pal.ink, Paint.Align.CENTER)
    private val cap = Theme.textPaint(ctx, TextStyle.CAPTION, pal.inkSoft, Paint.Align.CENTER)
    private var centerValue = ""; private var centerLabel = ""
    private var numDy = 0f
    override val revealMs = 950L

    fun setData(values: List<Float>, colors: List<Int>, animate: Boolean = true) {
        this.values = values.toFloatArray()
        this.colors = IntArray(values.size) { colors.getOrElse(it) { pal.accents[it % 7] } }
        total = 0f; for (v in this.values) total += max(0f, v)
        if (animate) animateIn() else { progress = 1f; invalidate() }
    }

    fun setCenter(value: String, label: String) {
        centerValue = value; centerLabel = label
        contentDescription = "$value $label"
        invalidate()
    }

    override fun onMeasure(w: Int, h: Int) {
        val s = dp(context, 160)
        setMeasuredDimension(resolveSize(s, w), resolveSize(s, h))
    }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        val r = min(w, h) / 2f
        val sw = r * 0.26f
        arc.strokeWidth = sw; track.strokeWidth = sw
        val rr = r - sw / 2f - d
        oval.set(w / 2f - rr, h / 2f - rr, w / 2f + rr, h / 2f + rr)
        num.textSize = min(rr * 0.5f, sp(context, 28f))
        cap.textSize = min(rr * 0.2f, sp(context, 12f))
        numDy = centerDy(num) - cap.textSize * 0.45f
    }

    override fun onDraw(c: Canvas) {
        track.color = pal.surfaceAlt
        c.drawOval(oval, track)
        if (total > 0f) {
            val reveal = 360f * Motion.easeOutCubic(progress)
            val gapDeg = if (values.count { it > 0f } > 1) 2.5f else 0f
            var start = 0f
            for (i in values.indices) {
                val sweep = max(0f, values[i]) / total * 360f
                val visible = min(sweep, reveal - start)
                if (visible > gapDeg) {
                    arc.color = colors[i]
                    c.drawArc(oval, -90f + start + gapDeg / 2f, visible - gapDeg, false, arc)
                }
                start += sweep
            }
        }
        val cx = width / 2f; val cy = height / 2f
        if (centerValue.isNotEmpty()) c.drawText(centerValue, cx, cy + numDy, num)
        if (centerLabel.isNotEmpty()) c.drawText(centerLabel, cx, cy + numDy + cap.textSize * 1.5f, cap)
    }
}
