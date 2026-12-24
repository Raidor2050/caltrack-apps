package com.raiyan.caltrack.ui

import android.animation.ValueAnimator
import android.content.Context
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import android.view.Choreographer
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sqrt

/** Global motion settings + easing curves. Call [sync] once from the Activity (components also call it). */
object Motion {
    /** System animator duration scale (0 = animations off). */
    @Volatile var scale = 1f
        private set
    private var lastRead = 0L

    /** Re-reads Settings.Global.ANIMATOR_DURATION_SCALE (cached for 2 s). */
    fun sync(ctx: Context): Float {
        val now = SystemClock.uptimeMillis()
        if (lastRead == 0L || now - lastRead > 2000L) {
            scale = try {
                Settings.Global.getFloat(ctx.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
            } catch (e: Exception) { 1f }
            if (!ValueAnimator.areAnimatorsEnabled()) scale = 0f
            lastRead = now
        }
        return scale
    }

    /** True when the user turned animations off: jump to end states. */
    val reduced: Boolean get() = scale == 0f

    fun clamp01(t: Float) = if (t < 0f) 0f else if (t > 1f) 1f else t
    fun lerp(a: Float, b: Float, t: Float) = a + (b - a) * t
    fun easeOutCubic(t: Float): Float { val u = 1f - clamp01(t); return 1f - u * u * u }
    fun easeInCubic(t: Float): Float { val u = clamp01(t); return u * u * u }
    fun easeInOutCubic(t: Float): Float {
        val u = clamp01(t)
        return if (u < 0.5f) 4f * u * u * u else { val v = -2f * u + 2f; 1f - v * v * v / 2f }
    }
    /** Back-out with gentle overshoot. */
    fun easeOutBack(t: Float, s: Float = 1.7f): Float { val u = clamp01(t) - 1f; return 1f + (s + 1f) * u * u * u + s * u * u }
    /** Closed-form spring settle (~10% overshoot), 0→1 over t∈[0,1]. */
    fun springEase(t: Float): Float = if (t <= 0f) 0f else if (t >= 1f) 1f else 1f - exp(-7f * t) * cos(3f * PI.toFloat() * t)
    /** Smoothstep between edges. */
    fun smooth(e0: Float, e1: Float, x: Float): Float { val t = clamp01((x - e0) / (e1 - e0)); return t * t * (3f - 2f * t) }
}

/**
 * Damped spring driven by Choreographer. [damping] is the damping ratio (1 = critical, <1 bouncy).
 * [precision] is the rest threshold in value units (use ~0.5 for pixels).
 */
class Spring(
    var stiffness: Float = 500f,
    var damping: Float = 0.75f,
    var precision: Float = 0.001f,
    private val onUpdate: (Float) -> Unit
) : Choreographer.FrameCallback {
    var value = 0f; private set
    /** Units per second. */
    var velocity = 0f; private set
    var target = 0f; private set
    var isRunning = false; private set
    /** Called once when the spring comes to rest (or snaps). */
    var onRest: (() -> Unit)? = null
    private var lastNanos = 0L

    /** Animate towards [target], optionally overriding the current velocity. */
    fun animateTo(target: Float, startVelocity: Float = velocity) {
        this.target = target
        velocity = startVelocity
        if (Motion.reduced) { snapTo(target); onRest?.invoke(); return }
        if (!isRunning) {
            isRunning = true; lastNanos = 0L
            Choreographer.getInstance().postFrameCallback(this)
        }
    }

    /** Jump immediately to [v] with no velocity. */
    fun snapTo(v: Float) { cancel(); value = v; target = v; velocity = 0f; onUpdate(v) }

    /** Add an impulse (units/s) and keep the current target. */
    fun kick(v: Float) = animateTo(target, velocity + v)

    /** Stop where it is. */
    fun cancel() {
        if (isRunning) Choreographer.getInstance().removeFrameCallback(this)
        isRunning = false
    }

    override fun doFrame(frameTimeNanos: Long) {
        var dt = if (lastNanos == 0L) 1f / 60f else (frameTimeNanos - lastNanos) / 1_000_000_000f
        lastNanos = frameTimeNanos
        if (dt <= 0f) dt = 1f / 120f
        val s = Motion.scale
        if (s > 0f && s != 1f) dt /= s
        if (dt > 0.066f) dt = 0.066f
        val steps = ceil(dt * 240f).toInt().coerceIn(1, 16)
        val h = dt / steps
        val k = stiffness
        val c = 2f * damping * sqrt(k)
        var x = value; var v = velocity
        for (i in 0 until steps) {
            val a = -k * (x - target) - c * v
            v += a * h
            x += v * h
        }
        value = x; velocity = v
        if (abs(x - target) < precision && abs(v) < precision * 10f) {
            value = target; velocity = 0f; isRunning = false
            onUpdate(value)
            onRest?.invoke()
            return
        }
        onUpdate(value)
        Choreographer.getInstance().postFrameCallback(this)
    }
}

/** Light tap haptic. */
fun View.hapticTap() { performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK) }
/** Success haptic (CONFIRM on API 30+). */
fun View.hapticSuccess() {
    performHapticFeedback(if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.CONTEXT_CLICK)
}
/** Error haptic (REJECT on API 30+). */
fun View.hapticError() {
    performHapticFeedback(if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.REJECT else HapticFeedbackConstants.LONG_PRESS)
}

/**
 * Makes any view feel physical: squish to [scaleTo] on press, overshoot back on release,
 * haptic tick, then [onClick]. Keeps accessibility clicks working.
 */
fun <T : View> T.pressable(scaleTo: Float = 0.94f, haptic: Boolean = true, onClick: ((View) -> Unit)? = null): T {
    Motion.sync(context)
    isClickable = true
    if (onClick != null) setOnClickListener { onClick(it) }
    val self = this
    // Press = squash (a touch flatter than wide); the bouncy release overshoots into a small stretch
    // and settles. Only transform/alpha change, so no layout pass and the view's layer is reused.
    val spring = Spring(1100f, 0.8f) { p ->
        val d = (1f - scaleTo) * p
        self.scaleX = 1f - d * 0.85f
        self.scaleY = 1f - d * 1.15f
        self.alpha = (1f - 0.1f * p).coerceIn(0f, 1f)
    }
    val slop = ViewConfiguration.get(context).scaledTouchSlop.toFloat()
    setOnTouchListener { v, e ->
        if (!v.isEnabled) return@setOnTouchListener false
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                spring.stiffness = 1100f; spring.damping = 0.8f
                v.drawableHotspotChanged(e.x, e.y)   // ripples start under the finger
                spring.animateTo(1f); v.isPressed = true
            }
            MotionEvent.ACTION_MOVE -> {
                v.drawableHotspotChanged(e.x, e.y)
                val inside = e.x >= -slop && e.y >= -slop && e.x <= v.width + slop && e.y <= v.height + slop
                if (!inside && spring.target == 1f) { spring.animateTo(0f); v.isPressed = false }
                else if (inside && spring.target == 0f) { spring.animateTo(1f); v.isPressed = true }
            }
            MotionEvent.ACTION_UP -> {
                val wasIn = spring.target == 1f
                spring.stiffness = 520f; spring.damping = 0.34f
                spring.animateTo(0f)
                v.isPressed = false
                if (wasIn) {
                    if (haptic) v.hapticTap()
                    v.performClick()
                }
            }
            MotionEvent.ACTION_CANCEL -> {
                spring.stiffness = 700f; spring.damping = 0.8f
                spring.animateTo(0f); v.isPressed = false
            }
        }
        true
    }
    return this
}

/** Entrance: scale 0.85→1 with overshoot, fade and a small rise, after [delayMs]. */
fun View.popIn(delayMs: Long = 0L, riseDp: Float = 14f) {
    Motion.sync(context)
    if (Motion.reduced) { alpha = 1f; scaleX = 1f; scaleY = 1f; translationY = 0f; return }
    val rise = dpf(context, riseDp)
    alpha = 0f; scaleX = 0.85f; scaleY = 0.85f; translationY = rise
    val self = this
    // Rises on a slight stretch, lands with a soft squash as the spring overshoots (follow-through).
    val sp = Spring(420f, 0.58f) { p ->
        val s = 0.85f + 0.15f * p
        val stretch = (1f - p) * 0.06f
        self.scaleX = s - stretch * 0.5f; self.scaleY = s + stretch
        self.alpha = (p * 1.6f).coerceIn(0f, 1f)
        self.translationY = rise * (1f - p)
    }
    postDelayed({ sp.animateTo(1f) }, delayMs)
}

/** Staggered [popIn] for every child, [stepMs] apart. */
fun ViewGroup.staggerIn(stepMs: Long = 45L, startMs: Long = 0L) {
    for (i in 0 until childCount) getChildAt(i).popIn(startMs + i * stepMs)
}

/** Horizontal error shake with a reject haptic. */
fun View.shake(amplitudeDp: Float = 10f) {
    Motion.sync(context)
    hapticError()
    if (Motion.reduced) return
    val self = this
    val sp = Spring(1500f, 0.16f, 0.3f) { self.translationX = it }
    sp.snapTo(0f)
    sp.animateTo(0f, dpf(context, amplitudeDp) * 42f)
}

/** Squash-and-stretch success bounce with a confirm haptic. */
fun View.jelly(strength: Float = 1f) {
    Motion.sync(context)
    hapticSuccess()
    if (Motion.reduced) return
    val self = this
    val sp = Spring(650f, 0.24f, 0.001f) { p ->
        self.scaleX = 1f + 0.16f * p
        self.scaleY = 1f - 0.16f * p
    }
    sp.snapTo(0f)
    sp.animateTo(0f, 7f * strength)
}
