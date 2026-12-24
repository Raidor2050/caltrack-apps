package com.raiyan.caltrack.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.sign

/** One bottom-nav tab. */
class NavTab(val icon: IconKind, val label: String)

/**
 * Floating pill nav bar. Tabs are split around a raised centre "+" action.
 * The selection blob slides on a spring and stretches in its direction of travel; the new icon bounces.
 * Pass 4 tabs for a symmetric 2 + FAB + 2 bar (any count works). Listen with [onSelect] / [onCenter].
 */
class BottomNav(ctx: Context, private val tabs: List<NavTab>, private val accent: Int = Theme.c(ctx).coral) : FrameLayout(ctx) {
    private val pal = Theme.c(ctx)
    var onSelect: ((Int) -> Unit)? = null
    var onCenter: (() -> Unit)? = null
    var selectedIndex = 0; private set
    private val bar = Bar(ctx)
    private val fab = Fab(ctx)
    private val items = ArrayList<TabItem>()
    private val barLp: LayoutParams
    private val baseBottom = dp(ctx, 12)

    init {
        clipChildren = false; clipToPadding = false
        tabs.forEachIndexed { i, t -> val it = TabItem(ctx, i, t); items.add(it); bar.addView(it) }
        barLp = LayoutParams(LayoutParams.MATCH_PARENT, dp(ctx, 64), Gravity.BOTTOM).apply {
            leftMargin = dp(ctx, 16); rightMargin = dp(ctx, 16); topMargin = dp(ctx, 26); bottomMargin = baseBottom
        }
        addView(bar, barLp)
        addView(fab, LayoutParams(dp(ctx, 60), dp(ctx, 60), Gravity.TOP or Gravity.CENTER_HORIZONTAL))
        items.getOrNull(0)?.setSel(true, false)
    }

    /** Add the navigation-bar inset (px) below the bar. */
    fun setBottomInset(px: Int) { barLp.bottomMargin = baseBottom + px; bar.layoutParams = barLp }

    /** Select tab [i]. [notify] fires [onSelect]. */
    fun select(i: Int, animate: Boolean = true, notify: Boolean = false) {
        if (i !in tabs.indices) return
        val changed = i != selectedIndex
        items.getOrNull(selectedIndex)?.setSel(false, animate)
        selectedIndex = i
        items[i].setSel(true, animate)
        if (changed && animate) items[i].bounce()
        bar.moveBlob(animate)
        if (notify) onSelect?.invoke(i)
    }

    private inner class Bar(ctx: Context) : ViewGroup(ctx) {
        private val blobPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val r = RectF()
        private val blob = Spring(420f, 0.68f, 0.5f) { invalidate() }
        private var placed = false
        private val centreGap = dp(ctx, 76)

        init {
            setWillNotDraw(false)
            background = GradientDrawable().apply { cornerRadius = dpf(ctx, 32f); setColor(pal.surface) }
            softShadow(10f)
        }

        fun moveBlob(animate: Boolean) {
            val it = items.getOrNull(selectedIndex) ?: return
            if (it.width == 0) return
            val x = it.left + it.width / 2f
            if (animate && placed) blob.animateTo(x) else { blob.snapTo(x); placed = true }
        }

        override fun onMeasure(w: Int, h: Int) {
            val width = MeasureSpec.getSize(w)
            val height = dp(context, 64)
            val n = items.size
            val leftN = n / 2; val rightN = n - leftN
            val half = (width - centreGap) / 2
            for ((i, it) in items.withIndex()) {
                val slot = if (i < leftN) half / leftN.coerceAtLeast(1) else half / rightN.coerceAtLeast(1)
                it.measure(MeasureSpec.makeMeasureSpec(slot, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY))
            }
            setMeasuredDimension(width, resolveSize(height, h))
        }

        override fun onLayout(changed: Boolean, l: Int, t: Int, rr: Int, b: Int) {
            val n = items.size
            val leftN = n / 2
            val w = rr - l
            var x = 0
            for ((i, it) in items.withIndex()) {
                if (i == leftN) x = w - (n - leftN) * it.measuredWidth
                it.layout(x, 0, x + it.measuredWidth, it.measuredHeight)
                x += it.measuredWidth
            }
            moveBlob(placed)
        }

        override fun onDraw(c: Canvas) {
            if (!placed) return
            val v = blob.velocity
            val slotW = items.getOrNull(selectedIndex)?.width?.toFloat() ?: return
            val stretch = min(abs(v) * 0.02f, slotW * 0.55f)
            val bw = min(slotW - dpf(context, 6f), dpf(context, 64f)) + stretch
            val bh = dpf(context, 50f) - stretch * 0.16f
            val cx = blob.value + sign(v) * stretch * 0.22f
            r.set(cx - bw / 2f, height / 2f - bh / 2f, cx + bw / 2f, height / 2f + bh / 2f)
            blobPaint.color = withAlpha(accent, if (pal.isDark) 0.22f else 0.13f)
            c.drawRoundRect(r, bh / 2f, bh / 2f, blobPaint)
        }
    }

    private inner class TabItem(ctx: Context, val index: Int, val tab: NavTab) : View(ctx) {
        private val icon = Paint(Paint.ANTI_ALIAS_FLAG)
        private val label = Theme.textPaint(ctx, TextStyle.LABEL, pal.inkSoft, Paint.Align.CENTER).apply { textSize = sp(ctx, 10.5f); letterSpacing = 0.02f }
        private val sel = Spring(500f, 0.9f) { invalidate() }
        private val hop = Spring(520f, 0.3f, 0.002f) { invalidate() }

        init {
            contentDescription = tab.label
            pressable(0.9f, haptic = true) { select(index, notify = true) }
        }

        fun setSel(on: Boolean, animate: Boolean) {
            isSelected = on
            if (animate) sel.animateTo(if (on) 1f else 0f) else sel.snapTo(if (on) 1f else 0f)
        }

        fun bounce() { hop.snapTo(0f); hop.animateTo(0f, 9f) }

        override fun onDraw(c: Canvas) {
            val s = sel.value
            val b = hop.value
            val d = resources.displayMetrics.density
            val cx = width / 2f
            val iy = height / 2f - d * 7f
            icon.color = blend(pal.inkSoft, accent, s)
            c.save()
            c.translate(0f, -b * d * 4f)
            c.scale(1f - 0.1f * b, 1f + 0.1f * b, cx, iy + d * 11f)
            Icons.draw(c, tab.icon, cx, iy, d * 24f, icon, 2f + 0.3f * s)
            c.restore()
            label.color = blend(pal.inkSoft, pal.ink, s)
            c.drawText(tab.label, cx, height / 2f + d * 18f, label)
        }
    }

    private inner class Fab(ctx: Context) : View(ctx) {
        private val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accent }
        private val fg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = onColor(accent) }
        private val spin = Spring(380f, 0.55f) { invalidate() }

        init {
            contentDescription = "Add"
            outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(view: View, outline: Outline) { outline.setOval(0, 0, view.width, view.height) }
            }
            softShadow(12f)
            pressable(0.88f) {
                spin.snapTo(0f); spin.animateTo(1f)
                onCenter?.invoke()
            }
        }

        override fun onDraw(c: Canvas) {
            val r = min(width, height) / 2f
            c.drawCircle(width / 2f, height / 2f, r, bg)
            c.save(); c.rotate(spin.value * 90f, width / 2f, height / 2f)
            Icons.draw(c, IconKind.PLUS, width / 2f, height / 2f, r * 1.05f, fg, 2.6f)
            c.restore()
        }
    }
}
