package com.raiyan.caltrack.ui

import android.app.Activity
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.SystemClock
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.animation.AccelerateInterpolator
import android.view.inputmethod.InputMethodManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.lang.ref.WeakReference
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

private fun Activity.decor(): ViewGroup = window.decorView as ViewGroup

/**
 * Bottom sheet added as an overlay on the activity's decor view (no Dialog).
 * `val h = Sheet.show(activity, content, "Log food")`; `h.dismiss()`. Drag down or tap the scrim to close;
 * back closes it automatically (API 33 callback / key event), or call [Sheet.handleBack] from onBackPressed.
 */
object Sheet {
    private val open = ArrayList<Handle>()

    /** Controls one shown sheet. */
    class Handle internal constructor(internal val activity: Activity) {
        internal lateinit var root: SheetRoot
        var isShowing = true; internal set
        /** Called once after the sheet has gone. */
        var onDismiss: (() -> Unit)? = null
        internal var backCb: Any? = null
        /** Slide away and remove. */
        fun dismiss() = root.close(0f)
    }

    /** Show [content] (scrolls if tall) with an optional [title]. */
    fun show(activity: Activity, content: View, title: String? = null): Handle {
        Motion.sync(activity)
        val h = Handle(activity)
        val root = SheetRoot(activity, h, content, title)
        h.root = root
        activity.decor().addView(root, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        open.add(h)
        if (Build.VERSION.SDK_INT >= 33) {
            val cb = android.window.OnBackInvokedCallback { h.dismiss() }
            activity.onBackInvokedDispatcher.registerOnBackInvokedCallback(android.window.OnBackInvokedDispatcher.PRIORITY_OVERLAY, cb)
            h.backCb = cb
        }
        return h
    }

    /** Dismiss the top sheet of [activity]; returns true if one was open. */
    fun handleBack(activity: Activity): Boolean {
        val h = open.lastOrNull { it.activity === activity && it.isShowing } ?: return false
        h.dismiss(); return true
    }

    internal fun removed(h: Handle) {
        open.remove(h)
        if (Build.VERSION.SDK_INT >= 33) {
            val cb = h.backCb
            if (cb is android.window.OnBackInvokedCallback) h.activity.onBackInvokedDispatcher.unregisterOnBackInvokedCallback(cb)
        }
    }

    internal class SheetRoot(private val act: Activity, private val handle: Handle, content: View, title: String?) : FrameLayout(act) {
        private val pal = Theme.c(act)
        private val scrim = View(act)
        private val panel = Panel(act)
        private val scroll = ScrollView(act)
        private val header = LinearLayout(act)
        private val maxScrim = 1f
        private var closing = false
        private var shown = false
        private var lastTy = Float.NaN
        private val lagMax = dpf(act, 12f)
        private val ty = Spring(400f, 0.86f, 0.5f) { v ->
            panel.translationY = v
            val h = panel.height.coerceAtLeast(1)
            scrim.alpha = (maxScrim * (1f - v / h)).coerceIn(0f, 1f)
            // follow-through: the content trails the panel a few px while it moves and settles as it stops
            val d = if (lastTy.isNaN()) 0f else v - lastTy
            lastTy = v
            scroll.translationY = (-d * 0.3f).coerceIn(-lagMax, lagMax)
        }
        private val insetRect = Rect()

        init {
            isFocusableInTouchMode = true
            scrim.setBackgroundColor(pal.scrim)
            scrim.alpha = 0f
            scrim.setOnClickListener { close(0f) }
            scrim.contentDescription = "Close sheet"
            addView(scrim, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))

            panel.orientation = LinearLayout.VERTICAL
            val r = dpf(act, 28f)
            panel.background = GradientDrawable().apply { setColor(pal.surface); cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f) }
            panel.softShadow(16f)
            panel.isClickable = true
            header.orientation = LinearLayout.VERTICAL
            val grab = View(act).apply { background = GradientDrawable().apply { cornerRadius = dpf(act, 3f); setColor(pal.line) } }
            header.addView(grab, LinearLayout.LayoutParams(dp(act, 40), dp(act, 5)).apply { gravity = Gravity.CENTER_HORIZONTAL; topMargin = dp(act, 10); bottomMargin = dp(act, 6) })
            if (title != null) {
                val tv: TextView = text(act, TextStyle.TITLE, pal.ink, title)
                tv.setPadding(dp(act, 22), dp(act, 6), dp(act, 22), dp(act, 6))
                header.addView(tv)
            }
            panel.addView(header, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
            scroll.isVerticalScrollBarEnabled = false
            scroll.clipToPadding = false
            (content.parent as? ViewGroup)?.removeView(content)
            scroll.addView(content, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
            panel.addView(scroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
            addView(panel, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, Gravity.BOTTOM))
            panel.translationY = act.resources.displayMetrics.heightPixels.toFloat()

            setOnApplyWindowInsetsListener { _, insets ->
                EdgeToEdge.bars(insets, insetRect)
                val kb = EdgeToEdge.ime(insets)
                scroll.setPadding(dp(act, 20), dp(act, 4), dp(act, 20), dp(act, 20) + max(insetRect.bottom, kb))
                panel.maxH = ((height.takeIf { it > 0 } ?: act.resources.displayMetrics.heightPixels) - insetRect.top - dp(act, 24))
                insets
            }
            panel.addOnLayoutChangeListener(object : View.OnLayoutChangeListener {
                override fun onLayoutChange(v: View, l: Int, t: Int, r2: Int, b: Int, ol: Int, ot: Int, or2: Int, ob: Int) {
                    if (shown || closing) return
                    shown = true
                    ty.snapTo((b - t).toFloat())
                    ty.animateTo(0f)
                }
            })
        }

        override fun onAttachedToWindow() {
            super.onAttachedToWindow()
            requestFocus()
            val wi = rootWindowInsets
            if (wi != null) dispatchApplyWindowInsets(wi) else requestApplyInsets()
        }

        override fun dispatchKeyEvent(event: KeyEvent): Boolean {
            if (event.keyCode == KeyEvent.KEYCODE_BACK) {
                if (event.action == KeyEvent.ACTION_UP) close(0f)
                return true
            }
            return super.dispatchKeyEvent(event)
        }

        fun close(velocity: Float) {
            if (closing) return
            closing = true
            if (!shown) {
                handle.isShowing = false; Sheet.removed(handle)
                (parent as? ViewGroup)?.removeView(this); handle.onDismiss?.invoke(); return
            }
            handle.isShowing = false
            (act.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager)?.hideSoftInputFromWindow(windowToken, 0)
            Sheet.removed(handle)
            ty.stiffness = 300f; ty.damping = 1f
            ty.onRest = { (parent as? ViewGroup)?.removeView(this); handle.onDismiss?.invoke() }
            ty.animateTo(panel.height.toFloat().coerceAtLeast(1f) + dpf(act, 24f), velocity)
        }

        /** Panel: caps height and handles drag-to-dismiss. */
        inner class Panel(ctx: Context) : LinearLayout(ctx) {
            var maxH = Int.MAX_VALUE
                set(v) { if (field != v) { field = v; requestLayout() } }
            private val slop = ViewConfiguration.get(ctx).scaledTouchSlop
            private var downY = 0f; private var dragging = false; private var inHeader = false
            private var vt: VelocityTracker? = null

            override fun onMeasure(w: Int, h: Int) {
                val size = MeasureSpec.getSize(h)
                val cap = if (maxH in 1 until Int.MAX_VALUE) min(size, maxH) else size
                super.onMeasure(w, MeasureSpec.makeMeasureSpec(cap, MeasureSpec.AT_MOST))
            }

            private fun track(e: MotionEvent) {
                val t = vt ?: VelocityTracker.obtain().also { vt = it }
                val ev = MotionEvent.obtain(e); ev.setLocation(e.rawX, e.rawY); t.addMovement(ev); ev.recycle()
            }

            override fun onInterceptTouchEvent(e: MotionEvent): Boolean {
                when (e.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        downY = e.rawY; dragging = false; inHeader = e.y < header.bottom
                        vt?.recycle(); vt = null; track(e)
                    }
                    MotionEvent.ACTION_MOVE -> {
                        track(e)
                        val dy = e.rawY - downY
                        if (!dragging && dy > slop && (inHeader || scroll.scrollY <= 0)) { dragging = true; downY = e.rawY; ty.cancel() }
                    }
                }
                return dragging
            }

            override fun onTouchEvent(e: MotionEvent): Boolean {
                when (e.actionMasked) {
                    MotionEvent.ACTION_DOWN -> { downY = e.rawY; dragging = true; inHeader = true; vt?.recycle(); vt = null; track(e); ty.cancel(); return true }
                    MotionEvent.ACTION_MOVE -> {
                        track(e)
                        if (dragging) { ty.snapTo(max(0f, e.rawY - downY)); scroll.translationY = 0f; lastTy = Float.NaN }
                        return true
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        track(e)
                        val t = vt
                        var v = 0f
                        if (t != null) { t.computeCurrentVelocity(1000); v = t.yVelocity; t.recycle(); vt = null }
                        dragging = false
                        val far = translationY > height * 0.3f
                        val fling = v > dpf(context, 900f)
                        if ((far && v > -dpf(context, 300f)) || fling) close(v) else ty.animateTo(0f, v)
                        return true
                    }
                }
                return super.onTouchEvent(e)
            }
        }
    }
}

/**
 * Little pill that drops in from the top with a bounce, then leaves: `Snack.show(activity, "Logged!", "🎉")`.
 * With an action: `Snack.show(a, "Removed toast", "🗑️", "Undo") { restore() }` (stays ~4 s).
 * Swipe it up (or tap it) to dismiss; touching it pauses the timer.
 */
object Snack {
    private var current: WeakReference<View>? = null

    /** Old signature (explicit duration, no action). */
    fun show(activity: Activity, message: String, emoji: String, durationMs: Long) =
        show(activity, message, emoji, null, null, durationMs)

    /** Trailing-lambda form: `Snack.show(a, "Removed", "🗑️", "Undo") { undo() }`. */
    fun show(activity: Activity, message: String, emoji: String, actionLabel: String, durationMs: Long = 4200L, onAction: () -> Unit) =
        show(activity, message, emoji, actionLabel, onAction as (() -> Unit)?, durationMs)

    fun show(activity: Activity, message: String, emoji: String = "✨", actionLabel: String? = null,
             onAction: (() -> Unit)? = null, durationMs: Long = if (actionLabel != null) 4200L else 2200L) {
        Motion.sync(activity)
        val pal = Theme.c(activity)
        val decor = activity.decor()
        current?.get()?.let { decor.removeView(it) }
        val pill = SnackPill(activity)
        pill.apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = GradientDrawable().apply { cornerRadius = dpf(activity, 999f); setColor(pal.ink) }
            setPadding(dp(activity, 16), dp(activity, 11), dp(activity, if (actionLabel != null) 8 else 20), dp(activity, 11))
            softShadow(8f)
            if (emoji.isNotEmpty()) addView(text(activity, TextStyle.SUBTITLE, pal.bg, emoji), LinearLayout.LayoutParams(-2, -2).apply { rightMargin = dp(activity, 8) })
            addView(text(activity, TextStyle.BODY_STRONG, pal.bg, message).apply { maxLines = 2 }, LinearLayout.LayoutParams(-2, -2, 1f))
        }
        val top = EdgeToEdge.current(decor).top + dp(activity, 10)
        decor.addView(pill, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply {
            topMargin = top; leftMargin = dp(activity, 24); rightMargin = dp(activity, 24)
        })
        current = WeakReference(pill)
        pill.announceForAccessibility(if (actionLabel != null) "$message. $actionLabel available" else message)
        val off = -(top + dp(activity, 80)).toFloat()
        val drop = Spring(520f, 0.48f, 0.5f) { pill.translationY = it }
        pill.drop = drop
        drop.snapTo(off)
        drop.animateTo(0f)
        var gone = false
        val leave = Runnable {
            if (!gone) {
                gone = true; drop.cancel()
                pill.animate().translationY(off).alpha(0f).setDuration(220L).setInterpolator(AccelerateInterpolator(1.5f))
                    .withEndAction { (pill.parent as? ViewGroup)?.removeView(pill) }.start()
            }
        }
        pill.leave = leave
        pill.durationMs = durationMs
        if (actionLabel != null) {
            val act = text(activity, TextStyle.BODY_STRONG, pal.sun, actionLabel).apply {
                setPadding(dp(activity, 14), dp(activity, 8), dp(activity, 14), dp(activity, 8))
                minHeight = dp(activity, 40)
                gravity = Gravity.CENTER
                background = GradientDrawable().apply { cornerRadius = dpf(activity, 999f); setColor(withAlpha(pal.sun, 0.16f)) }
                contentDescription = actionLabel
            }
            act.pressable(0.9f) { pill.removeCallbacks(leave); onAction?.invoke(); leave.run() }
            pill.addView(act, LinearLayout.LayoutParams(-2, -2).apply { leftMargin = dp(activity, 12) })
        }
        pill.setOnClickListener { pill.removeCallbacks(leave); leave.run() }
        pill.postDelayed(leave, durationMs)
    }

    /** The pill: vertical drag up dismisses (fling aware), down rubber-bands, release springs back. */
    private class SnackPill(ctx: Context) : LinearLayout(ctx) {
        var drop: Spring? = null
        var leave: Runnable? = null
        var durationMs = 2200L
        private val slop = ViewConfiguration.get(ctx).scaledTouchSlop
        private var downY = 0f; private var dragging = false; private var base = 0f
        private var vt: VelocityTracker? = null

        private fun track(e: MotionEvent) {
            val t = vt ?: VelocityTracker.obtain().also { vt = it }
            val ev = MotionEvent.obtain(e); ev.setLocation(e.rawX, e.rawY); t.addMovement(ev); ev.recycle()
        }

        private fun pause() { leave?.let { removeCallbacks(it) } }

        override fun onInterceptTouchEvent(e: MotionEvent): Boolean {
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { downY = e.rawY; dragging = false; vt?.recycle(); vt = null; track(e); pause() }
                MotionEvent.ACTION_MOVE -> { track(e); if (!dragging && abs(e.rawY - downY) > slop) { dragging = true; downY = e.rawY; base = translationY; drop?.cancel() } }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> if (!dragging) leave?.let { postDelayed(it, durationMs / 2) }
            }
            return dragging
        }

        override fun onTouchEvent(e: MotionEvent): Boolean {
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { downY = e.rawY; base = translationY; vt?.recycle(); vt = null; track(e); pause(); drop?.cancel(); return super.onTouchEvent(e) || true }
                MotionEvent.ACTION_MOVE -> {
                    track(e)
                    val dy = e.rawY - downY
                    if (!dragging && abs(dy) > slop) { dragging = true; downY = e.rawY; base = translationY; cancelLongPress(); isPressed = false }
                    if (dragging) {
                        val raw = e.rawY - downY
                        translationY = base + if (raw > 0f) rubberBand(raw, dpf(context, 60f)) else raw
                        alpha = (1f + raw / dpf(context, 140f)).coerceIn(0.2f, 1f)
                    }
                    return true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    track(e)
                    var v = 0f
                    vt?.let { it.computeCurrentVelocity(1000); v = it.yVelocity; it.recycle() }; vt = null
                    if (dragging) {
                        dragging = false
                        val up = translationY < -dpf(context, 28f) || v < -dpf(context, 700f)
                        if (up) leave?.run()
                        else {
                            alpha = 1f
                            drop?.let { it.snapTo(translationY); it.animateTo(0f, v) }
                            leave?.let { postDelayed(it, durationMs / 2) }
                        }
                        return true
                    }
                    if (e.actionMasked == MotionEvent.ACTION_UP) leave?.let { postDelayed(it, durationMs / 2) }
                    return super.onTouchEvent(e)
                }
            }
            return super.onTouchEvent(e)
        }
    }
}

/** Overlay that bursts colourful particles with gravity. `ConfettiView.burst(activity, x, y)` (window coords). */
class ConfettiView(ctx: Context) : View(ctx) {
    private val cap = 220
    private val px = FloatArray(cap); private val py = FloatArray(cap)
    private val vx = FloatArray(cap); private val vy = FloatArray(cap)
    private val rot = FloatArray(cap); private val vr = FloatArray(cap)
    private val life = FloatArray(cap); private val maxLife = FloatArray(cap)
    private val col = IntArray(cap); private val shape = IntArray(cap); private val size = FloatArray(cap)
    private var head = 0
    private var last = 0L
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val d = ctx.resources.displayMetrics.density
    private val colors = Theme.c(ctx).let { intArrayOf(it.coral, it.mint, it.sky, it.sun, it.plum, it.rose, it.teal) }

    init { isClickable = false; isFocusable = false; importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }

    /** Burst [count] particles from (x, y) in this view's coordinates. */
    fun burst(x: Float, y: Float, count: Int = 90) {
        Motion.sync(context)
        if (Motion.reduced) return
        for (k in 0 until count) {
            val i = head; head = (head + 1) % cap
            val a = (-90f + (Random.nextFloat() - 0.5f) * 150f) * (Math.PI.toFloat() / 180f)
            val sp = d * (380f + Random.nextFloat() * 620f)
            px[i] = x; py[i] = y
            vx[i] = cos(a) * sp; vy[i] = sin(a) * sp
            rot[i] = Random.nextFloat() * 360f; vr[i] = (Random.nextFloat() - 0.5f) * 900f
            maxLife[i] = 1.4f + Random.nextFloat() * 1.1f; life[i] = maxLife[i]
            col[i] = colors[Random.nextInt(colors.size)]
            shape[i] = Random.nextInt(3)
            size[i] = d * (4f + Random.nextFloat() * 4f)
        }
        last = 0L
        postInvalidateOnAnimation()
    }

    override fun onDraw(c: Canvas) {
        val now = SystemClock.uptimeMillis()
        val dt = if (last == 0L) 0.016f else ((now - last) / 1000f).coerceAtMost(0.05f)
        last = now
        var alive = 0
        val g = d * 1300f
        for (i in 0 until cap) {
            if (life[i] <= 0f) continue
            life[i] -= dt
            if (life[i] <= 0f) continue
            alive++
            vy[i] += g * dt
            vx[i] *= 1f - 1.2f * dt; vy[i] *= 1f - 0.6f * dt
            px[i] += vx[i] * dt; py[i] += vy[i] * dt
            rot[i] += vr[i] * dt
            paint.color = withAlpha(col[i], min(1f, life[i] / 0.45f))
            val s = size[i]
            c.save(); c.translate(px[i], py[i]); c.rotate(rot[i])
            when (shape[i]) {
                0 -> c.drawRect(-s, -s * 0.45f, s, s * 0.45f, paint)
                1 -> c.drawCircle(0f, 0f, s * 0.6f, paint)
                else -> c.drawRoundRect(-s * 0.35f, -s, s * 0.35f, s, s * 0.35f, s * 0.35f, paint)
            }
            c.restore()
        }
        if (alive > 0) postInvalidateOnAnimation()
    }

    companion object {
        /** Burst at window coordinates over the whole activity. */
        fun burst(activity: Activity, x: Float, y: Float, count: Int = 90) {
            val decor = activity.decor()
            var v: ConfettiView? = null
            for (i in 0 until decor.childCount) { val ch = decor.getChildAt(i); if (ch is ConfettiView) v = ch }
            val cv = v ?: ConfettiView(activity).also {
                decor.addView(it, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            }
            cv.bringToFront()
            cv.burst(x, y, count)
        }

        /** Burst from the centre of [from]. */
        fun burstFrom(activity: Activity, from: View, count: Int = 90) {
            val a = IntArray(2); from.getLocationInWindow(a)
            burst(activity, a[0] + from.width / 2f, a[1] + from.height / 2f, count)
        }
    }
}
