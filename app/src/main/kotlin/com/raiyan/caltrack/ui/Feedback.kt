package com.raiyan.caltrack.ui

import android.app.Activity
import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.widget.FrameLayout
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.sin

/**
 * Battery guard for views that redraw every frame. Call [next] at the end of onDraw instead of
 * postInvalidateOnAnimation: it only schedules another frame while the view is actually on screen
 * (shown, window visible, not scrolled out of its parents' clip) and resumes by itself on scroll,
 * visibility or window changes. Forward [onVisibility] from onVisibilityAggregated / onWindowVisibilityChanged.
 */
class FrameGate(private val view: View) : ViewTreeObserver.OnScrollChangedListener, ViewTreeObserver.OnGlobalLayoutListener {
    /** True while frames are paused because the view is off screen. */
    var paused = false; private set
    private val r = Rect()
    private var observer: ViewTreeObserver? = null

    /** On screen right now (cheap: one visible-rect walk). */
    fun onScreen(): Boolean =
        view.isAttachedToWindow && view.isShown && view.windowVisibility == View.VISIBLE && view.alpha > 0f && view.getLocalVisibleRect(r)

    /** Schedule the next frame at [fps] (≥60 uses vsync) if visible; otherwise pause until it reappears. */
    fun next(fps: Int = 60) {
        if (!onScreen()) { paused = true; return }
        paused = false
        view.removeCallbacks(tick)
        if (fps >= 60) view.postInvalidateOnAnimation() else view.postDelayed(tick, 1000L / fps.coerceAtLeast(1))
    }

    /** One pending slow-frame tick at most (springs may draw in between without stacking ticks). */
    private val tick = Runnable { view.invalidate() }

    /** Wake up if we were paused and are visible again. */
    fun resume() { if (paused && onScreen()) { paused = false; view.invalidate() } }

    fun onVisibility(visible: Boolean) { if (visible) resume() }

    /** Call from onAttachedToWindow. */
    fun attach() {
        detach()
        val o = view.viewTreeObserver
        o.addOnScrollChangedListener(this); o.addOnGlobalLayoutListener(this)
        observer = o
        paused = false
        view.invalidate()
    }

    /** Call from onDetachedFromWindow. */
    fun detach() {
        view.removeCallbacks(tick)
        val o = observer ?: return
        if (o.isAlive) { o.removeOnScrollChangedListener(this); o.removeOnGlobalLayoutListener(this) }
        observer = null
    }

    override fun onScrollChanged() = resume()
    override fun onGlobalLayout() = resume()
}

/**
 * Animated success mark: the ring draws, the disc pops, the check strokes in, and a small ring of
 * particles flies out. A deliberate celebration (~1 s), with a success haptic as the check lands.
 * `CheckBurst.play(activity, saveButton)` or `CheckBurst.play(activity)` for the screen centre.
 */
class CheckBurst private constructor(ctx: Context, private val color: Int, sizeDp: Float) : View(ctx) {
    private val pal = Theme.c(ctx)
    private val d = ctx.resources.displayMetrics.density
    private val r = sizeDp * d / 2f
    private var cx = 0f; private var cy = 0f
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 3.5f * d; strokeCap = Paint.Cap.ROUND; this.color = color }
    private val disc = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }
    private val tick = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 5f * d; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND; this.color = onColor(color) }
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG)
    private val oval = RectF()
    private val check = Path()
    private val seg = Path()
    private var pm: PathMeasure? = null
    private var start = 0L
    private var buzzed = false
    /** Reduced motion: draw the finished mark, no movement. */
    private var still = false
    private val total = 1050L
    private val colors = intArrayOf(pal.mint, pal.sun, pal.sky, pal.coral, pal.plum, pal.rose)

    init { isClickable = false; isFocusable = false; importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }

    private fun place(x: Float, y: Float) {
        cx = x; cy = y
        check.reset()
        check.moveTo(cx - r * 0.42f, cy + r * 0.02f)
        check.lineTo(cx - r * 0.12f, cy + r * 0.32f)
        check.lineTo(cx + r * 0.46f, cy - r * 0.3f)
        pm = PathMeasure(check, false)
        start = SystemClock.uptimeMillis()
    }

    override fun onDraw(c: Canvas) {
        val t = if (still) 520f else (SystemClock.uptimeMillis() - start).toFloat()
        if (t >= total) { (parent as? ViewGroup)?.removeView(this); return }
        val out = Motion.smooth(860f, total.toFloat(), t)          // exit 860..1050
        val exitScale = 1f - 0.25f * out
        val alphaAll = 1f - out
        // anticipation: the mark gathers in a little just before the disc pops, then pops as the check lands
        val gather = if (still) 0f else bell(120f, 300f, t)
        val pop = if (still) 0f else bell(430f, 680f, t)
        val k = exitScale * (1f - 0.06f * gather + 0.1f * pop)
        c.save(); c.scale(k, k, cx, cy)
        // 1) ring draws 0..220 ms
        val pr = Motion.easeOutCubic(t / 220f)
        ring.alpha = (255 * alphaAll * (1f - Motion.smooth(200f, 320f, t))).toInt()
        oval.set(cx - r, cy - r, cx + r, cy + r)
        if (pr > 0f) c.drawArc(oval, -90f, 360f * pr, false, ring)
        // 2) disc pops 160..420 ms with overshoot
        val pd = Motion.springEase((t - 160f) / 260f)
        if (t > 160f) { disc.alpha = (255 * alphaAll).toInt(); c.drawCircle(cx, cy, r * pd, disc) }
        // 3) check strokes in 280..460 ms
        val pc = Motion.easeInOutCubic((t - 280f) / 180f)
        val m = pm
        if (m != null && pc > 0f) {
            seg.reset(); m.getSegment(0f, m.length * pc, seg, true)
            tick.alpha = (255 * alphaAll).toInt(); c.drawPath(seg, tick)
        }
        if (!buzzed && t >= 440f) { buzzed = true; hapticSuccess() }
        // 4) particle ring 380..900 ms
        val pp = Motion.clamp01((t - 380f) / 520f)
        if (!still && pp > 0f && pp < 1f) {
            val e = Motion.easeOutCubic(pp)
            for (i in 0 until 10) {
                val a = i * (2f * PI.toFloat() / 10f) - PI.toFloat() / 2f
                val dist = r * (1.15f + 0.75f * e)
                dot.color = withAlpha(colors[i % colors.size], (1f - pp) * alphaAll)
                val s = d * (if (i % 2 == 0) 4.2f else 3f) * (1f - 0.5f * pp)
                c.drawCircle(cx + cos(a) * dist, cy + sin(a) * dist, s, dot)
            }
        }
        c.restore()
        if (!still) postInvalidateOnAnimation()
    }

    private fun bell(a: Float, b: Float, x: Float): Float { val m = (a + b) / 2f; return Motion.smooth(a, m, x) * (1f - Motion.smooth(m, b, x)) }

    companion object {
        /** Play over [activity], centred on [anchor] (or the window centre when null). */
        fun play(activity: Activity, anchor: View? = null, color: Int = Theme.c(activity).mint, sizeDp: Float = 76f) {
            val decor = activity.window.decorView as ViewGroup
            val x: Float; val y: Float
            if (anchor != null && anchor.isAttachedToWindow) {
                val a = IntArray(2); anchor.getLocationInWindow(a)
                x = a[0] + anchor.width / 2f; y = a[1] + anchor.height / 2f
            } else { x = decor.width / 2f; y = decor.height * 0.45f }
            playAt(activity, x, y, color, sizeDp)
        }

        /** Play centred at window coordinates. */
        fun playAt(activity: Activity, x: Float, y: Float, color: Int = Theme.c(activity).mint, sizeDp: Float = 76f) {
            Motion.sync(activity)
            val decor = activity.window.decorView as ViewGroup
            val v = CheckBurst(activity, color, sizeDp)
            decor.addView(v, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            v.place(x, y)
            if (Motion.reduced) {
                // no motion: a still finished mark for a moment, still with the haptic
                v.still = true; v.buzzed = true
                decor.hapticSuccess()
                v.postDelayed({ (v.parent as? ViewGroup)?.removeView(v) }, 700L)
            }
            v.announceForAccessibility("Saved")
            v.postInvalidateOnAnimation()
        }
    }
}

/**
 * Skeleton "bone" for loading states: a soft rounded block with a faint highlight sweeping across.
 * All bones on screen share one clock and screen-space band, so a skeleton shimmers as one surface.
 * `Shimmer(ctx)` (set its size with layout params) or [Shimmer.skeleton] for a ready list placeholder.
 */
class Shimmer(ctx: Context, radiusDp: Float = 10f, var circle: Boolean = false) : View(ctx) {
    private val pal = Theme.c(ctx)
    private val base = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = pal.surfaceAlt }
    private val band = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
    private val radius = dpf(ctx, radiusDp)
    private val loc = IntArray(2)
    private val m = Matrix()
    private val gate = FrameGate(this)
    private val bandW = dpf(ctx, 160f)
    private val screenW = ctx.resources.displayMetrics.widthPixels.toFloat()

    init {
        Motion.sync(ctx)
        val hi = if (pal.isDark) withAlpha(0xFFFFFFFF.toInt(), 0.06f) else withAlpha(0xFFFFFFFF.toInt(), 0.65f)
        band.shader = LinearGradient(0f, 0f, bandW, 0f, intArrayOf(0x00FFFFFF, hi, 0x00FFFFFF), floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP)
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    override fun onMeasure(w: Int, h: Int) {
        setMeasuredDimension(resolveSize(dp(context, 120), w), resolveSize(dp(context, 14), h))
    }

    override fun onAttachedToWindow() { super.onAttachedToWindow(); gate.attach() }
    override fun onDetachedFromWindow() { gate.detach(); super.onDetachedFromWindow() }
    override fun onVisibilityAggregated(isVisible: Boolean) { super.onVisibilityAggregated(isVisible); gate.onVisibility(isVisible) }

    override fun onDraw(c: Canvas) {
        rect.set(0f, 0f, width.toFloat(), height.toFloat())
        val rr = if (circle) min(width, height) / 2f else min(radius, height / 2f)
        c.drawRoundRect(rect, rr, rr, base)
        if (Motion.reduced) return
        val period = 1500f
        val t = (SystemClock.uptimeMillis() % period.toLong()) / period
        val travel = Motion.easeInOutCubic(min(1f, t / 0.8f))          // 20% rest between sweeps
        getLocationInWindow(loc)
        val x = -bandW + (screenW + bandW * 2f) * travel - loc[0]
        m.setTranslate(x, 0f); band.shader.setLocalMatrix(m)
        c.drawRoundRect(rect, rr, rr, band)
        gate.next()
    }

    companion object {
        /** A list-row skeleton: [rows] × (circle + two lines). Remove it when the data arrives. */
        fun skeleton(ctx: Context, rows: Int = 3): View {
            val col = android.widget.LinearLayout(ctx).apply { orientation = android.widget.LinearLayout.VERTICAL }
            col.contentDescription = "Loading"
            for (i in 0 until rows) {
                val row = android.widget.LinearLayout(ctx).apply { orientation = android.widget.LinearLayout.HORIZONTAL; gravity = android.view.Gravity.CENTER_VERTICAL }
                row.addView(Shimmer(ctx, circle = true), android.widget.LinearLayout.LayoutParams(dp(ctx, 44), dp(ctx, 44)))
                val lines = android.widget.LinearLayout(ctx).apply { orientation = android.widget.LinearLayout.VERTICAL }
                lines.addView(Shimmer(ctx), android.widget.LinearLayout.LayoutParams(-1, dp(ctx, 14)).apply { rightMargin = dp(ctx, 40 + (i % 2) * 30) })
                lines.addView(Shimmer(ctx), android.widget.LinearLayout.LayoutParams(dp(ctx, 110 - i * 12), dp(ctx, 11)).apply { topMargin = dp(ctx, 9) })
                row.addView(lines, android.widget.LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = dp(ctx, 14) })
                col.addView(row, android.widget.LinearLayout.LayoutParams(-1, -2).apply { topMargin = if (i == 0) 0 else dp(ctx, 16) })
            }
            return col
        }
    }
}

/**
 * Rolling-digit number: every digit is a column that springs vertically to its new digit, always
 * rolling in the direction the value moved (up = increase). Tabular figures, so nothing jitters;
 * commas, [prefix] and [suffix] stay still. `OdometerText(ctx, TextStyle.NUMBER_L).setValue(1840)`.
 */
class OdometerText(ctx: Context, style: TextStyle = TextStyle.NUMBER_XL, color: Int = Theme.c(ctx).ink) : View(ctx) {
    var prefix: String = ""
        set(v) { field = v; rebuild(false) }
    var suffix: String = ""
        set(v) { field = v; rebuild(false) }
    /** Formats the integer (default "1,234"). */
    var format: (Int) -> String = { Fmt.int(it.toFloat()) }
    /** Final value. */
    var value = 0; private set
    var color: Int = color
        set(v) { field = v; paint.color = v; invalidate() }

    private val paint = Theme.textPaint(ctx, style, color)
    private val fm = paint.fontMetrics
    private val lineH = fm.descent - fm.ascent
    private var str = ""
    private var textW = 0f
    /** Per-character columns, indexed from the RIGHT so growing numbers keep their units column. */
    private val cols = ArrayList<Col>()
    private val shift = Spring(420f, 0.85f, 0.5f) { invalidate() }

    private inner class Col {
        var ch = ' '
        var isDigit = false
        var w = 0f
        val pos = Spring(300f, 0.74f, 0.004f) { invalidate() }
        val appear = Spring(380f, 0.8f, 0.004f) { invalidate() }
    }

    init { Motion.sync(ctx); importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES; rebuild(false) }

    /** Roll to [v]. */
    fun setValue(v: Int, animate: Boolean = true) {
        val up = v >= value
        value = v
        rebuild(animate && isAttachedToWindow && !Motion.reduced, up)
    }

    private fun rebuild(animate: Boolean, up: Boolean = true) {
        val oldW = textW
        str = prefix + format(value) + suffix
        contentDescription = str
        val n = str.length
        while (cols.size < n) cols.add(Col().also { it.appear.snapTo(if (animate) 0f else 1f) })
        while (cols.size > n) { val c = cols.removeAt(cols.size - 1); c.pos.cancel(); c.appear.cancel() }
        var w = 0f
        for (k in 0 until n) {
            val ch = str[n - 1 - k]
            val col = cols[k]
            col.w = paint.measureText(ch.toString())
            w += col.w
            col.ch = ch
            val digit = ch in '0'..'9'
            if (digit) {
                val target = (ch - '0').toFloat()
                if (!col.isDigit || !animate) col.pos.snapTo(if (animate) (if (up) target - 3f else target + 3f) else target)
                if (animate) {
                    // move the shortest way in the value's direction
                    val cur = col.pos.target
                    val curD = ((cur % 10f) + 10f) % 10f
                    var delta = target - curD
                    if (up && delta < 0f) delta += 10f
                    if (!up && delta > 0f) delta -= 10f
                    col.pos.stiffness = 300f - k * 12f
                    col.pos.animateTo(cur + delta)
                } else col.pos.snapTo(target)
            }
            col.isDigit = digit
            if (animate) col.appear.animateTo(1f) else col.appear.snapTo(1f)
        }
        textW = w
        if (animate && oldW > 0f && abs(oldW - w) > 0.5f) { shift.snapTo(oldW - w); shift.animateTo(0f) } else shift.snapTo(0f)
        requestLayout(); invalidate()
    }

    override fun onMeasure(w: Int, h: Int) {
        val dw = (textW + paddingLeft + paddingRight + 1f).toInt()
        val dh = (lineH + paddingTop + paddingBottom + 0.5f).toInt()
        setMeasuredDimension(resolveSize(dw, w), resolveSize(dh, h))
    }

    override fun onDraw(c: Canvas) {
        val top = paddingTop.toFloat()
        val baseY = top - fm.ascent
        c.save()
        c.clipRect(0f, top, width.toFloat(), top + lineH)
        // right edge of the text; [shift] eases the jump when the string length changes
        var x = paddingLeft + textW - shift.value
        for (k in 0 until cols.size) {
            val col = cols[k]
            x -= col.w
            val a = Motion.clamp01(col.appear.value)
            if (!col.isDigit) {
                paint.color = withAlpha(color, a)
                c.drawText(col.ch.toString(), x, baseY, paint)
                continue
            }
            val v = col.pos.value
            val b = floor(v)
            val f = v - b
            val d0 = (((b.toInt() % 10) + 10) % 10)
            val d1 = (d0 + 1) % 10
            if (f < 0.001f) {
                paint.color = withAlpha(color, a)
                c.drawText(DIGITS[d0], x, baseY, paint)
            } else {
                paint.color = withAlpha(color, a * (1f - f))
                c.drawText(DIGITS[d0], x, baseY - f * lineH, paint)
                paint.color = withAlpha(color, a * f)
                c.drawText(DIGITS[d1], x, baseY + (1f - f) * lineH, paint)
            }
        }
        c.restore()
        paint.color = color
    }

    override fun onDetachedFromWindow() {
        for (col in cols) { col.pos.snapTo(col.pos.target); col.appear.snapTo(1f) }
        shift.snapTo(0f)
        super.onDetachedFromWindow()
    }

    private companion object { val DIGITS = Array(10) { it.toString() } }
}
