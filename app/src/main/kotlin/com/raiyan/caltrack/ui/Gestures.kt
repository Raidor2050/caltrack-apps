package com.raiyan.caltrack.ui

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.os.Bundle
import android.os.SystemClock
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.accessibility.AccessibilityNodeInfo
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.ScrollView
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sign

/**
 * iOS-style rubber band: maps a raw pull [offset] to a resisted distance that approaches
 * [dimension] asymptotically. c≈0.55 feels like UIScrollView.
 */
fun rubberBand(offset: Float, dimension: Float, c: Float = 0.55f): Float {
    if (dimension <= 0f) return 0f
    val x = abs(offset)
    return sign(offset) * (1f - 1f / (x * c / dimension + 1f)) * dimension
}

/** Inverse of [rubberBand] (resisted distance → raw pull), so a caught bounce continues smoothly. */
fun rubberBandInverse(band: Float, dimension: Float, c: Float = 0.55f): Float {
    if (dimension <= 0f) return 0f
    val f = min(abs(band) / dimension, 0.999f)
    return sign(band) * (1f / (1f - f) - 1f) * dimension / c
}

private fun velocityOf(t: VelocityTracker?, e: MotionEvent): VelocityTracker {
    val v = t ?: VelocityTracker.obtain()
    val ev = MotionEvent.obtain(e); ev.setLocation(e.rawX, e.rawY); v.addMovement(ev); ev.recycle()
    return v
}

/**
 * Swipe-to-delete wrapper for any row. Drag left: a red "Delete" grows from the right edge;
 * past the threshold the icon jumps to follow the row (haptic tick) and releasing deletes it with
 * a fling-aware spring, then the row collapses and [onDelete] runs. A short swipe leaves the button
 * open (tap it to delete; tap the row to close). Dragging right rubber-bands. Only clearly
 * horizontal drags are intercepted, so a parent ScrollView keeps scrolling. TalkBack gets a
 * "Delete" action. `SwipeRow(ctx, rowView) { Store.removeLog(id) }`.
 */
class SwipeRow(ctx: Context, val content: View, var onDelete: (() -> Unit)? = null) : FrameLayout(ctx) {
    private val pal = Theme.c(ctx)
    /** Danger colour behind the row. */
    var dangerColor: Int = 0xFFE5484D.toInt()
    /** Corner radius of the red backing (match your row card). */
    var radiusDp = Theme.R_CARD
    /** Collapse height after deleting (set false if the screen re-renders the list itself). */
    var collapseOnDelete = true
    var label = "Delete"

    private val slop = ViewConfiguration.get(ctx).scaledTouchSlop
    private val minFling = ViewConfiguration.get(ctx).scaledMinimumFlingVelocity.toFloat()
    private val revealW = dpf(ctx, 92f)
    private val bg = Paint(Paint.ANTI_ALIAS_FLAG)
    private val fg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFFFFF.toInt() }
    private val tp = Theme.textPaint(ctx, TextStyle.LABEL, 0xFFFFFFFF.toInt(), Paint.Align.CENTER)
    private val rect = RectF()
    private var downX = 0f; private var downY = 0f; private var startTx = 0f
    private var dragging = false; private var vertical = false
    private var vt: VelocityTracker? = null
    private var armed = false
    private var open = false
    private var deleting = false
    private val tx = Spring(520f, 0.86f, 0.5f) { content.translationX = it; invalidate() }
    /** 0 = icon pinned in the revealed slot, 1 = icon follows the row edge (armed). */
    private val follow = Spring(700f, 0.7f, 0.002f) { invalidate() }
    private val actionId = View.generateViewId()

    init {
        Motion.sync(ctx)
        setWillNotDraw(false)
        clipChildren = false   // keep the row card's shadow
        (content.parent as? ViewGroup)?.removeView(content)
        addView(content, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
    }

    private fun threshold(): Float = max(width * 0.45f, revealW * 1.5f)

    override fun onInterceptTouchEvent(e: MotionEvent): Boolean {
        if (deleting) return true
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = e.x; downY = e.y; dragging = false; vertical = false
                startTx = tx.value
                vt?.recycle(); vt = velocityOf(null, e)
                if (tx.isRunning) { tx.cancel(); startTx = content.translationX; dragging = true; parent?.requestDisallowInterceptTouchEvent(true) }
            }
            MotionEvent.ACTION_MOVE -> {
                vt = velocityOf(vt, e)
                if (!dragging && !vertical) {
                    val dx = e.x - downX; val dy = e.y - downY
                    if (abs(dy) > slop && abs(dy) > abs(dx)) vertical = true
                    else if (abs(dx) > slop && abs(dx) > abs(dy) * 1.4f && (dx < 0f || open)) {
                        dragging = true; downX = e.x
                        parent?.requestDisallowInterceptTouchEvent(true)
                    }
                }
            }
            MotionEvent.ACTION_UP -> {
                // a tap on the open row closes it instead of clicking through
                if (open && !dragging && abs(e.x - downX) < slop) {
                    if (e.x > width + content.translationX) commitDelete(0f) else settle(0f, 0f)
                    return true
                }
            }
            MotionEvent.ACTION_CANCEL -> { vt?.recycle(); vt = null }
        }
        return dragging
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (deleting) return true
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { downX = e.x; downY = e.y; startTx = tx.value; vt?.recycle(); vt = velocityOf(null, e); return true }
            MotionEvent.ACTION_MOVE -> {
                vt = velocityOf(vt, e)
                if (!dragging) {
                    val dx = e.x - downX; val dy = e.y - downY
                    if (abs(dy) > slop && abs(dy) > abs(dx)) { vertical = true; return false }
                    if (abs(dx) > slop && abs(dx) > abs(dy) && (dx < 0f || open)) { dragging = true; downX = e.x; parent?.requestDisallowInterceptTouchEvent(true) }
                    else return true
                }
                val raw = startTx + (e.x - downX)
                val w = width.toFloat()
                val v = if (raw > 0f) rubberBand(raw, w * 0.25f) else if (raw < -w) -w - rubberBand(-w - raw, w * 0.2f) else raw
                tx.snapTo(v)
                val nowArmed = -v > threshold()
                if (nowArmed != armed) { armed = nowArmed; hapticTap(); follow.animateTo(if (armed) 1f else 0f) }
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                val t = vt
                var vx = 0f
                if (t != null) { vt = velocityOf(t, e); vt?.computeCurrentVelocity(1000); vx = vt?.xVelocity ?: 0f; vt?.recycle(); vt = null }
                if (dragging) release(vx)
                else if (e.actionMasked == MotionEvent.ACTION_UP && open) {
                    if (e.x > width + content.translationX) commitDelete(0f) else settle(0f, 0f)
                }
                dragging = false
                return true
            }
        }
        return super.onTouchEvent(e)
    }

    private fun release(vx: Float) {
        val x = content.translationX
        val fastLeft = vx < -minFling * 8f
        val fastRight = vx > minFling * 4f
        when {
            armed || (fastLeft && -x > revealW * 0.8f) -> commitDelete(vx)
            fastRight -> settle(0f, vx)
            fastLeft || -x > revealW * 0.5f -> settle(-revealW, vx)
            else -> settle(0f, vx)
        }
    }

    private fun settle(target: Float, v: Float) {
        open = target != 0f
        armed = false; follow.animateTo(0f)
        tx.stiffness = 520f; tx.damping = 0.86f
        tx.animateTo(target, v)
    }

    /** Programmatically close an open row. */
    fun close() = settle(0f, 0f)

    /** Slide out, collapse and call [onDelete] (also used by the accessibility action). */
    fun commitDelete(velocity: Float = 0f) {
        if (deleting) return
        deleting = true; armed = true; follow.animateTo(1f)
        hapticSuccess()
        tx.stiffness = 380f; tx.damping = 1f
        tx.onRest = {
            tx.onRest = null
            if (!collapseOnDelete || Motion.reduced) onDelete?.invoke() else collapse()
        }
        tx.animateTo(-width.toFloat() - dpf(context, 24f), min(velocity, -dpf(context, 600f)))
    }

    private fun collapse() {
        val h0 = height
        val a = ValueAnimator.ofFloat(1f, 0f).setDuration(220L)
        a.interpolator = DecelerateInterpolator(1.5f)
        a.addUpdateListener { an ->
            val f = an.animatedValue as Float
            layoutParams?.let { lp -> lp.height = (h0 * f).roundToInt().coerceAtLeast(0); layoutParams = lp }
            alpha = f
        }
        a.addListener(object : android.animation.AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: android.animation.Animator) { onDelete?.invoke() }
        })
        a.start()
    }

    /** Put the row back after an undo (resets translation, height and alpha). */
    fun restore() {
        deleting = false; open = false; armed = false
        tx.onRest = null; tx.snapTo(0f); follow.snapTo(0f)
        layoutParams?.let { it.height = ViewGroup.LayoutParams.WRAP_CONTENT; layoutParams = it }
        alpha = 1f
    }

    override fun dispatchDraw(c: Canvas) {
        val x = content.translationX
        if (x < -0.5f) {
            val w = width.toFloat(); val h = height.toFloat()
            val r = dpf(context, radiusDp)
            val reveal = -x
            val k = Motion.clamp01(reveal / threshold())
            bg.color = blend(blend(pal.surfaceAlt, dangerColor, 0.75f), dangerColor, k)
            rect.set(max(0f, w - reveal - r * 2f), 0f, w, h)
            c.drawRoundRect(rect, r, r, bg)
            // icon: pinned to the slot, then (armed) follows the row's trailing edge
            val pinned = w - min(reveal, revealW) / 2f
            val fx = Motion.lerp(pinned, w - reveal + revealW / 2f, Motion.clamp01(follow.value))
            val ix = max(fx, w - reveal + dpf(context, 30f)).coerceAtMost(w - dpf(context, 30f))
            val appear = Motion.clamp01(reveal / (revealW * 0.6f))
            val s = dpf(context, 22f) * (0.6f + 0.4f * appear) * (1f + 0.12f * follow.value)
            fg.alpha = (255 * appear).toInt(); tp.alpha = fg.alpha
            val cy = h / 2f
            Icons.draw(c, IconKind.TRASH, ix, cy - dpf(context, 8f), s, fg, 2.2f)
            c.drawText(label, ix, cy + dpf(context, 18f), tp)
        }
        super.dispatchDraw(c)
    }

    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        info.addAction(AccessibilityNodeInfo.AccessibilityAction(actionId, label))
    }

    override fun performAccessibilityAction(action: Int, arguments: Bundle?): Boolean {
        if (action == actionId) { commitDelete(0f); return true }
        return super.performAccessibilityAction(action, arguments)
    }
}

/**
 * Drop-in ScrollView with iOS-like edges: pulling past the top or bottom stretches the content with
 * rubber-band resistance and springs back on release; a fling that hits an edge bounces softly.
 * Native glow is turned off. Same constructor as ScrollView.
 */
open class SpringScrollView(ctx: Context) : ScrollView(ctx) {
    /** Turn the rubber band off (e.g. inside a sheet). */
    var springEnabled = true
    private var pull = 0f
    private var touching = false
    private var lastScrollT = 0L
    private var scrollVel = 0f
    private val settle = Spring(330f, 0.9f, 0.5f) { content()?.translationY = it }

    init { overScrollMode = OVER_SCROLL_NEVER; Motion.sync(ctx) }

    private fun content(): View? = if (childCount > 0) getChildAt(0) else null
    private fun dim(): Float = height * 0.5f

    override fun dispatchTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> touching = true
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> touching = false
        }
        return super.dispatchTouchEvent(e)
    }

    override fun onScrollChanged(l: Int, t: Int, oldl: Int, oldt: Int) {
        super.onScrollChanged(l, t, oldl, oldt)
        val now = SystemClock.uptimeMillis()
        val dt = (now - lastScrollT).coerceAtLeast(1L)
        val prev = scrollVel
        scrollVel = if (dt > 100L) 0f else (t - oldt) * 1000f / dt
        lastScrollT = now
        if (touching || !springEnabled || Motion.reduced || pull != 0f) return
        val c = content() ?: return
        val range = max(0, c.height - (height - paddingTop - paddingBottom))
        val hitTop = t <= 0 && oldt > 0
        val hitBottom = range > 0 && t >= range && oldt < range
        if (hitTop || hitBottom) {
            // a fling arrived at the edge: carry its momentum into a soft bounce
            val v = (if (abs(prev) > abs(scrollVel)) prev else scrollVel)
            val cap = dpf(context, 2400f)
            val kick = (-v * 0.35f).coerceIn(-cap, cap)
            if (abs(kick) > dpf(context, 120f)) { settle.snapTo(c.translationY); settle.animateTo(0f, kick) }
        }
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (settle.isRunning) { settle.cancel(); pull = rubberBandInverse(content()?.translationY ?: 0f, dim()) }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                val cur = content()?.translationY ?: 0f
                pull = 0f
                if (cur != 0f) { settle.snapTo(cur); settle.animateTo(0f) }
            }
        }
        return super.onTouchEvent(e)
    }

    override fun onInterceptTouchEvent(e: MotionEvent): Boolean {
        if (e.actionMasked == MotionEvent.ACTION_DOWN && settle.isRunning) {
            settle.cancel(); pull = rubberBandInverse(content()?.translationY ?: 0f, dim())
        }
        return super.onInterceptTouchEvent(e)
    }

    override fun overScrollBy(deltaX: Int, deltaY: Int, scrollX: Int, scrollY: Int, scrollRangeX: Int, scrollRangeY: Int,
                              maxOverScrollX: Int, maxOverScrollY: Int, isTouchEvent: Boolean): Boolean {
        val c = content()
        if (!springEnabled || Motion.reduced || c == null) return super.overScrollBy(deltaX, deltaY, scrollX, scrollY, scrollRangeX, scrollRangeY, 0, 0, isTouchEvent)
        var d = deltaY
        if (isTouchEvent) {
            if (pull != 0f) {
                // undo the stretch before scrolling again
                val np = pull - d
                if ((pull > 0f && np <= 0f) || (pull < 0f && np >= 0f)) { d = (-np).toInt(); pull = 0f } else { pull = np; d = 0 }
            }
            if (pull == 0f && d != 0) {
                val ny = scrollY + d
                if (ny < 0) { pull = -ny.toFloat(); d = -scrollY }
                else if (ny > scrollRangeY) { pull = -(ny - scrollRangeY).toFloat(); d = scrollRangeY - scrollY }
            }
            settle.cancel()
            c.translationY = rubberBand(pull, dim())
        }
        return super.overScrollBy(deltaX, d, scrollX, scrollY, scrollRangeX, scrollRangeY, 0, 0, isTouchEvent)
    }
}

/**
 * Horizontal pager (onboarding, tips, weekly cards). Pages follow the finger, resist at the ends and
 * spring to the nearest page using the fling velocity. The dots indicator is a "worm": the active
 * pill stretches towards the next dot and squashes as it travels. `StepPager(ctx, pages)`; [next], [prev].
 */
class StepPager(ctx: Context, pages: List<View>) : ViewGroup(ctx) {
    private val pal = Theme.c(ctx)
    /** Active dot colour. */
    var accent = pal.coral
        set(v) { field = v; invalidate() }
    var showDots = true
        set(v) { field = v; requestLayout() }
    /** Called with the new index when a page settles as current. */
    var onPageChanged: ((Int) -> Unit)? = null
    var current = 0; private set
    val pageCount get() = pages.size

    private val pages = ArrayList<View>(pages)
    private val slop = ViewConfiguration.get(ctx).scaledTouchSlop
    private val minFling = ViewConfiguration.get(ctx).scaledMinimumFlingVelocity.toFloat()
    private val dotsH = dp(ctx, 28)
    private val dotR = dpf(ctx, 4f)
    private val dotGap = dpf(ctx, 16f)
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
    private var downX = 0f; private var downY = 0f; private var startPos = 0f
    private var dragging = false; private var vertical = false
    private var vt: VelocityTracker? = null
    private val pos = Spring(340f, 0.86f, 0.0008f) { applyPos(); invalidate() }

    init {
        Motion.sync(ctx)
        setWillNotDraw(false)
        for (p in this.pages) { (p.parent as? ViewGroup)?.removeView(p); addView(p) }
        contentDescription = "Page 1 of ${pages.size}"
    }

    /** Go to page [i]. */
    fun goTo(i: Int, animate: Boolean = true) {
        val t = i.coerceIn(0, (pages.size - 1).coerceAtLeast(0))
        if (animate && isAttachedToWindow) pos.animateTo(t.toFloat()) else { pos.snapTo(t.toFloat()); applyPos() }
        setCurrent(t)
    }

    /** Next page; false when already on the last. */
    fun next(): Boolean { if (current >= pages.size - 1) { shake(6f); return false }; goTo(current + 1); return true }
    /** Previous page; false when already on the first. */
    fun prev(): Boolean { if (current <= 0) return false; goTo(current - 1); return true }

    private fun setCurrent(i: Int) {
        if (i == current) return
        current = i
        hapticTap()
        contentDescription = "Page ${i + 1} of ${pages.size}"
        announceForAccessibility(contentDescription)
        onPageChanged?.invoke(i)
    }

    private fun applyPos() {
        val w = width.toFloat()
        val p = pos.value
        for (i in pages.indices) {
            val v = pages[i]
            val off = i - p
            v.translationX = off * w
            // neighbours recede a little: depth cue that they are "next", not just offset
            v.alpha = 1f - 0.35f * Motion.clamp01(abs(off))
            val s = 1f - 0.04f * Motion.clamp01(abs(off))
            v.scaleX = s; v.scaleY = s
            v.visibility = if (abs(off) < 1.2f) View.VISIBLE else View.INVISIBLE
        }
    }

    override fun onMeasure(wSpec: Int, hSpec: Int) {
        val w = MeasureSpec.getSize(wSpec)
        val extra = if (showDots) dotsH else 0
        val hMode = MeasureSpec.getMode(hSpec)
        val cs = MeasureSpec.makeMeasureSpec(w - paddingLeft - paddingRight, MeasureSpec.EXACTLY)
        var maxH = 0
        if (hMode == MeasureSpec.EXACTLY) {
            val ch = (MeasureSpec.getSize(hSpec) - extra - paddingTop - paddingBottom).coerceAtLeast(0)
            for (p in pages) p.measure(cs, MeasureSpec.makeMeasureSpec(ch, MeasureSpec.EXACTLY))
            setMeasuredDimension(w, MeasureSpec.getSize(hSpec)); return
        }
        val hs = if (hMode == MeasureSpec.AT_MOST) MeasureSpec.makeMeasureSpec((MeasureSpec.getSize(hSpec) - extra).coerceAtLeast(0), MeasureSpec.AT_MOST)
            else MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)
        for (p in pages) { p.measure(cs, hs); maxH = max(maxH, p.measuredHeight) }
        // equal heights so pages never jump
        val eq = MeasureSpec.makeMeasureSpec(maxH, MeasureSpec.EXACTLY)
        for (p in pages) if (p.measuredHeight != maxH) p.measure(cs, eq)
        setMeasuredDimension(w, resolveSize(maxH + extra + paddingTop + paddingBottom, hSpec))
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        for (p in pages) p.layout(paddingLeft, paddingTop, paddingLeft + p.measuredWidth, paddingTop + p.measuredHeight)
        applyPos()
    }

    override fun onInterceptTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = e.x; downY = e.y; dragging = false; vertical = false
                vt?.recycle(); vt = velocityOf(null, e)
                if (pos.isRunning) { pos.cancel(); startPos = pos.value; dragging = true; parent?.requestDisallowInterceptTouchEvent(true) }
                else startPos = pos.value
            }
            MotionEvent.ACTION_MOVE -> {
                vt = velocityOf(vt, e)
                if (!dragging && !vertical) {
                    val dx = e.x - downX; val dy = e.y - downY
                    if (abs(dy) > slop && abs(dy) > abs(dx)) vertical = true
                    else if (abs(dx) > slop && abs(dx) > abs(dy) * 1.2f) { dragging = true; downX = e.x; parent?.requestDisallowInterceptTouchEvent(true) }
                }
            }
        }
        return dragging
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        val w = width.toFloat().coerceAtLeast(1f)
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { downX = e.x; downY = e.y; startPos = pos.value; vt?.recycle(); vt = velocityOf(null, e); return true }
            MotionEvent.ACTION_MOVE -> {
                vt = velocityOf(vt, e)
                if (!dragging) {
                    val dx = e.x - downX; val dy = e.y - downY
                    if (abs(dy) > slop && abs(dy) > abs(dx)) return false
                    if (abs(dx) > slop) { dragging = true; downX = e.x; parent?.requestDisallowInterceptTouchEvent(true) } else return true
                }
                val raw = startPos - (e.x - downX) / w
                val last = (pages.size - 1).toFloat().coerceAtLeast(0f)
                val p = when {
                    raw < 0f -> rubberBand(raw, 0.5f)
                    raw > last -> last + rubberBand(raw - last, 0.5f)
                    else -> raw
                }
                pos.snapTo(p)
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                var vx = 0f
                val t = vt
                if (t != null) { val tt = velocityOf(t, e); tt.computeCurrentVelocity(1000); vx = tt.xVelocity; tt.recycle(); vt = null }
                if (dragging) {
                    val p = pos.value
                    val target = when {
                        vx < -minFling * 6f -> floor(p) + 1f
                        vx > minFling * 6f -> kotlin.math.ceil(p) - 1f
                        else -> Math.round(p).toFloat()
                    }.coerceIn(0f, (pages.size - 1).toFloat().coerceAtLeast(0f))
                    val pv = (-vx / w).coerceIn(-12f, 12f)
                    pos.animateTo(target, pv)
                    setCurrent(target.toInt())
                } else if (e.actionMasked == MotionEvent.ACTION_UP) performClick()
                dragging = false
                return true
            }
        }
        return super.onTouchEvent(e)
    }

    override fun performClick(): Boolean = super.performClick()

    override fun onDraw(c: Canvas) {
        if (!showDots || pages.size < 2) return
        val n = pages.size
        val cy = height - paddingBottom - dotsH / 2f
        val total = (n - 1) * dotGap
        val x0 = width / 2f - total / 2f
        dotPaint.color = withAlpha(pal.inkSoft, 0.35f)
        for (i in 0 until n) c.drawCircle(x0 + i * dotGap, cy, dotR, dotPaint)
        // worm: the leading edge races ahead in the first half, the tail catches up in the second
        val p = pos.value.coerceIn(0f, (n - 1).toFloat())
        val i = floor(p).toInt().coerceAtMost(n - 2)
        val f = p - i
        val head = x0 + (i + Motion.clamp01(f * 2f)) * dotGap
        val tail = x0 + (i + Motion.clamp01(f * 2f - 1f)) * dotGap
        val stretch = (head - tail) / dotGap        // 0..1
        val rr = dotR * (1f - 0.22f * stretch)      // squash while stretched
        rect.set(tail - dotR * 1.4f, cy - rr, head + dotR * 1.4f, cy + rr)
        dotPaint.color = accent
        c.drawRoundRect(rect, rr, rr, dotPaint)
    }
}
