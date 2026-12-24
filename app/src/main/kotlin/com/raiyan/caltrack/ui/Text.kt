package com.raiyan.caltrack.ui

import android.animation.ValueAnimator
import android.content.Context
import android.util.TypedValue
import android.view.animation.DecelerateInterpolator
import android.widget.TextView
import kotlin.math.abs
import kotlin.math.roundToLong

/** Creates a TextView in the given type style. */
fun text(ctx: Context, style: TextStyle, color: Int = Theme.c(ctx).ink, value: CharSequence = ""): TextView =
    TextView(ctx).apply { applyStyle(style, color); text = value }

/** Applies a [TextStyle] (size, family, tracking, tabular figures) to any TextView. */
fun TextView.applyStyle(style: TextStyle, color: Int = Theme.c(context).ink) {
    setTextSize(TypedValue.COMPLEX_UNIT_SP, style.sizeSp)
    typeface = Theme.typeface(style.family)
    letterSpacing = style.tracking
    fontFeatureSettings = if (style.tabular) "tnum" else null
    includeFontPadding = style == TextStyle.BODY || style == TextStyle.BODY_STRONG
    if (style.lineMult != 1f) setLineSpacing(0f, style.lineMult)
    setTextColor(color)
}

/** Number formatting helpers (no Locale surprises). */
object Fmt {
    /** 1234.4 → "1,234". */
    fun int(v: Float): String = group(v.roundToLong())
    /** One decimal: 2.46 → "2.5". */
    fun one(v: Float): String {
        val t = (v * 10f).roundToLong()
        val sign = if (t < 0) "-" else ""
        val a = abs(t)
        return sign + group(a / 10) + "." + (a % 10)
    }
    /** Money: 12.5 → "$12.50". */
    fun money(v: Float, symbol: String = "$"): String {
        val cents = (v * 100f).roundToLong()
        val sign = if (cents < 0) "-" else ""
        val a = abs(cents)
        val c = a % 100
        return sign + symbol + group(a / 100) + "." + (if (c < 10) "0$c" else "$c")
    }
    private fun group(n: Long): String {
        val neg = n < 0
        val s = abs(n).toString()
        val sb = StringBuilder(s.length + 4)
        if (neg) sb.append('-')
        for (i in s.indices) {
            if (i > 0 && (s.length - i) % 3 == 0) sb.append(',')
            sb.append(s[i])
        }
        return sb.toString()
    }
}

/**
 * A number that counts to its new value with an ease-out (tabular digits, so no jitter).
 * `setValue(1840f)`; customise [format], [prefix], [suffix].
 */
class CountUpText(ctx: Context, style: TextStyle = TextStyle.NUMBER_XL, color: Int = Theme.c(ctx).ink) : TextView(ctx) {
    var format: (Float) -> String = { Fmt.int(it) }
    var prefix: String = ""
    var suffix: String = ""
    /** Final (target) value. */
    var value = 0f; private set
    private var shown = 0f
    private var anim: ValueAnimator? = null

    init { applyStyle(style, color); render(0f) }

    /** Count from the currently shown number to [v]. */
    fun setValue(v: Float, animate: Boolean = true, durationMs: Long = 750L) {
        value = v
        anim?.cancel()
        Motion.sync(context)
        if (!animate || Motion.reduced || shown == v) { render(v); return }
        val from = shown
        anim = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = durationMs
            interpolator = DecelerateInterpolator(2f)
            addUpdateListener { a -> render(from + (v - from) * (a.animatedValue as Float)) }
            start()
        }
    }

    private fun render(v: Float) {
        shown = v
        text = prefix + format(v) + suffix
        contentDescription = prefix + format(value) + suffix
    }

    override fun onDetachedFromWindow() { anim?.end(); super.onDetachedFromWindow() }
}
