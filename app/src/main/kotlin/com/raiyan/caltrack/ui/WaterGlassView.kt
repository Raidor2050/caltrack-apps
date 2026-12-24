package com.raiyan.caltrack.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.os.SystemClock
import android.view.View
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/**
 * Tall glass with two-layer sine liquid. `setLevel(0.6f)` springs the level with a slosh;
 * rising levels rain drops in. Tick marks every quarter.
 */
class WaterGlassView(ctx: Context) : View(ctx) {
    private val pal = Theme.c(ctx)
    private val level = Spring(70f, 0.55f, 0.0005f) { invalidate() }
    private val outline = Path()
    private val inner = Path()
    private val back = Path()
    private val front = Path()
    private val glassFill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glassLine = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val liquid = Paint(Paint.ANTI_ALIAS_FLAG)
    private val tick = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND }
    private var top = 0f; private var bottom = 0f; private var left = 0f; private var right = 0f; private var taper = 0f
    private var slosh = 0f
    private var lastFrame = 0L
    /** Liquid colour (defaults to sky). */
    var color = pal.sky
        set(v) { field = v; invalidate() }

    // drop particles: x, y, vy, alive
    private val dx = FloatArray(14); private val dy = FloatArray(14); private val dv = FloatArray(14); private val dAlive = BooleanArray(14)

    init { Motion.sync(ctx); contentDescription = "Water glass" }

    /** Current target level 0..1. */
    val levelValue get() = level.target

    /** Spring the liquid to [v] (0..1). Rising levels spawn drops. */
    fun setLevel(v: Float, animate: Boolean = true) {
        val nv = v.coerceIn(0f, 1f)
        if (!animate || Motion.reduced) { level.snapTo(nv); invalidate(); return }
        if (nv > level.target + 0.001f) spawnDrops(5)
        slosh = min(1.4f, slosh + 0.9f)
        level.animateTo(nv)
        contentDescription = "Water ${(nv * 100).toInt()} percent"
        invalidate()
    }

    private fun spawnDrops(n: Int) {
        var made = 0
        for (i in dAlive.indices) {
            if (made >= n) break
            if (dAlive[i]) continue
            dAlive[i] = true
            dx[i] = width / 2f + (Random.nextFloat() - 0.5f) * (right - left) * 0.5f
            dy[i] = top - dpf(context, 10f) - made * dpf(context, 16f)
            dv[i] = dpf(context, 60f) * Random.nextFloat()
            made++
        }
    }

    override fun onMeasure(w: Int, h: Int) {
        setMeasuredDimension(resolveSize(dp(context, 130), w), resolveSize(dp(context, 210), h))
    }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        val stroke = dpf(context, 3f)
        glassLine.strokeWidth = stroke
        val gw = min(w * 0.8f, h * 0.62f)
        left = (w - gw) / 2f; right = left + gw
        top = dpf(context, 12f); bottom = h - dpf(context, 6f)
        taper = gw * 0.08f
        val r = gw * 0.16f
        outline.reset()
        outline.moveTo(left, top)
        outline.lineTo(left + taper, bottom - r)
        outline.quadTo(left + taper, bottom, left + taper + r, bottom)
        outline.lineTo(right - taper - r, bottom)
        outline.quadTo(right - taper, bottom, right - taper, bottom - r)
        outline.lineTo(right, top)
        inner.reset(); inner.addPath(outline); inner.close()
        tick.strokeWidth = dpf(context, 2f)
    }

    private fun buildWave(p: Path, surface: Float, amp: Float, phase: Float, freq: Float) {
        p.reset()
        p.moveTo(left - 2f, surface)
        val step = (right - left) / 24f
        var x = left - 2f
        while (x <= right + 2f) {
            p.lineTo(x, surface + amp * sin(phase + (x - left) / (right - left) * freq * 2f * PI.toFloat()))
            x += step
        }
        p.lineTo(right + 2f, bottom + 2f); p.lineTo(left - 2f, bottom + 2f); p.close()
    }

    override fun onDraw(c: Canvas) {
        val now = SystemClock.uptimeMillis()
        val dt = if (lastFrame == 0L) 0.016f else ((now - lastFrame) / 1000f).coerceAtMost(0.05f)
        lastFrame = now
        val reduced = Motion.reduced
        slosh *= exp(-dt * 1.6f)
        val t = now / 1000f
        val d = context.resources.displayMetrics.density
        val lv = level.value
        val surface = bottom - Motion.clamp01(lv) * (bottom - top - d * 10f)
        val amp = if (reduced) d * 2f else d * (2.2f + slosh * 7f + min(abs(level.velocity) * 18f, 8f))

        glassFill.color = withAlpha(color, if (pal.isDark) 0.10f else 0.06f)
        c.drawPath(inner, glassFill)
        if (lv > 0.002f) {
            c.save(); c.clipPath(inner)
            buildWave(back, surface - d * 2f, amp * 0.8f, -t * 2.3f + 1.7f, 1.3f)
            buildWave(front, surface, amp, t * 3.1f, 1.0f)
            liquid.color = withAlpha(color, 0.38f); c.drawPath(back, liquid)
            liquid.color = withAlpha(color, 0.85f); c.drawPath(front, liquid)
            c.restore()
        }
        // drops
        var anyDrop = false
        liquid.color = color
        for (i in dAlive.indices) {
            if (!dAlive[i]) continue
            anyDrop = true
            dv[i] += d * 1600f * dt
            dy[i] += dv[i] * dt
            if (dy[i] >= surface) { dAlive[i] = false; slosh = min(1.6f, slosh + 0.18f); continue }
            if (dy[i] > top - d * 4f) c.drawCircle(dx[i], dy[i], d * 3.5f, liquid)
        }
        // ticks
        tick.color = withAlpha(pal.ink, 0.22f)
        for (q in 1..3) {
            val y = bottom - q / 4f * (bottom - top - d * 10f)
            val x = right - taper * (1f - (y - top) / (bottom - top)) - d * 8f
            c.drawLine(x - d * (if (q == 2) 14f else 9f), y, x, y, tick)
        }
        // glass outline + highlight
        glassLine.color = withAlpha(pal.ink, if (pal.isDark) 0.35f else 0.18f)
        c.drawPath(outline, glassLine)
        glassLine.color = withAlpha(0xFFFFFFFF.toInt(), 0.55f)
        c.drawLine(left + taper * 0.4f + d * 9f, top + d * 14f, left + taper * 0.9f + d * 9f, bottom - d * 30f, glassLine)

        if (!reduced || anyDrop) {
            val calm = !anyDrop && slosh < 0.05f && !level.isRunning
            gate.next(if (calm) 30 else 60)
        }
    }

    private val gate = FrameGate(this)
    override fun onAttachedToWindow() { super.onAttachedToWindow(); gate.attach() }
    override fun onDetachedFromWindow() { gate.detach(); super.onDetachedFromWindow() }
    override fun onVisibilityAggregated(isVisible: Boolean) { super.onVisibilityAggregated(isVisible); gate.onVisibility(isVisible) }
    override fun onWindowVisibilityChanged(visibility: Int) { super.onWindowVisibilityChanged(visibility); gate.onVisibility(visibility == VISIBLE) }
}
