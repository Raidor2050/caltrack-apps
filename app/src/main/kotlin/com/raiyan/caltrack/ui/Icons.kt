package com.raiyan.caltrack.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.View

/** Built-in line icons (24-unit grid, round caps). */
enum class IconKind {
    HOME, CAMERA, PLUS, PLAN, CART, WALLET, CHART, WATER, RUN, PERSON, SETTINGS, CHECK, CLOSE, SWAP,
    SEARCH, BACK, FLAME, LEAF, CLOCK, SPARKLE, IMAGE, SCALE, TRASH, EDIT, CHEVRON_RIGHT
}

/** Draws [IconKind]s with cached Paths. No allocation per draw. */
object Icons {
    private val strokes = arrayOfNulls<Path>(IconKind.values().size)
    private val fills = arrayOfNulls<Path>(IconKind.values().size)
    private val r = RectF()

    private fun Path.rr(l: Float, t: Float, rt: Float, b: Float, rad: Float) {
        r.set(l, t, rt, b); addRoundRect(r, rad, rad, Path.Direction.CW)
    }
    private fun Path.circle(x: Float, y: Float, rad: Float) = addCircle(x, y, rad, Path.Direction.CW)
    private fun Path.line(x1: Float, y1: Float, x2: Float, y2: Float) { moveTo(x1, y1); lineTo(x2, y2) }

    private fun build(k: IconKind) {
        val s = Path(); val f = Path()
        when (k) {
            IconKind.HOME -> {
                s.moveTo(3f, 10.5f); s.lineTo(12f, 3.5f); s.lineTo(21f, 10.5f)
                s.moveTo(5.5f, 9f); s.lineTo(5.5f, 20f); s.lineTo(18.5f, 20f); s.lineTo(18.5f, 9f)
                s.moveTo(10f, 20f); s.lineTo(10f, 14.5f); s.lineTo(14f, 14.5f); s.lineTo(14f, 20f)
            }
            IconKind.CAMERA -> {
                s.rr(3f, 7f, 21f, 19.5f, 3f)
                s.moveTo(8.5f, 7f); s.lineTo(10f, 4.5f); s.lineTo(14f, 4.5f); s.lineTo(15.5f, 7f)
                s.circle(12f, 13.2f, 3.6f); f.circle(17.8f, 10f, 0.9f)
            }
            IconKind.PLUS -> { s.line(12f, 5f, 12f, 19f); s.line(5f, 12f, 19f, 12f) }
            IconKind.PLAN -> {
                s.rr(3.5f, 5f, 20.5f, 20.5f, 3.5f); s.line(3.5f, 10f, 20.5f, 10f)
                s.line(8f, 3f, 8f, 7f); s.line(16f, 3f, 16f, 7f)
                f.circle(8.5f, 14.5f, 1.2f); f.circle(12f, 14.5f, 1.2f); f.circle(15.5f, 14.5f, 1.2f)
            }
            IconKind.CART -> {
                s.moveTo(2.5f, 4f); s.lineTo(5f, 4f); s.lineTo(7.5f, 15f); s.lineTo(18f, 15f); s.lineTo(20.5f, 7.5f); s.lineTo(6f, 7.5f)
                s.circle(9f, 19.2f, 1.4f); s.circle(17f, 19.2f, 1.4f)
            }
            IconKind.WALLET -> {
                s.rr(3f, 6.5f, 21f, 19.5f, 3f); s.rr(14.5f, 10.5f, 21f, 15.5f, 2f)
                s.moveTo(5.5f, 6.5f); s.lineTo(15f, 3.8f); s.lineTo(16.5f, 6.5f)
                f.circle(17.7f, 13f, 1f)
            }
            IconKind.CHART -> {
                s.line(6f, 19.5f, 6f, 13f); s.line(12f, 19.5f, 12f, 8.5f); s.line(18f, 19.5f, 18f, 4.5f)
            }
            IconKind.WATER -> {
                s.moveTo(12f, 3f); s.cubicTo(12f, 3f, 5.5f, 10.5f, 5.5f, 14.5f); s.cubicTo(5.5f, 18.1f, 8.4f, 21f, 12f, 21f)
                s.cubicTo(15.6f, 21f, 18.5f, 18.1f, 18.5f, 14.5f); s.cubicTo(18.5f, 10.5f, 12f, 3f, 12f, 3f); s.close()
                s.moveTo(9f, 14.8f); s.quadTo(9f, 17.6f, 11.4f, 18.2f)
            }
            IconKind.RUN -> {
                s.circle(14.5f, 4.5f, 2f)
                s.moveTo(13.5f, 8.2f); s.lineTo(11f, 13.5f); s.lineTo(14f, 16.5f); s.lineTo(13f, 21f)
                s.moveTo(11f, 13.5f); s.lineTo(8.5f, 17f); s.lineTo(5f, 17.5f)
                s.moveTo(7.5f, 10.5f); s.lineTo(10.5f, 8.2f); s.lineTo(13.5f, 8.2f); s.lineTo(16f, 11f); s.lineTo(19f, 11.5f)
            }
            IconKind.PERSON -> {
                s.circle(12f, 8f, 4f)
                s.moveTo(4.5f, 20.5f); s.cubicTo(5.5f, 16.5f, 8.5f, 14.5f, 12f, 14.5f); s.cubicTo(15.5f, 14.5f, 18.5f, 16.5f, 19.5f, 20.5f)
            }
            IconKind.SETTINGS -> {
                s.line(4f, 7f, 6.5f, 7f); s.circle(9f, 7f, 2.5f); s.line(11.5f, 7f, 20f, 7f)
                s.line(4f, 17f, 12.5f, 17f); s.circle(15f, 17f, 2.5f); s.line(17.5f, 17f, 20f, 17f)
            }
            IconKind.CHECK -> { s.moveTo(5f, 12.5f); s.lineTo(10f, 17.5f); s.lineTo(19.5f, 7f) }
            IconKind.CLOSE -> { s.line(6f, 6f, 18f, 18f); s.line(18f, 6f, 6f, 18f) }
            IconKind.SWAP -> {
                s.line(4f, 8.5f, 19f, 8.5f); s.moveTo(15.5f, 5f); s.lineTo(19f, 8.5f); s.lineTo(15.5f, 12f)
                s.line(20f, 15.5f, 5f, 15.5f); s.moveTo(8.5f, 12f); s.lineTo(5f, 15.5f); s.lineTo(8.5f, 19f)
            }
            IconKind.SEARCH -> { s.circle(10.5f, 10.5f, 6.5f); s.line(15.5f, 15.5f, 20.5f, 20.5f) }
            IconKind.BACK -> { s.moveTo(15f, 4.5f); s.lineTo(7.5f, 12f); s.lineTo(15f, 19.5f) }
            IconKind.FLAME -> {
                s.moveTo(12f, 2.5f); s.cubicTo(12.5f, 6.5f, 18.5f, 9f, 18.5f, 14.5f); s.cubicTo(18.5f, 18.4f, 15.6f, 21.5f, 12f, 21.5f)
                s.cubicTo(8.4f, 21.5f, 5.5f, 18.4f, 5.5f, 14.5f); s.cubicTo(5.5f, 11.5f, 7.5f, 9.5f, 8.5f, 8.5f)
                s.cubicTo(8.8f, 10.5f, 9.8f, 11.5f, 10.8f, 12f); s.cubicTo(10.5f, 8.5f, 11f, 5f, 12f, 2.5f); s.close()
                s.moveTo(12f, 21.5f); s.cubicTo(10f, 21.5f, 9f, 19.8f, 9f, 18.3f); s.cubicTo(9f, 16.3f, 11f, 15f, 12f, 13.5f)
                s.cubicTo(13f, 15f, 15f, 16.3f, 15f, 18.3f); s.cubicTo(15f, 19.8f, 14f, 21.5f, 12f, 21.5f)
            }
            IconKind.LEAF -> {
                s.moveTo(5f, 19f); s.cubicTo(4f, 11f, 9f, 4.5f, 20f, 4f); s.cubicTo(19.5f, 15f, 13f, 20f, 5f, 19f); s.close()
                s.line(4f, 20f, 14f, 10f)
            }
            IconKind.CLOCK -> { s.circle(12f, 12f, 9f); s.moveTo(12f, 7f); s.lineTo(12f, 12f); s.lineTo(15.5f, 14f) }
            IconKind.SPARKLE -> {
                s.moveTo(11f, 3.5f); s.quadTo(12f, 11f, 19.5f, 12.5f); s.quadTo(12f, 14f, 11f, 21.5f)
                s.quadTo(10f, 14f, 2.5f, 12.5f); s.quadTo(10f, 11f, 11f, 3.5f); s.close()
                s.line(19f, 2.8f, 19f, 6.8f); s.line(17f, 4.8f, 21f, 4.8f)
            }
            IconKind.IMAGE -> {
                s.rr(3.5f, 4.5f, 20.5f, 19.5f, 3.5f); s.circle(9f, 9.5f, 1.8f)
                s.moveTo(3.8f, 17f); s.lineTo(9f, 12.2f); s.lineTo(13f, 15.6f); s.lineTo(15.5f, 13.5f); s.lineTo(20.2f, 17.4f)
            }
            IconKind.SCALE -> {
                s.rr(4f, 8f, 20f, 20.5f, 4f); s.line(6f, 4.5f, 18f, 4.5f); s.line(12f, 4.5f, 12f, 8f)
                s.circle(12f, 14.5f, 3.3f); s.line(12f, 14.5f, 13.7f, 12.8f)
            }
            IconKind.TRASH -> {
                s.line(4f, 6.5f, 20f, 6.5f); s.moveTo(9f, 6.5f); s.lineTo(9.5f, 4f); s.lineTo(14.5f, 4f); s.lineTo(15f, 6.5f)
                s.moveTo(6f, 6.5f); s.lineTo(7f, 20f); s.lineTo(17f, 20f); s.lineTo(18f, 6.5f)
                s.line(10f, 10f, 10f, 16.5f); s.line(14f, 10f, 14f, 16.5f)
            }
            IconKind.EDIT -> {
                s.moveTo(4f, 20f); s.lineTo(5f, 15.8f); s.lineTo(15.8f, 5f); s.lineTo(19f, 8.2f); s.lineTo(8.2f, 19f); s.close()
                s.line(13.5f, 7.3f, 16.7f, 10.5f)
            }
            IconKind.CHEVRON_RIGHT -> { s.moveTo(9.5f, 5.5f); s.lineTo(16f, 12f); s.lineTo(9.5f, 18.5f) }
        }
        strokes[k.ordinal] = s
        fills[k.ordinal] = if (f.isEmpty) null else f
    }

    /**
     * Draws [kind] centred at (cx, cy) with side [size] px. [paint] colour is used; style/stroke are set here.
     */
    fun draw(c: Canvas, kind: IconKind, cx: Float, cy: Float, size: Float, paint: Paint, weight: Float = 2f) {
        if (strokes[kind.ordinal] == null) build(kind)
        val sc = size / 24f
        c.save()
        c.translate(cx - size / 2f, cy - size / 2f)
        c.scale(sc, sc)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = weight
        paint.strokeCap = Paint.Cap.ROUND
        paint.strokeJoin = Paint.Join.ROUND
        c.drawPath(strokes[kind.ordinal]!!, paint)
        val f = fills[kind.ordinal]
        if (f != null) { paint.style = Paint.Style.FILL; c.drawPath(f, paint); paint.style = Paint.Style.STROKE }
        c.restore()
    }
}

/** A simple icon view: `IconView(ctx, IconKind.WATER, color, 24f)`. */
class IconView(ctx: Context, kind: IconKind, color: Int = Theme.c(ctx).ink, private val sizeDp: Float = 24f) : View(ctx) {
    var kind: IconKind = kind
        set(v) { field = v; invalidate() }
    var color: Int = color
        set(v) { field = v; paint.color = v; invalidate() }
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }

    override fun onMeasure(w: Int, h: Int) {
        val s = dp(context, sizeDp)
        setMeasuredDimension(resolveSize(s + paddingLeft + paddingRight, w), resolveSize(s + paddingTop + paddingBottom, h))
    }

    override fun onDraw(canvas: Canvas) {
        val aw = width - paddingLeft - paddingRight
        val ah = height - paddingTop - paddingBottom
        val s = minOf(aw, ah).toFloat()
        Icons.draw(canvas, kind, paddingLeft + aw / 2f, paddingTop + ah / 2f, s, paint)
    }
}
