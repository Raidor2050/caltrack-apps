package com.raiyan.caltrack.ui

import android.animation.ValueAnimator
import android.app.Activity
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.drawable.GradientDrawable
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/** Particle shapes for [HeartsView]. */
enum class Particle { HEART, DROP, SPARKLE, STAR, DOT }

/**
 * Cute particle layer: hearts, water drops, sparkles. Fixed-size pools, no allocation while drawing,
 * stops redrawing when nothing is alive. Use the shared window layer via [Hearts.burst] / [Hearts.burstFrom],
 * or add your own instance and call [rain] for a gentle stream floating up from the bottom.
 */
class HeartsView(ctx: Context) : View(ctx) {
    private val cap = 160
    private val px = FloatArray(cap); private val py = FloatArray(cap)
    private val vx = FloatArray(cap); private val vy = FloatArray(cap)
    private val grav = FloatArray(cap); private val sway = FloatArray(cap); private val phase = FloatArray(cap)
    private val rot = FloatArray(cap); private val vr = FloatArray(cap)
    private val life = FloatArray(cap); private val maxLife = FloatArray(cap)
    private val col = IntArray(cap); private val shape = IntArray(cap); private val size = FloatArray(cap)
    private var head = 0
    private var last = 0L
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val d = ctx.resources.displayMetrics.density
    private val heart = Path(); private val drop = Path(); private val sparkle = Path(); private val star = Path()

    // rain emitter state
    private var rainUntil = 0L
    private var rainShape = Particle.HEART
    private var rainColors = intArrayOf(0)
    private var rainAcc = 0f
    private var rainRate = 6f

    init {
        isClickable = false; isFocusable = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        // unit shapes (radius ~1)
        heart.moveTo(0f, 0.95f)
        heart.cubicTo(-0.35f, 0.62f, -1f, 0.25f, -1f, -0.28f)
        heart.cubicTo(-1f, -0.72f, -0.62f, -1f, -0.3f, -1f)
        heart.cubicTo(-0.12f, -1f, 0f, -0.86f, 0f, -0.64f)
        heart.cubicTo(0f, -0.86f, 0.12f, -1f, 0.3f, -1f)
        heart.cubicTo(0.62f, -1f, 1f, -0.72f, 1f, -0.28f)
        heart.cubicTo(1f, 0.25f, 0.35f, 0.62f, 0f, 0.95f); heart.close()
        drop.moveTo(0f, -1.1f)
        drop.cubicTo(0.25f, -0.6f, 0.8f, -0.05f, 0.8f, 0.35f)
        drop.cubicTo(0.8f, 0.8f, 0.44f, 1f, 0f, 1f)
        drop.cubicTo(-0.44f, 1f, -0.8f, 0.8f, -0.8f, 0.35f)
        drop.cubicTo(-0.8f, -0.05f, -0.25f, -0.6f, 0f, -1.1f); drop.close()
        sparkle.moveTo(0f, -1f); sparkle.quadTo(0.12f, -0.12f, 1f, 0f); sparkle.quadTo(0.12f, 0.12f, 0f, 1f)
        sparkle.quadTo(-0.12f, 0.12f, -1f, 0f); sparkle.quadTo(-0.12f, -0.12f, 0f, -1f); sparkle.close()
        for (i in 0 until 10) {
            val r = if (i % 2 == 0) 1f else 0.45f
            val a = -PI.toFloat() / 2f + i * PI.toFloat() / 5f
            if (i == 0) star.moveTo(cos(a) * r, sin(a) * r) else star.lineTo(cos(a) * r, sin(a) * r)
        }
        star.close()
    }

    private fun spawn(x: Float, y: Float, svx: Float, svy: Float, g: Float, s: Particle, color: Int, sz: Float, lifeS: Float) {
        val i = head; head = (head + 1) % cap
        px[i] = x; py[i] = y; vx[i] = svx; vy[i] = svy; grav[i] = g
        sway[i] = d * (6f + Random.nextFloat() * 14f); phase[i] = Random.nextFloat() * 6.28f
        rot[i] = (Random.nextFloat() - 0.5f) * 40f; vr[i] = (Random.nextFloat() - 0.5f) * 120f
        maxLife[i] = lifeS; life[i] = lifeS
        col[i] = color; shape[i] = s.ordinal; size[i] = sz
    }

    /** Burst [count] particles from (x, y) in this view's coordinates, flying up and out, then floating away. */
    fun burst(x: Float, y: Float, s: Particle, colors: IntArray, count: Int = 14) {
        Motion.sync(context)
        if (Motion.reduced || colors.isEmpty()) return
        for (k in 0 until count) {
            val a = (-90f + (Random.nextFloat() - 0.5f) * 120f) * (PI.toFloat() / 180f)
            val sp = d * (180f + Random.nextFloat() * 320f)
            val g = if (s == Particle.HEART) -d * 60f else d * 260f   // hearts float up, others arc down
            spawn(x, y, cos(a) * sp, sin(a) * sp, g, s, colors[Random.nextInt(colors.size)],
                d * (7f + Random.nextFloat() * 7f), 1.1f + Random.nextFloat() * 0.7f)
        }
        last = 0L
        postInvalidateOnAnimation()
    }

    /** Gentle stream of particles rising from the bottom edge for [durationMs]. */
    fun rain(s: Particle, colors: IntArray, durationMs: Long = 4000L, perSecond: Float = 7f) {
        Motion.sync(context)
        if (Motion.reduced || colors.isEmpty()) return
        rainShape = s; rainColors = colors; rainRate = perSecond
        rainUntil = SystemClock.uptimeMillis() + durationMs
        last = 0L
        postInvalidateOnAnimation()
    }

    /** Stop emitting (live particles finish). */
    fun stopRain() { rainUntil = 0L }

    override fun onDetachedFromWindow() { rainUntil = 0L; for (i in 0 until cap) life[i] = 0f; super.onDetachedFromWindow() }

    override fun onDraw(c: Canvas) {
        val now = SystemClock.uptimeMillis()
        val dt = if (last == 0L) 0.016f else ((now - last) / 1000f).coerceAtMost(0.05f)
        last = now
        if (now < rainUntil && width > 0) {
            rainAcc += dt * rainRate
            while (rainAcc >= 1f) {
                rainAcc -= 1f
                val sz = d * (9f + Random.nextFloat() * 12f)
                spawn(Random.nextFloat() * width, height + sz, 0f, -d * (70f + Random.nextFloat() * 90f), -d * 12f,
                    rainShape, rainColors[Random.nextInt(rainColors.size)], sz, 3.2f + Random.nextFloat() * 1.6f)
            }
        }
        var alive = 0
        for (i in 0 until cap) {
            if (life[i] <= 0f) continue
            life[i] -= dt
            if (life[i] <= 0f) continue
            alive++
            vy[i] += grav[i] * dt
            vx[i] *= 1f - 2.2f * dt; vy[i] *= 1f - 1.1f * dt
            px[i] += vx[i] * dt; py[i] += vy[i] * dt
            rot[i] += vr[i] * dt
            val age = maxLife[i] - life[i]
            val grow = Motion.easeOutBack(min(1f, age / 0.25f))
            val fade = min(1f, life[i] / 0.5f)
            paint.color = withAlpha(col[i], fade * (col[i] ushr 24) / 255f)
            val s = size[i] * grow
            val x = px[i] + sin(age * 3.1f + phase[i]) * sway[i] * min(1f, age)
            c.save(); c.translate(x, py[i]); c.rotate(rot[i]); c.scale(s, s)
            when (shape[i]) {
                0 -> c.drawPath(heart, paint)
                1 -> c.drawPath(drop, paint)
                2 -> c.drawPath(sparkle, paint)
                3 -> c.drawPath(star, paint)
                else -> c.drawCircle(0f, 0f, 0.6f, paint)
            }
            c.restore()
        }
        if (alive > 0 || now < rainUntil) postInvalidateOnAnimation()
    }

    companion object {
        private fun layer(activity: Activity): HeartsView {
            val decor = activity.window.decorView as ViewGroup
            for (i in 0 until decor.childCount) { val ch = decor.getChildAt(i); if (ch is HeartsView) { ch.bringToFront(); return ch } }
            return HeartsView(activity).also {
                decor.addView(it, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            }
        }
        /** Burst over the whole window at window coordinates. */
        fun burst(activity: Activity, x: Float, y: Float, s: Particle, colors: IntArray, count: Int = 14) =
            runCatching { layer(activity).burst(x, y, s, colors, count) }

        /** Burst from the centre of [from]. */
        fun burstFrom(activity: Activity, from: View, s: Particle, colors: IntArray, count: Int = 14) {
            val a = IntArray(2); from.getLocationInWindow(a)
            burst(activity, a[0] + from.width / 2f, a[1] + from.height / 2f, s, colors, count)
        }
    }
}

/** Short alias namespace so call sites read nicely: `Hearts.burstFrom(a, button, Particle.HEART, colors)`. */
object Hearts {
    fun burstFrom(activity: Activity, from: View, s: Particle = Particle.HEART, colors: IntArray = love(activity), count: Int = 14) =
        HeartsView.burstFrom(activity, from, s, colors, count)
    /** Rose, coral and plum: the love palette. */
    fun love(ctx: Context): IntArray = Theme.c(ctx).let { intArrayOf(it.rose, it.coral, lighten(it.rose, 0.3f), it.plum) }
    fun water(ctx: Context): IntArray = Theme.c(ctx).let { intArrayOf(it.sky, lighten(it.sky, 0.35f), it.teal) }
    fun sparkle(ctx: Context): IntArray = Theme.c(ctx).let { intArrayOf(it.sun, it.mint, it.sky, it.rose) }
    fun warm(ctx: Context): IntArray = Theme.c(ctx).let { intArrayOf(it.sun, it.coral, lighten(it.sun, 0.3f)) }
}

/**
 * Soft attention pulse: [this] breathes (scale 1 → [amount]) and its background [drawable]'s stroke glows in [color].
 * Runs only while attached and only when animations are on. Returns a function that stops it.
 */
fun View.glowPulse(color: Int, drawable: GradientDrawable? = null, amount: Float = 1.035f, periodMs: Long = 1600L): () -> Unit {
    Motion.sync(context)
    val self = this
    val strokeW = dp(context, 2)
    if (!ValueAnimator.areAnimatorsEnabled() || Motion.reduced) {
        drawable?.setStroke(strokeW, withAlpha(color, 0.7f)); return {}
    }
    val anim = ValueAnimator.ofFloat(0f, 1f).setDuration(periodMs)
    anim.repeatCount = ValueAnimator.INFINITE
    anim.addUpdateListener {
        val t = it.animatedValue as Float
        val k = (1f - cos(t * 2f * PI.toFloat())) / 2f
        val s = 1f + (amount - 1f) * k
        self.scaleX = s; self.scaleY = s
        drawable?.setStroke(strokeW, withAlpha(color, 0.25f + 0.6f * k))
    }
    val l = object : View.OnAttachStateChangeListener {
        override fun onViewAttachedToWindow(v: View) { if (!anim.isStarted) anim.start() }
        override fun onViewDetachedFromWindow(v: View) { anim.cancel() }
    }
    addOnAttachStateChangeListener(l)
    if (isAttachedToWindow) anim.start()
    return { removeOnAttachStateChangeListener(l); anim.cancel(); self.scaleX = 1f; self.scaleY = 1f; drawable?.setStroke(0, 0) }
}

/** Gentle floating bob (translationY ± [dpAmp]) while attached, e.g. for a hint emoji. */
fun View.floatBob(dpAmp: Float = 3f, periodMs: Long = 2400L) {
    Motion.sync(context)
    if (!ValueAnimator.areAnimatorsEnabled() || Motion.reduced) return
    val amp = dpf(context, dpAmp)
    val self = this
    val anim = ValueAnimator.ofFloat(0f, 1f).setDuration(periodMs)
    anim.repeatCount = ValueAnimator.INFINITE
    anim.addUpdateListener { self.translationY = sin((it.animatedValue as Float) * 2f * PI.toFloat()) * amp }
    addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
        override fun onViewAttachedToWindow(v: View) { if (!anim.isStarted) anim.start() }
        override fun onViewDetachedFromWindow(v: View) { anim.cancel() }
    })
    if (isAttachedToWindow) anim.start()
}
