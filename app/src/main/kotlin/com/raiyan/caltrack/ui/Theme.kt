package com.raiyan.caltrack.ui

import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.text.TextPaint

/** A full set of colours for one appearance (light or dark). */
class Palette(
    val bg: Int, val surface: Int, val surfaceAlt: Int, val ink: Int, val inkSoft: Int, val line: Int,
    val coral: Int, val mint: Int, val sky: Int, val sun: Int, val plum: Int, val rose: Int, val teal: Int,
    /** Tint used for elevation shadows (warm in light mode). */
    val shadow: Int,
    /** Scrim behind sheets. */
    val scrim: Int,
    val isDark: Boolean
) {
    /** Accent colours in a stable order, handy for series. */
    val accents: IntArray get() = intArrayOf(coral, mint, sky, sun, plum, rose, teal)
}

/** Type scale. All system fonts; NUMBER_* styles use tabular figures so digits don't jitter. */
enum class TextStyle(val sizeSp: Float, val family: String, val tracking: Float, val tabular: Boolean = false, val lineMult: Float = 1f) {
    DISPLAY(40f, "sans-serif-black", -0.035f),
    HEADLINE(28f, "sans-serif-black", -0.025f),
    TITLE(22f, "sans-serif-medium", -0.012f),
    SUBTITLE(17f, "sans-serif-medium", -0.005f),
    BODY(15f, "sans-serif", 0f, lineMult = 1.18f),
    BODY_STRONG(15f, "sans-serif-medium", 0f, lineMult = 1.18f),
    CAPTION(12f, "sans-serif", 0.01f),
    LABEL(11f, "sans-serif-medium", 0.06f),
    NUMBER_XL(44f, "sans-serif-black", -0.035f, true),
    NUMBER_L(28f, "sans-serif-black", -0.02f, true),
    NUMBER(17f, "sans-serif-medium", 0f, true),
    NUMBER_SM(12f, "sans-serif-medium", 0f, true)
}

/** Design tokens: colours, radii, type, sizing helpers. */
object Theme {
    private fun h(v: Long) = v.toInt()

    val Light = Palette(
        bg = h(0xFFFFF8F1), surface = h(0xFFFFFFFF), surfaceAlt = h(0xFFF6EFE7), ink = h(0xFF1D1B2C),
        inkSoft = h(0xFF6E6A7C), line = h(0xFFECE3D9), coral = h(0xFFFF6B4A), mint = h(0xFF22C49A),
        sky = h(0xFF3D8BFF), sun = h(0xFFFFB52E), plum = h(0xFF7B5CFA), rose = h(0xFFFF5C8A), teal = h(0xFF14A3B8),
        shadow = h(0xFF8A5A3C), scrim = h(0x661D1B2C), isDark = false
    )
    val Dark = Palette(
        bg = h(0xFF14131C), surface = h(0xFF1F1D2A), surfaceAlt = h(0xFF292636), ink = h(0xFFF4F1FA),
        inkSoft = h(0xFFA39FB2), line = h(0xFF322E40), coral = h(0xFFFF7A5C), mint = h(0xFF35D3A9),
        sky = h(0xFF5B9DFF), sun = h(0xFFFFC34F), plum = h(0xFF9479FF), rose = h(0xFFFF749C), teal = h(0xFF2BB8CC),
        shadow = h(0xFF000000), scrim = h(0x99000000), isDark = true
    )

    /** Force light (false) / dark (true); null follows system night mode. */
    var forceDark: Boolean? = null

    const val R_CARD = 24f
    const val R_CHIP = 14f
    const val R_PILL = 999f
    const val TOUCH_MIN = 48f

    /** True when the system (or [forceDark]) asks for dark mode. */
    fun isDark(ctx: Context): Boolean = forceDark
        ?: ((ctx.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES)

    /** Current palette for this context. */
    fun c(ctx: Context): Palette = if (isDark(ctx)) Dark else Light

    private val faces = HashMap<String, Typeface>()

    /** Cached system typeface for a family name like "sans-serif-medium". */
    fun typeface(family: String): Typeface = faces.getOrPut(family) { Typeface.create(family, Typeface.NORMAL) }

    /** A ready-to-use TextPaint for custom drawing in the given style. */
    fun textPaint(ctx: Context, style: TextStyle, color: Int, align: Paint.Align = Paint.Align.LEFT): TextPaint =
        TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = sp(ctx, style.sizeSp)
            typeface = typeface(style.family)
            letterSpacing = style.tracking
            if (style.tabular) fontFeatureSettings = "tnum"
            this.color = color
            textAlign = align
        }
}

/** dp → px (rounded). */
fun dp(ctx: Context, v: Float): Int = (v * ctx.resources.displayMetrics.density + 0.5f).toInt()
fun dp(ctx: Context, v: Int): Int = dp(ctx, v.toFloat())
/** dp → px as float. */
fun dpf(ctx: Context, v: Float): Float = v * ctx.resources.displayMetrics.density
/** sp → px as float. */
@Suppress("DEPRECATION")
fun sp(ctx: Context, v: Float): Float = v * ctx.resources.displayMetrics.scaledDensity

// ---------- colour math (allocation free) ----------

/** Replace alpha of [c] with [a] (0..1). */
fun withAlpha(c: Int, a: Float): Int = (c and 0x00FFFFFF) or (((a.coerceIn(0f, 1f) * 255f) + 0.5f).toInt() shl 24)

/** Linear blend between two ARGB colours. */
fun blend(a: Int, b: Int, t: Float): Int {
    val u = t.coerceIn(0f, 1f)
    val aa = (a ushr 24) and 0xFF; val ar = (a shr 16) and 0xFF; val ag = (a shr 8) and 0xFF; val ab = a and 0xFF
    val ba = (b ushr 24) and 0xFF; val br = (b shr 16) and 0xFF; val bg = (b shr 8) and 0xFF; val bb = b and 0xFF
    return ((aa + (ba - aa) * u).toInt() shl 24) or ((ar + (br - ar) * u).toInt() shl 16) or
        ((ag + (bg - ag) * u).toInt() shl 8) or (ab + (bb - ab) * u).toInt()
}

fun darken(c: Int, f: Float): Int = blend(c, (c and 0xFF000000.toInt()) or 0x000000, f)
fun lighten(c: Int, f: Float): Int = blend(c, (c and 0xFF000000.toInt()) or 0xFFFFFF, f)

/** Readable foreground (white or near-black) on top of [c]. */
fun onColor(c: Int): Int {
    val r = Color.red(c) / 255f; val g = Color.green(c) / 255f; val b = Color.blue(c) / 255f
    val lum = 0.2126f * r + 0.7152f * g + 0.0722f * b
    return if (lum > 0.62f) 0xFF1D1B2C.toInt() else Color.WHITE
}
