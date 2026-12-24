package com.raiyan.caltrack.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.os.SystemClock
import android.view.View
import com.raiyan.caltrack.data.PoseAnim
import kotlin.math.abs
import kotlin.math.min

/**
 * Plays a [PoseAnim] (11 joints in a 100x100 box) with cubic in/out easing between key frames.
 * Thick rounded limbs, round joints, a soft ground shadow and an optional ghost of the previous frame.
 * With animations off it steps key frames without tweening.
 */
class StickFigureView(ctx: Context, anim: PoseAnim, color: Int = Theme.c(ctx).plum) : View(ctx) {
    private val pal = Theme.c(ctx)
    var anim: PoseAnim = anim
        set(v) { field = v; playMs = 0f; invalidate() }
    var color: Int = color
        set(v) { field = v; invalidate() }
    /** Draw the previous key frame faintly to show the motion path. */
    var showGhost = true
        set(v) { field = v; invalidate() }
    /** Playback speed multiplier. */
    var speed = 1f
    var isPlaying = true; private set
    private var playMs = 0f
    private var last = 0L
    private val cur = FloatArray(22)
    private val limb = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG)
    private val oval = RectF()

    init { Motion.sync(ctx); contentDescription = "Exercise demonstration" }

    fun play() { if (!isPlaying) { isPlaying = true; last = 0L; invalidate() } }
    fun pause() { isPlaying = false }
    fun toggle() = if (isPlaying) pause() else play()

    override fun onMeasure(w: Int, h: Int) {
        val d = dp(context, 160)
        setMeasuredDimension(resolveSize(d, w), resolveSize(d, h))
    }

    override fun onDraw(c: Canvas) {
        val frames = anim.frames
        if (frames.isEmpty()) return
        val now = SystemClock.uptimeMillis()
        if (isPlaying) { if (last != 0L) playMs += (now - last) * speed; last = now } else last = 0L
        val n = frames.size
        val period = anim.periodMs.coerceAtLeast(1).toFloat()
        val seg = period / n
        val tt = playMs % period
        val idx = (tt / seg).toInt().coerceIn(0, n - 1)
        val u = (tt - idx * seg) / seg
        val a = frames[idx]; val b = frames[(idx + 1) % n]
        val reduced = Motion.reduced
        val e = if (reduced || n == 1) 0f else Motion.easeInOutCubic(u)
        for (j in 0 until 22) {
            val av = a.getOrElse(j) { 0f }; val bv = b.getOrElse(j) { av }
            cur[j] = av + (bv - av) * e
        }
        val s = min(width, height) / 100f
        c.save()
        c.translate((width - 100f * s) / 2f, (height - 100f * s) / 2f)
        c.scale(s, s)
        // ground shadow under the feet
        val fx = (cur[16] + cur[20]) / 2f
        val spread = abs(cur[16] - cur[20])
        val lift = Motion.clamp01((92f - min(cur[17], cur[21])) / 20f)
        dot.color = withAlpha(pal.ink, 0.10f * (1f - lift * 0.6f))
        val hw = (spread / 2f + 12f) * (1f - lift * 0.3f)
        oval.set(fx - hw, 91f, fx + hw, 96f); c.drawOval(oval, dot)

        if (showGhost && n > 1 && !reduced) drawFigure(c, a, withAlpha(color, 0.14f), withAlpha(color, 0.14f), false)
        drawFigure(c, cur, color, blend(color, pal.bg, 0.38f), true)
        c.restore()
        if (isPlaying && isShown && n > 1) {
            if (reduced) postInvalidateDelayed(seg.toLong().coerceAtLeast(16L)) else postInvalidateOnAnimation()
        }
    }

    private fun drawFigure(c: Canvas, p: FloatArray, front: Int, back: Int, joints: Boolean) {
        if (p.size < 22) return
        limb.strokeWidth = 6f
        // far side (viewer's right) first, lighter
        limb.color = back
        seg(c, p, 1, 4); seg(c, p, 4, 5); seg(c, p, 6, 9); seg(c, p, 9, 10)
        // torso
        limb.color = front; limb.strokeWidth = 7.5f
        seg(c, p, 1, 6)
        limb.strokeWidth = 6f
        seg(c, p, 1, 2); seg(c, p, 2, 3); seg(c, p, 6, 7); seg(c, p, 7, 8)
        // head
        dot.color = front
        c.drawCircle(p[0], p[1], 7.2f, dot)
        if (joints) {
            dot.color = lighten(front, 0.45f)
            for (j in JOINTS) c.drawCircle(p[j * 2], p[j * 2 + 1], 1.7f, dot)
        }
    }

    private fun seg(c: Canvas, p: FloatArray, i: Int, j: Int) = c.drawLine(p[i * 2], p[i * 2 + 1], p[j * 2], p[j * 2 + 1], limb)

    private companion object { val JOINTS = intArrayOf(2, 4, 7, 9, 6) }
}
