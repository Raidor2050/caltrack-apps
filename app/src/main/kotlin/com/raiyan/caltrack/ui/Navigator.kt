package com.raiyan.caltrack.ui

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Outline
import android.graphics.Rect
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.GradientDrawable
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.animation.AccelerateInterpolator
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.view.animation.PathInterpolator
import android.widget.FrameLayout
import java.lang.ref.WeakReference

/**
 * Screen transitions. CONTAINER = Material container transform: the tapped card grows into the new
 * screen (pass `origin` to [Navigator.push]); falls back to SHARED_AXIS without an origin.
 */
enum class Transition { SHARED_AXIS, FADE_THROUGH, NONE, CONTAINER }

/**
 * Minimal view-stack navigator for a FrameLayout. push/pop use a shared-axis slide (30% + fade);
 * [replaceRoot] uses fade-through (tab switches). ≈280 ms, decelerate.
 */
class Navigator(private val container: FrameLayout) {
    private val stack = ArrayList<View>()
    private val leaving = ArrayList<View>()
    /** Origin card of screens pushed with CONTAINER, so back shrinks them into it again. */
    private val origins = HashMap<View, WeakReference<View>>()
    private var morph: ValueAnimator? = null
    /** Corner radius (dp) of the card a container transform starts from. */
    var originRadiusDp = Theme.R_CARD
    /** Called with the new top view after every change. */
    var onChange: ((View) -> Unit)? = null
    val canPop: Boolean get() = stack.size > 1
    val current: View? get() = stack.lastOrNull()
    val depth: Int get() = stack.size
    var durationMs = 280L

    /** Push [view] on top. */
    fun push(view: View, transition: Transition = Transition.SHARED_AXIS, origin: View? = null) {
        val out = current
        stack.add(view)
        if (transition == Transition.CONTAINER && origin != null && out != null && origin.isAttachedToWindow && origin.width > 0) {
            origins[view] = WeakReference(origin)
            containerSwap(out, view, origin, forward = true)
        } else swap(out, view, if (transition == Transition.CONTAINER) Transition.SHARED_AXIS else transition, forward = true)
    }

    /**
     * Pop the top view; false if at root. With no [transition] it reverses how the screen came in
     * (a container transform shrinks back into its card, otherwise shared axis).
     */
    fun pop(transition: Transition? = null): Boolean {
        if (!canPop) return false
        val out = stack.removeAt(stack.size - 1)
        val origin = origins.remove(out)?.get()
        val inn = stack.last()
        if ((transition == null || transition == Transition.CONTAINER) && origin != null && origin.isAttachedToWindow && origin.width > 0) containerSwap(out, inn, origin, forward = false)
        else swap(out, inn, if (transition == null || transition == Transition.CONTAINER) Transition.SHARED_AXIS else transition, forward = false)
        return true
    }

    /** Clear the stack and show [view] (fade-through by default). */
    fun replaceRoot(view: View, transition: Transition = Transition.FADE_THROUGH) {
        val out = current
        stack.clear(); stack.add(view); origins.clear()
        // detach any other kept-but-hidden views
        for (i in container.childCount - 1 downTo 0) {
            val ch = container.getChildAt(i)
            if (ch !== out && ch !== view) container.removeView(ch)
        }
        swap(out, view, transition, forward = true)
    }

    /** For onBackPressed: pops if possible. */
    fun handleBack(): Boolean = pop()

    private fun reset(v: View) { v.animate().setListener(null).cancel(); v.translationX = 0f; v.alpha = 1f; v.scaleX = 1f; v.scaleY = 1f }

    private fun finishLeaving() {
        morph?.let { morph = null; it.end() }
        for (v in leaving.toList()) { v.animate().cancel(); container.removeView(v); reset(v) }
        leaving.clear()
    }

    private fun attachInn(inn: View) {
        if (inn.parent !== container) {
            (inn.parent as? ViewGroup)?.removeView(inn)
            container.addView(inn, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        } else inn.bringToFront()
    }

    private fun snapshot(v: View): Bitmap? = try {
        if (v.width <= 0 || v.height <= 0) null
        else Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888).also { v.draw(Canvas(it)) }
    } catch (e: Throwable) { null }

    /**
     * Container transform (Material motion): a rounded rect morphs between the origin card's bounds and
     * the full screen. The card's snapshot fades out over the first ~35% as the new screen shows through
     * the growing clip; reversed on back. 360 ms, emphasised ease.
     */
    private fun containerSwap(out: View, inn: View, origin: View, forward: Boolean) {
        Motion.sync(container.context)
        finishLeaving()
        reset(inn)
        // forward: new screen goes on top; back: the detail (out) stays on top and shrinks away
        attachInn(inn)
        if (!forward) out.bringToFront()
        onChange?.invoke(inn)
        if (Motion.reduced) { container.removeView(out); reset(out); return }
        val top = if (forward) inn else out
        val under = if (forward) out else inn
        val c = IntArray(2); container.getLocationInWindow(c)
        val o = IntArray(2); origin.getLocationInWindow(o)
        val from = Rect(o[0] - c[0], o[1] - c[1], o[0] - c[0] + origin.width, o[1] - c[1] + origin.height)
        val w = if (container.width > 0) container.width else container.resources.displayMetrics.widthPixels
        val h = if (container.height > 0) container.height else container.resources.displayMetrics.heightPixels
        val full = Rect(0, 0, w, h)
        val r0 = dpf(container.context, originRadiusDp)
        val pal = Theme.c(container.context)
        val surface = GradientDrawable().apply { setColor(pal.surface); cornerRadius = r0 }
        val snap = snapshot(origin)
        val ghost = snap?.let { BitmapDrawable(container.resources, it) }
        val ov = container.overlay
        ov.add(surface); ghost?.let { ov.add(it) }
        val cur = Rect()
        var radius = r0
        val oldProvider = top.outlineProvider
        val oldClip = top.clipToOutline
        top.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) { outline.setRoundRect(cur, radius) }
        }
        top.clipToOutline = true
        leaving.add(out)
        val ease = PathInterpolator(0.2f, 0f, 0f, 1f)
        fun frame(raw: Float) {
            val p = ease.getInterpolation(if (forward) raw else 1f - raw)   // p: 0 = card, 1 = full screen
            cur.set(
                Motion.lerp(from.left.toFloat(), full.left.toFloat(), p).toInt(),
                Motion.lerp(from.top.toFloat(), full.top.toFloat(), p).toInt(),
                Motion.lerp(from.right.toFloat(), full.right.toFloat(), p).toInt(),
                Motion.lerp(from.bottom.toFloat(), full.bottom.toFloat(), p).toInt())
            radius = Motion.lerp(r0, 0f, p)
            top.invalidateOutline()
            // card content fades out over 0..35% of the morph (fades back in when reversing)
            val cardA = 1f - Motion.smooth(0.05f, 0.35f, p)
            surface.setBounds(cur); surface.cornerRadius = radius; surface.alpha = (255 * cardA).toInt()
            ghost?.let { g ->
                val sc = cur.width() / from.width().toFloat().coerceAtLeast(1f)
                g.setBounds(cur.left, cur.top, cur.right, cur.top + (from.height() * sc).toInt())
                g.alpha = (255 * cardA).toInt()
            }
            // the screen underneath recedes a touch
            val k = 1f - 0.04f * p
            under.scaleX = k; under.scaleY = k
            under.alpha = 1f - 0.6f * p
        }
        frame(0f)
        val a = ValueAnimator.ofFloat(0f, 1f).setDuration(360L)
        a.addUpdateListener { frame(it.animatedValue as Float) }
        a.addListener(object : AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: Animator) {
                ov.remove(surface); ghost?.let { ov.remove(it) }
                snap?.recycle()
                top.outlineProvider = oldProvider; top.clipToOutline = oldClip; top.invalidateOutline()
                if (morph === a) morph = null
                if (leaving.remove(out)) { container.removeView(out); reset(out) }
                reset(inn)
            }
        })
        morph = a
        a.start()
    }

    private fun swap(out: View?, inn: View, t0: Transition, forward: Boolean) {
        val t = if (t0 == Transition.CONTAINER) Transition.FADE_THROUGH else t0
        Motion.sync(container.context)
        finishLeaving()
        if (out === inn) return
        reset(inn)
        attachInn(inn)
        onChange?.invoke(inn)
        if (out == null) return
        if (t == Transition.NONE || Motion.reduced) { container.removeView(out); reset(out); return }
        leaving.add(out)
        out.animate().cancel()
        val w = (if (container.width > 0) container.width else container.resources.displayMetrics.widthPixels).toFloat()
        val dist = w * 0.3f * (if (forward) 1f else -1f)
        when (t) {
            Transition.SHARED_AXIS -> {
                inn.translationX = dist; inn.alpha = 0f
                // slow-out with a whisper of overshoot so the page lands and settles (follow-through)
                inn.animate().translationX(0f).setDuration(durationMs + 40L).setStartDelay(0L)
                    .setInterpolator(OvershootInterpolator(0.55f)).withLayer().start()
                android.animation.ObjectAnimator.ofFloat(inn, View.ALPHA, 0f, 1f).apply {
                    duration = durationMs; interpolator = DecelerateInterpolator(1.6f)
                }.start()
                out.animate().translationX(-dist).alpha(0f).setDuration(durationMs).setStartDelay(0L)
                    .setInterpolator(DecelerateInterpolator(1.6f)).withLayer()
                    .withEndAction { if (leaving.remove(out)) { container.removeView(out); reset(out) } }.start()
            }
            Transition.FADE_THROUGH -> {
                val outMs = (durationMs * 0.35f).toLong()
                inn.alpha = 0f; inn.scaleX = 0.94f; inn.scaleY = 0.94f
                out.animate().alpha(0f).setDuration(outMs).setStartDelay(0L).setInterpolator(AccelerateInterpolator()).withLayer()
                    .withEndAction { if (leaving.remove(out)) { container.removeView(out); reset(out) } }.start()
                inn.animate().alpha(1f).setStartDelay(outMs).setDuration(durationMs - outMs)
                    .setInterpolator(DecelerateInterpolator(1.6f)).withLayer().start()
                // scale settles on a soft spring (tiny overshoot) for a springier tab switch
                val sp = Spring(420f, 0.62f, 0.0005f) { v -> inn.scaleX = v; inn.scaleY = v }
                sp.snapTo(0.94f)
                inn.postDelayed({ if (inn.parent === container) sp.animateTo(1f) else { inn.scaleX = 1f; inn.scaleY = 1f } }, outMs)
            }
            Transition.NONE, Transition.CONTAINER -> {}
        }
    }
}
