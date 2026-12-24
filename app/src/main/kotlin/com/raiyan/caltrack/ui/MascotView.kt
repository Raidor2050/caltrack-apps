package com.raiyan.caltrack.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.os.SystemClock
import android.text.Layout
import android.text.StaticLayout
import android.view.MotionEvent
import android.view.View
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.atan2
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/** Pip's moods: change face, brows and body tint. */
enum class Mood { HAPPY, HUNGRY, THIRSTY, PROUD, SLEEPY, CHEER }

/**
 * "Pip", the app's original blob buddy with a little sprout on top. Always alive: breathing, blinking,
 * eye darts, a sprout that lags and settles on a damped spring (follow-through), and eyes that follow [lookAt].
 * Every action has anticipation (crouch / lean-back), squash and stretch that keeps volume, arcs and
 * slow-in/slow-out. Actions: [hop], [cheer], [drink], [wave], [nod], [love], [hug], [happy], [yawn],
 * [proud], [concern], or by name with [react]. Tap = giggle. [say] pops a speech bubble.
 * [waterLevel] 0..1 shows liquid inside the body (water screen).
 * Frame cost: no allocation in onDraw, idles at 30 fps, pauses off screen / in background (FrameGate),
 * and with animations off (reduced motion) there are no idle loops and actions are skipped.
 */
class MascotView(ctx: Context) : View(ctx) {
    private val pal = Theme.c(ctx)
    private enum class Act { NONE, HOP, CHEER, DRINK, WAVE, NOD, GIGGLE, LOVE, HUG, HAPPY, YAWN, PROUD, CONCERN }

    // ---- geometry (unit space 220 x 280; body local origin = bottom centre) ----
    private val body = Path()
    private val belly = RectF(-46f, -72f, 46f, -8f)
    private val happyEye = Path()
    private val smile = Path()
    private val bigSmile = Path()
    private val cheerMouth = Path()
    private val wavy = Path()
    private val wave = Path()
    private val star = Path()
    private val heart = Path()
    private val drop = Path()
    private val leaf = Path()
    private val stalk = Path()
    private val tmp = RectF()
    private val locA = IntArray(2)
    private val locB = IntArray(2)

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val zPaint = Theme.textPaint(ctx, TextStyle.TITLE, pal.plum, Paint.Align.CENTER)
    private val bubbleText = Theme.textPaint(ctx, TextStyle.BODY_STRONG, pal.ink).apply { textSize = sp(ctx, 14f) }
    private val bubblePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bubbleStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = dpf(ctx, 1f) }
    private val bubbleRect = RectF()
    private val tail = Path()

    // ---- state ----
    var mood: Mood = Mood.HAPPY; private set
    /** Base body colour (Pip's own colour; set per person with [setTint]). */
    private var base = pal.coral
    private var fromColor = pal.coral
    private var toColor = pal.coral
    private val moodT = Spring(160f, 1f, 0.002f) { invalidate() }
    private val lookX = Spring(90f, 0.7f, 0.002f) { invalidate() }
    private val lookY = Spring(90f, 0.7f, 0.002f) { invalidate() }
    private val water = Spring(60f, 0.6f, 0.001f) { invalidate() }
    private var lastLookAt = 0L
    private val born = SystemClock.uptimeMillis()
    private var nextBlink = born + 1800L
    private var blinkStart = -1000L
    private var act = Act.NONE
    private var actStart = 0L
    private var actDur = 1L
    private var sparkleStart = -10_000L
    private var layout: StaticLayout? = null
    private val bubble = Spring(420f, 0.6f, 0.002f) { invalidate() }
    private val hideBubble = Runnable { bubble.animateTo(0f) }
    /** Stops the idle loop while Pip is off screen. */
    private val gate = FrameGate(this)

    /** Liquid inside the body, 0..1 (animated). */
    var waterLevel: Float
        get() = water.target
        set(v) { water.animateTo(v.coerceIn(0f, 1f)) }

    init {
        Motion.sync(ctx)
        contentDescription = "Pip, your buddy"
        isClickable = true
        // pear-shaped blob
        body.moveTo(0f, -148f)
        body.cubicTo(40f, -148f, 58f, -120f, 60f, -92f)
        body.cubicTo(62f, -70f, 74f, -56f, 74f, -34f)
        body.cubicTo(74f, -10f, 46f, 0f, 0f, 0f)
        body.cubicTo(-46f, 0f, -74f, -10f, -74f, -34f)
        body.cubicTo(-74f, -56f, -62f, -70f, -60f, -92f)
        body.cubicTo(-58f, -120f, -40f, -148f, 0f, -148f)
        body.close()
        happyEye.moveTo(-11f, 4f); happyEye.quadTo(0f, -12f, 11f, 4f)
        smile.moveTo(-11f, -2f); smile.quadTo(0f, 9f, 11f, -2f)
        bigSmile.moveTo(-14f, -4f); bigSmile.quadTo(0f, 16f, 14f, -4f); bigSmile.close()
        cheerMouth.moveTo(-16f, -6f); cheerMouth.lineTo(16f, -6f); cheerMouth.quadTo(16f, 16f, 0f, 16f); cheerMouth.quadTo(-16f, 16f, -16f, -6f); cheerMouth.close()
        wavy.moveTo(-12f, 0f); wavy.cubicTo(-8f, -5f, -4f, 5f, 0f, 0f); wavy.cubicTo(4f, -5f, 8f, 5f, 12f, 0f)
        star.moveTo(0f, -1f); star.quadTo(0.12f, -0.12f, 1f, 0f); star.quadTo(0.12f, 0.12f, 0f, 1f)
        star.quadTo(-0.12f, 0.12f, -1f, 0f); star.quadTo(-0.12f, -0.12f, 0f, -1f); star.close()
        heart.moveTo(0f, 0.95f)
        heart.cubicTo(-0.35f, 0.62f, -1f, 0.25f, -1f, -0.28f); heart.cubicTo(-1f, -0.72f, -0.62f, -1f, -0.3f, -1f)
        heart.cubicTo(-0.12f, -1f, 0f, -0.86f, 0f, -0.64f); heart.cubicTo(0f, -0.86f, 0.12f, -1f, 0.3f, -1f)
        heart.cubicTo(0.62f, -1f, 1f, -0.72f, 1f, -0.28f); heart.cubicTo(1f, 0.25f, 0.35f, 0.62f, 0f, 0.95f); heart.close()
        drop.moveTo(0f, -1.6f); drop.cubicTo(0.5f, -0.7f, 1f, -0.2f, 1f, 0.35f); drop.cubicTo(1f, 0.9f, 0.5f, 1.2f, 0f, 1.2f)
        drop.cubicTo(-0.5f, 1.2f, -1f, 0.9f, -1f, 0.35f); drop.cubicTo(-1f, -0.2f, -0.5f, -0.7f, 0f, -1.6f); drop.close()
        leaf.moveTo(0f, 0f); leaf.quadTo(9f, -8f, 20f, 0f); leaf.quadTo(9f, 8f, 0f, 0f); leaf.close()
        moodT.snapTo(1f)
    }

    /** Change mood (face + tint crossfade). */
    fun setMood(m: Mood) {
        if (m == mood) return
        fromColor = currentBodyColor()
        mood = m; toColor = moodColor(m)
        moodT.snapTo(0f); moodT.animateTo(1f)
    }

    /** Give Pip someone's own colour (e.g. the partner's), crossfading from the current tint. */
    fun setTint(color: Int) {
        if (color == base) return
        base = color
        fromColor = currentBodyColor(); toColor = moodColor(mood)
        moodT.snapTo(0f); moodT.animateTo(1f)
    }

    private fun moodColor(m: Mood) = when (m) {
        Mood.HAPPY -> base
        Mood.HUNGRY -> blend(base, pal.sun, 0.35f)
        Mood.THIRSTY -> blend(base, pal.sky, 0.28f)
        Mood.PROUD -> blend(base, pal.rose, 0.3f)
        Mood.SLEEPY -> blend(base, pal.plum, 0.32f)
        Mood.CHEER -> blend(base, pal.sun, 0.18f)
    }

    private fun currentBodyColor() = blend(fromColor, toColor, moodT.value)

    /** Point the eyes at (x, y) in this view's coordinates; they drift back after a few seconds. */
    fun lookAt(x: Float, y: Float) {
        lookX.stiffness = 140f; lookY.stiffness = 140f
        val cx = width / 2f; val cy = height * 0.55f
        lookX.animateTo(((x - cx) / (width * 0.5f)).coerceIn(-1f, 1f))
        lookY.animateTo(((y - cy) / (height * 0.5f)).coerceIn(-1f, 1f))
        lastLookAt = SystemClock.uptimeMillis()
    }

    /** Point the eyes at a screen coordinate (e.g. a touch elsewhere). */
    fun lookAtScreen(rawX: Float, rawY: Float) {
        getLocationOnScreen(locA)
        lookAt(rawX - locA[0], rawY - locA[1])
    }

    /** Point the eyes at the centre of another view (e.g. the button that was just pressed). */
    fun lookAt(target: View) {
        if (!isAttachedToWindow || !target.isAttachedToWindow) return
        target.getLocationOnScreen(locB); getLocationOnScreen(locA)
        lookAt(locB[0] - locA[0] + target.width / 2f, locB[1] - locA[1] + target.height / 2f)
    }

    fun hop() = start(Act.HOP, 650)
    fun cheer() = start(Act.CHEER, 1150)
    fun drink() = start(Act.DRINK, 2100)
    fun wave() = start(Act.WAVE, 1500)
    fun nod() = start(Act.NOD, 800)
    /** Love reaction: heart eyes, deep blush, a happy sway and little hearts above the head. */
    fun love() = start(Act.LOVE, 1900)
    /** Hug reaction: arms wrap around, a big squish and a blush. */
    fun hug() = start(Act.HUG, 1500)
    /** Two little side-to-side hops on an arc with happy eyes. */
    fun happy() = start(Act.HAPPY, 1300)
    /** Sleepy: a big stretch-and-yawn, then a droopy exhale. */
    fun yawn() = start(Act.YAWN, 2300)
    /** Proud (goal met): a crouch, then puffs up tall, chin up, with a little sparkle. */
    fun proud() = start(Act.PROUD, 1700)
    /** Gentle concern (e.g. water is low): leans in, worried brows, hands together, a small sweat drop. */
    fun concern() = start(Act.CONCERN, 1900)
    private fun giggle() = start(Act.GIGGLE, 560)

    /**
     * Play a reaction by name. Kinds: hop, cheer, drink, wave, nod, love, hug, happy, giggle,
     * sleepy/yawn, proud, concern (aliases: jump, celebrate, goal, water, sip, hi, hello, yes, heart,
     * kiss, joy, tired, night, done, worried, thirsty, low_water, sad). Unknown kinds hop.
     */
    fun react(kind: String) {
        when (kind.trim().lowercase()) {
            "cheer", "celebrate", "goal", "party" -> cheer()
            "drink", "water", "sip" -> drink()
            "wave", "hi", "hello", "bye" -> wave()
            "nod", "yes", "ok" -> nod()
            "love", "heart", "kiss", "iloveyou", "i_love_you" -> love()
            "hug", "cuddle" -> hug()
            "happy", "joy", "yay" -> happy()
            "giggle", "tickle", "laugh" -> giggle()
            "sleepy", "yawn", "tired", "night", "sleep" -> yawn()
            "proud", "done", "goal_met", "streak" -> proud()
            "concern", "worried", "thirsty", "low_water", "sad", "hungry", "skipped" -> concern()
            else -> hop()
        }
    }

    private fun start(a: Act, ms: Long) {
        if (Motion.reduced) { invalidate(); return }
        act = a; actStart = SystemClock.uptimeMillis(); actDur = ms
        when (a) {
            Act.CHEER -> sparkleStart = actStart + (ms * 0.3f).toLong()
            Act.PROUD -> sparkleStart = actStart + (ms * 0.28f).toLong()
            else -> {}
        }
        // a blink on a change of action reads as a thought starting (secondary action)
        if (Random.nextFloat() < 0.5f) blinkStart = actStart
        lastDrawNanos = 0L
        invalidate()
    }

    /** Speech bubble that pops in for [durationMs]. */
    fun say(msg: String, durationMs: Long = 2500L) {
        val maxW = (width.takeIf { it > 0 } ?: dp(context, 200)) - dp(context, 24)
        val w = min(bubbleText.measureText(msg).toInt() + 1, maxW).coerceAtLeast(dp(context, 40))
        layout = StaticLayout.Builder.obtain(msg, 0, msg.length, bubbleText, w)
            .setAlignment(Layout.Alignment.ALIGN_CENTER).setMaxLines(3).setEllipsize(android.text.TextUtils.TruncateAt.END)
            .setIncludePad(false).build()
        removeCallbacks(hideBubble)
        bubble.snapTo(0f); bubble.animateTo(1f)
        postDelayed(hideBubble, durationMs)
        announceForAccessibility(msg)
        invalidate()
    }

    override fun onMeasure(w: Int, h: Int) {
        setMeasuredDimension(resolveSize(dp(context, 180), w), resolveSize(dp(context, 230), h))
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { lookAt(e.x, e.y); return true }
            MotionEvent.ACTION_MOVE -> { lookAt(e.x, e.y); return true }
            MotionEvent.ACTION_UP -> { giggle(); hapticTap(); performClick(); return true }
        }
        return super.onTouchEvent(e)
    }

    override fun performClick(): Boolean = super.performClick()

    override fun onDetachedFromWindow() { removeCallbacks(hideBubble); gate.detach(); super.onDetachedFromWindow() }

    // ---------------------------------------------------------------------------------------------

    // per-frame outputs of the action solver
    private var jy = 0f; private var jx = 0f; private var sx = 1f; private var sy = 1f
    private var armL = REST; private var armR = REST
    private var faceDy = 0f; private var tilt = 0f
    private var holding = false; private var sipping = false; private var eyesHappy = false
    private var faceOverride: Mood? = null
    private var blush = 0f; private var heartEyes = false; private var heartsP = -1f; private var armsFront = false
    private var landQ = -1f; private var yawnAmt = 0f; private var sweatP = -1f; private var eyeDy = 0f

    // sprout (follow-through): tip is a damped mass that trails its anchor on the head
    private var tipX = 110f; private var tipY = 84f; private var tipVx = 0f; private var tipVy = 0f
    private var tipInit = false
    private var lastDrawNanos = 0L
    // idle life
    private var nextDart = born + 2600L
    private var dartOut = false
    private var night = false
    private var nextNightCheck = 0L
    private var nextIdleYawn = 0L
    /** At night (22:00–05:00) a happy Pip gets droopy eyes and yawns now and then. */
    var nightAware = true

    private fun bell(a: Float, b: Float, p: Float): Float { val m = (a + b) / 2f; return Motion.smooth(a, m, p) * (1f - Motion.smooth(m, b, p)) }

    /** Jump curve: anticipation crouch → stretch in air on an arc → landing squash with damped settle. Volume kept. */
    private fun jump(p: Float, height: Float, lean: Float = 0f) {
        when {
            p < 0.22f -> { val k = Motion.easeOutCubic(p / 0.22f); sy = 1f - 0.18f * k; jy = 0f; tilt -= lean * 0.5f * k }
            p < 0.7f -> {
                val q = (p - 0.22f) / 0.48f
                jy = -height * sin(PI.toFloat() * q)           // slow-in/out at the apex
                val st = abs(cos(PI.toFloat() * q))
                sy = Motion.lerp(0.82f, 1f + 0.16f * st, Motion.clamp01(q * 6f))
                tilt += lean * cos(PI.toFloat() * q)            // leans into the rise, back on the fall
            }
            else -> {
                val q = (p - 0.7f) / 0.3f
                val f = exp(-3.5f * q) * cos(2.5f * PI.toFloat() * q)
                sy = 1f - 0.17f * f; jy = 0f; landQ = q
            }
        }
        sx = 1f / sqrt(sy)
    }

    private fun solve(now: Long) {
        jy = 0f; jx = 0f; sx = 1f; sy = 1f; armL = REST; armR = REST; faceDy = 0f; tilt = 0f
        holding = false; sipping = false; eyesHappy = false; faceOverride = null
        blush = 0f; heartEyes = false; heartsP = -1f; armsFront = false
        landQ = -1f; yawnAmt = 0f; sweatP = -1f; eyeDy = 0f
        if (act == Act.NONE) return
        val p = (now - actStart) / actDur.toFloat()
        if (p >= 1f) { act = Act.NONE; return }
        when (act) {
            Act.HOP -> { jump(p, 34f); eyesHappy = p > 0.3f && p < 0.75f }
            Act.CHEER -> {
                jump(p, 58f)
                // arms dip with the crouch (anticipation), shoot up, wiggle, then overlap down after landing
                val dip = bell(0f, 0.22f, p)
                val up = Motion.smooth(0.16f, 0.36f, p) * (1f - Motion.smooth(0.8f, 1f, p))
                val wig = sin(p * 18f) * 0.18f * up
                armL = Motion.lerp(REST, 2.45f, up) - 0.35f * dip + wig; armR = Motion.lerp(REST, 2.45f, up) - 0.35f * dip - wig
                faceOverride = Mood.CHEER
            }
            Act.HAPPY -> {
                val second = p >= 0.5f
                val hp = if (second) (p - 0.5f) * 2f else p * 2f
                val dir = if (second) -1f else 1f
                jump(hp, 22f, 5f * dir)
                val travel = Motion.smooth(0.22f, 0.7f, hp)
                jx = if (second) 12f * (1f - travel) else 12f * travel      // arc: linear x under a sine y
                armL = Motion.lerp(REST, 1.7f, bell(0.15f, 0.85f, hp)); armR = armL
                eyesHappy = true; faceOverride = Mood.PROUD
            }
            Act.WAVE -> {
                val e = 0.2f
                val dip = bell(0f, e, p)                                    // lean toward the arm + arm dips first
                val up = Motion.smooth(e * 0.5f, e, p) * (1f - Motion.smooth(0.85f, 1f, p))
                armR = Motion.lerp(REST, 2.3f, up) - 0.4f * dip + 0.38f * sin((p - e) * 6f * PI.toFloat()) * up
                tilt = 3f * dip - 4f * up
                sy = 1f - 0.04f * dip; sx = 1f / sqrt(sy)
                faceOverride = Mood.HAPPY
            }
            Act.NOD -> {
                val n = abs(sin(p * 2f * PI.toFloat()))
                faceDy = 7f * n * (1f - p * 0.3f); sy = 1f - 0.03f * n; sx = 1f / sqrt(sy)
            }
            Act.DRINK -> {
                holding = true
                val pre = bell(0f, 0.14f, p)
                val up = Motion.smooth(0.06f, 0.2f, p) * (1f - Motion.smooth(0.82f, 1f, p))
                armR = Motion.lerp(REST, -1.9f, up) + 0.25f * pre
                sipping = p > 0.2f && p < 0.8f
                eyesHappy = sipping
                tilt = 3f * up
                sy = 1f - 0.04f * pre
                if (sipping) { val s = sin((p - 0.2f) * 5f * 2f * PI.toFloat()); sy = 1f + 0.025f * s }
                sx = 1f / sqrt(sy)
                if (p > 0.82f) { val q = (p - 0.82f) / 0.18f; sy = 1f + 0.05f * sin(q * PI.toFloat()); sx = 1f / sqrt(sy); eyesHappy = true } // satisfied "ahh"
            }
            Act.GIGGLE -> {
                val s = sin(p * 5f * PI.toFloat()) * (1f - p)
                sy = 1f - 0.1f * s; sx = 1f / sqrt(sy); eyesHappy = true; faceOverride = Mood.PROUD
                tilt = 3f * sin(p * 3f * PI.toFloat()) * (1f - p)
            }
            Act.LOVE -> {
                val pre = bell(0f, 0.12f, p)
                val up = Motion.smooth(0.06f, 0.18f, p) * (1f - Motion.smooth(0.85f, 1f, p))
                blush = up; heartEyes = p > 0.1f && p < 0.9f; heartsP = p
                tilt = 5f * sin(p * 4f * PI.toFloat()) * up
                val b = abs(sin(p * 4f * PI.toFloat())) * up
                sy = 1f + 0.05f * b - 0.06f * pre; sx = 1f / sqrt(sy); jy = -6f * b
                armL = Motion.lerp(REST, 0.35f, up); armR = armL; armsFront = up > 0.5f
                faceOverride = Mood.PROUD
            }
            Act.HUG -> {
                val open = bell(0f, 0.28f, p)                               // arms open wide first
                val wrap = Motion.smooth(0.16f, 0.32f, p) * (1f - Motion.smooth(0.8f, 1f, p))
                val wob = sin(p * 3f * PI.toFloat()) * wrap
                sx = 1f + 0.12f * wrap + 0.03f * wob - 0.03f * open; sy = 1f - 0.1f * wrap - 0.02f * wob + 0.05f * open
                val a = REST + (2.1f - REST) * open + (-1.35f - REST) * wrap
                armL = a; armR = a; armsFront = wrap > 0.35f
                blush = wrap; eyesHappy = wrap > 0.2f; tilt = 2.5f * wob
                faceOverride = Mood.PROUD
            }
            Act.YAWN -> {
                val pre = bell(0f, 0.16f, p)
                val stretch = Motion.smooth(0.1f, 0.38f, p) * (1f - Motion.smooth(0.55f, 0.74f, p))
                val exhale = bell(0.68f, 1f, p)
                sy = 1f + 0.09f * stretch - 0.04f * pre - 0.05f * exhale; sx = 1f / sqrt(sy)
                armL = Motion.lerp(REST, 2.6f, stretch); armR = Motion.lerp(REST, 2.5f, stretch)
                tilt = 3f * stretch * sin(p * 2f * PI.toFloat())
                yawnAmt = Motion.smooth(0.12f, 0.34f, p) * (1f - Motion.smooth(0.55f, 0.72f, p))
                faceDy = 3f * exhale
                faceOverride = Mood.SLEEPY
            }
            Act.PROUD -> {
                val pre = bell(0f, 0.16f, p)
                val puff = Motion.smooth(0.12f, 0.3f, p) * (1f - Motion.smooth(0.86f, 1f, p))
                sy = 1f + 0.06f * puff - 0.07f * pre; sx = 1f + 0.06f * puff + 0.05f * pre
                jy = -5f * puff
                faceDy = -4f * puff; eyeDy = -0.4f * puff
                armL = Motion.lerp(REST, 0.5f, puff); armR = armL
                eyesHappy = puff > 0.3f; blush = 0.5f * puff
                tilt = 1.5f * sin(p * 2f * PI.toFloat()) * puff
                faceOverride = Mood.PROUD
            }
            Act.CONCERN -> {
                val lean = Motion.smooth(0f, 0.22f, p) * (1f - Motion.smooth(0.82f, 1f, p))
                sy = 1f - 0.04f * lean; sx = 1f / sqrt(sy)
                faceDy = 4f * lean; eyeDy = -0.35f * lean
                tilt = 5f * lean
                armL = Motion.lerp(REST, -0.5f, lean); armR = armL; armsFront = lean > 0.3f
                sweatP = Motion.clamp01((p - 0.2f) / 0.7f)
                faceOverride = Mood.THIRSTY
            }
            Act.NONE -> {}
        }
    }

    /** Idle life: eye darts, the night check and the odd night-time yawn. No allocation except once a minute. */
    private fun idleLife(now: Long) {
        if (now >= nextNightCheck) {
            val ms = System.currentTimeMillis()
            val h = (((ms + java.util.TimeZone.getDefault().getOffset(ms)) / 3_600_000L) % 24L).toInt()
            night = h >= 22 || h < 5
            nextNightCheck = now + 60_000L
            if (nextIdleYawn == 0L) nextIdleYawn = now + 8000L
        }
        if (act != Act.NONE) return
        if (lastLookAt == 0L && now >= nextDart) {
            // a quick saccade out, then back: eyes that never move look dead
            dartOut = !dartOut
            lookX.stiffness = 420f; lookY.stiffness = 420f
            if (dartOut) { lookX.animateTo(Random.nextFloat() * 0.9f - 0.45f); lookY.animateTo(Random.nextFloat() * 0.4f - 0.2f) }
            else { lookX.animateTo(0f); lookY.animateTo(0f) }
            nextDart = now + if (dartOut) 700L + Random.nextLong(900L) else 2500L + Random.nextLong(4000L)
        }
        if (nightAware && night && mood == Mood.HAPPY && now >= nextIdleYawn) {
            nextIdleYawn = now + 40_000L + Random.nextLong(30_000L)
            yawn()
        }
    }

    /** Integrates the sprout tip toward its rest point on the head (semi-implicit Euler, fixed substeps). */
    private fun stepSprout(restX: Float, restY: Float, reduced: Boolean) {
        val nowN = System.nanoTime()
        var dt = if (lastDrawNanos == 0L) 1f / 60f else (nowN - lastDrawNanos) / 1_000_000_000f
        lastDrawNanos = nowN
        if (!tipInit || reduced) { tipX = restX; tipY = restY; tipVx = 0f; tipVy = 0f; tipInit = true; return }
        if (dt > 0.05f) dt = 0.05f
        val h = dt / 4f
        for (i in 0 until 4) {
            tipVx += (SPROUT_K * (restX - tipX) - SPROUT_C * tipVx) * h
            tipVy += (SPROUT_K * (restY - tipY) - SPROUT_C * tipVy) * h
            tipX += tipVx * h; tipY += tipVy * h
        }
    }

    override fun onDraw(c: Canvas) {
        val now = SystemClock.uptimeMillis()
        val reduced = Motion.reduced
        val t = (now - born) / 1000f
        if (!reduced && now >= nextBlink) {
            blinkStart = now
            nextBlink = now + if (Random.nextFloat() < 0.18f) 260L else 2000L + Random.nextLong(3500L)   // sometimes a double blink
        }
        val bl = now - blinkStart
        var open = if (bl in 0L..159L) 1f - sin(PI.toFloat() * bl / 160f) else 1f
        if (lastLookAt != 0L && now - lastLookAt > 3500L) { lookX.stiffness = 90f; lookY.stiffness = 90f; lookX.animateTo(0f); lookY.animateTo(0f); lastLookAt = 0L }
        if (!reduced) idleLife(now)
        solve(now)
        if (!reduced && act == Act.NONE) jy += -3f * (0.5f + 0.5f * sin(t * 2f * PI.toFloat() / 2.6f))   // gentle idle bob
        val breath = if (reduced) 0f else sin(t * 2f * PI.toFloat() / 3.4f)
        val faceMood = faceOverride ?: mood
        if (faceMood == Mood.SLEEPY) open = min(open, 0.42f)
        else if (nightAware && night && faceMood == Mood.HAPPY && act == Act.NONE) open = min(open, 0.72f)
        if (yawnAmt > 0f) open = min(open, 1f - 0.95f * yawnAmt)

        val s = min(width / 220f, height / 280f)
        val ox = (width - 220f * s) / 2f
        val oy = (height - 280f * s) / 2f
        c.save()
        c.translate(ox, oy); c.scale(s, s)

        val bx = 110f + jx; val by = 262f + jy
        // ground shadow (shrinks as Pip rises)
        val air = Motion.clamp01(-jy / 80f)
        fill.color = withAlpha(pal.ink, 0.10f * (1f - air * 0.6f))
        val sw = 58f * (1f - air * 0.45f) * sx
        tmp.set(bx - sw, 258f, bx + sw, 268f); c.drawOval(tmp, fill)
        // landing dust puffs
        if (landQ in 0f..0.8f) {
            val q = landQ / 0.8f; val e = Motion.easeOutCubic(q)
            fill.color = withAlpha(pal.inkSoft, 0.22f * (1f - q))
            for (i in 0..1) { val side = i * 2 - 1f; c.drawCircle(bx + side * (52f + 30f * e), 258f - 8f * e, 4f + 5f * e, fill) }
        }

        val bodyC = currentBodyColor()
        val bodyDark = darken(bodyC, 0.18f)
        val bellyC = blend(bodyC, 0xFFFFFFFF.toInt(), if (pal.isDark) 0.4f else 0.55f)

        // sprout anchor on the top of the head, after body scale + tilt
        val bsy = sy * (1f + 0.018f * breath)
        val tr = tilt * (PI.toFloat() / 180f)
        val ax = bx + 146f * bsy * sin(tr); val ay = by - 146f * bsy * cos(tr)
        val sway = if (reduced) 0f else 0.07f * sin(t * 2f * PI.toFloat() / 3.1f)
        val restA = tr + sway
        val restX = ax + SPROUT_L * sin(restA); val restY = ay - SPROUT_L * cos(restA)
        stepSprout(restX, restY, reduced)
        // keep the stalk length believable
        var dx = tipX - ax; var dy = tipY - ay
        val len = sqrt(dx * dx + dy * dy).coerceAtLeast(0.001f)
        val cl = len.coerceIn(SPROUT_L * 0.7f, SPROUT_L * 1.3f)
        if (cl != len) { dx *= cl / len; dy *= cl / len; tipX = ax + dx; tipY = ay + dy }
        val lagX = tipX - restX; val lagY = tipY - restY
        // stalk curves from the head toward the lagging tip
        val ctrlX = ax + (restX - ax) * 0.55f; val ctrlY = ay + (restY - ay) * 0.55f
        stalk.rewind(); stalk.moveTo(ax, ay + 6f); stalk.quadTo(ctrlX, ctrlY, tipX, tipY)
        line.color = bodyDark; line.strokeWidth = 5f
        c.drawPath(stalk, line)
        val dirDeg = atan2(tipY - ctrlY, tipX - ctrlX) * (180f / PI.toFloat())
        val leafC = blend(pal.mint, bodyC, 0.15f)
        fill.color = leafC
        c.save(); c.translate(tipX, tipY); c.rotate(dirDeg - 42f); c.drawPath(leaf, fill); c.restore()
        c.save(); c.translate(tipX, tipY); c.rotate(dirDeg + 46f); c.scale(0.8f, 0.8f); c.drawPath(leaf, fill); c.restore()

        c.save()
        c.translate(bx, by)
        c.rotate(tilt)
        c.scale(sx * (1f - 0.012f * breath), bsy)

        // feet
        fill.color = bodyDark
        tmp.set(-44f, -11f, -12f, 7f); c.drawOval(tmp, fill)
        tmp.set(12f, -11f, 44f, 7f); c.drawOval(tmp, fill)
        // arms behind the body
        line.color = bodyDark; line.strokeWidth = 13f
        if (!armsFront) { drawArm(c, -1f, armL); if (!holding) drawArm(c, 1f, armR) }
        // body + belly (jiggles with the sprout: overlapping action) + soft highlight
        fill.color = bodyC; c.drawPath(body, fill)
        val bellyDy = (lagY * 0.12f).coerceIn(-4f, 4f)
        fill.color = bellyC; c.save(); c.translate(0f, bellyDy); c.drawOval(belly, fill); c.restore()
        fill.color = withAlpha(0xFFFFFFFF.toInt(), 0.22f)
        tmp.set(-44f, -138f, -14f, -112f); c.save(); c.rotate(-28f, -29f, -125f); c.drawOval(tmp, fill); c.restore()
        if (armsFront) { line.color = bodyDark; line.strokeWidth = 13f; drawArm(c, -1f, armL); drawArm(c, 1f, armR) }

        // water inside
        val wl = water.value
        if (wl > 0.003f) {
            c.save(); c.clipPath(body)
            val ys = -148f * wl
            wave.rewind(); wave.moveTo(-80f, ys)
            var x = -80f
            while (x <= 80f) { wave.lineTo(x, ys + 3.2f * sin(x * 0.08f + t * 3.2f) + 1.6f * sin(x * 0.17f - t * 2.1f)); x += 8f }
            wave.lineTo(80f, 6f); wave.lineTo(-80f, 6f); wave.close()
            fill.color = withAlpha(pal.sky, 0.55f); c.drawPath(wave, fill)
            c.restore()
        }

        // face (lags a touch behind the body, like the sprout)
        c.save()
        c.translate(lookX.value * 5f + (lagX * 0.1f).coerceIn(-3f, 3f), faceDy + lookY.value * 3f + (lagY * 0.06f).coerceIn(-2f, 2f))
        drawFace(c, faceMood, open, t)
        c.restore()

        // worried sweat drop slides down the side of the head
        if (sweatP in 0f..1f) {
            val q = sweatP
            fill.color = withAlpha(pal.sky, 0.9f * (1f - Motion.smooth(0.7f, 1f, q)) * Motion.smooth(0f, 0.15f, q))
            c.save(); c.translate(58f, -126f + 22f * Motion.easeInCubic(q)); c.scale(6f, 6f); c.drawPath(drop, fill); c.restore()
        }

        if (holding) {
            line.color = bodyDark; line.strokeWidth = 13f
            val hx = 52f + ARM * sin(armR); val hy = -64f + ARM * cos(armR)
            c.drawLine(52f, -64f, hx, hy, line)
            drawGlass(c, hx - 4f, hy - 10f, if (sipping) -24f else -8f, (now - actStart) / actDur.toFloat())
        }
        c.restore()

        // sparkle burst
        val spark = (now - sparkleStart) / 750f
        if (spark in 0f..1f) {
            val cx = bx; val cy = by - 130f
            val e = Motion.easeOutCubic(spark)
            val n = if (act == Act.PROUD) 6 else 10
            for (i in 0 until n) {
                val a = i * (2f * PI.toFloat() / n) + 0.3f
                val d = 40f + 55f * e
                fill.color = withAlpha(when (i % 3) { 0 -> pal.sun; 1 -> pal.mint; else -> pal.sky }, 1f - spark)
                c.save(); c.translate(cx + cos(a) * d, cy + sin(a) * d * 0.8f); val k = 7f * (1f - spark * 0.5f); c.scale(k, k)
                c.drawPath(star, fill); c.restore()
            }
        }
        if (heartsP in 0f..1f) {
            for (i in 0 until 3) {
                val q = Motion.clamp01((heartsP - 0.12f - i * 0.18f) / 0.55f)
                if (q <= 0f || q >= 1f) continue
                val hx = bx + (i - 1) * 42f + sin(q * 9f + i) * 6f
                val hy = by - 160f - 60f * q
                fill.color = withAlpha(if (i == 1) pal.rose else blend(pal.rose, pal.coral, 0.4f), 1f - q * q)
                c.save(); c.translate(hx, hy); val k = 9f + 5f * Motion.easeOutBack(min(1f, q * 3f)); c.scale(k, k); c.drawPath(heart, fill); c.restore()
            }
        }
        if (faceMood == Mood.SLEEPY && !reduced) {
            val z = (t % 2.4f) / 2.4f
            zPaint.alpha = ((1f - z) * 255).toInt(); zPaint.textSize = 22f
            c.drawText("z", 168f + z * 14f, 120f - z * 40f, zPaint)
        }
        c.restore()

        drawBubble(c, oy + (262f + jy - 155f) * s)
        if (!reduced) {
            // full rate while acting, easing or while the sprout still swings; breathing + blinks idle at 30 fps
            val settling = abs(tipVx) + abs(tipVy) > 6f
            val idle = act == Act.NONE && !settling && !moodT.isRunning && !lookX.isRunning && !lookY.isRunning &&
                !water.isRunning && !bubble.isRunning && now - sparkleStart > 1200L && now - blinkStart > 200L
            gate.next(if (idle) 30 else 60)
        }
    }

    override fun onAttachedToWindow() { super.onAttachedToWindow(); gate.attach() }
    override fun onVisibilityAggregated(isVisible: Boolean) { super.onVisibilityAggregated(isVisible); gate.onVisibility(isVisible) }
    override fun onWindowVisibilityChanged(visibility: Int) { super.onWindowVisibilityChanged(visibility); gate.onVisibility(visibility == VISIBLE) }

    private fun drawArm(c: Canvas, side: Float, a: Float) {
        val sxp = 52f * side
        c.drawLine(sxp, -64f, sxp + side * ARM * sin(a), -64f + ARM * cos(a), line)
    }

    private fun drawGlass(c: Canvas, x: Float, y: Float, angle: Float, p: Float) {
        c.save(); c.rotate(angle, x, y)
        tmp.set(x - 10f, y - 14f, x + 10f, y + 14f)
        fill.color = withAlpha(0xFFFFFFFF.toInt(), 0.75f); c.drawRoundRect(tmp, 4f, 4f, fill)
        val lvl = 1f - Motion.clamp01((p - 0.2f) / 0.6f) * 0.7f
        tmp.set(x - 8f, y + 12f - 24f * lvl, x + 8f, y + 12f)
        fill.color = withAlpha(pal.sky, 0.8f); c.drawRoundRect(tmp, 3f, 3f, fill)
        line.color = withAlpha(pal.sky, 0.9f); line.strokeWidth = 2f
        tmp.set(x - 10f, y - 14f, x + 10f, y + 14f); c.drawRoundRect(tmp, 4f, 4f, line)
        c.restore()
    }

    private fun drawFace(c: Canvas, m: Mood, open: Float, t: Float) {
        val ink = pal.ink.let { if (pal.isDark) 0xFF1D1B2C.toInt() else it }
        val closedHappy = eyesHappy || m == Mood.PROUD
        // cheeks
        if (m == Mood.HAPPY || m == Mood.PROUD || m == Mood.CHEER || eyesHappy || blush > 0f) {
            fill.color = withAlpha(pal.rose, 0.32f + 0.4f * blush)
            tmp.set(-52f, -90f, -34f, -80f); c.drawOval(tmp, fill)
            tmp.set(34f, -90f, 52f, -80f); c.drawOval(tmp, fill)
        }
        for (si in 0..1) {
            val side = si * 2 - 1
            val ex = 24f * side; val ey = -104f
            if (heartEyes) {
                fill.color = pal.rose
                c.save(); c.translate(ex, ey); val k = 15f + 1.5f * sin(t * 14f); c.scale(k, k); c.drawPath(heart, fill); c.restore()
                continue
            }
            if (closedHappy) {
                line.color = ink; line.strokeWidth = 5f
                c.save(); c.translate(ex, ey); c.drawPath(happyEye, line); c.restore()
                continue
            }
            c.save()
            c.scale(1f, open.coerceAtLeast(0.06f), ex, ey + if (m == Mood.SLEEPY) 8f else 0f)
            val big = if (m == Mood.CHEER) 1.08f else 1f
            fill.color = 0xFFFFFFFF.toInt(); c.drawCircle(ex, ey, 17f * big, fill)
            val lx = lookX.value; val ly = lookY.value + eyeDy + if (m == Mood.HUNGRY) -0.5f else 0f
            val px = ex + lx * 6f; val py = ey + ly * 6f
            fill.color = ink; c.drawCircle(px, py, 10.5f * big, fill)
            fill.color = 0xFFFFFFFF.toInt()
            c.drawCircle(px - 3.6f, py - 4f, if (m == Mood.CHEER) 4.8f else 3.8f, fill)
            c.drawCircle(px + 3.2f, py + 3.6f, 1.6f, fill)
            c.restore()
            // brows
            val inner: Float; val outer: Float
            when (m) {
                Mood.HUNGRY -> { inner = -128f; outer = -127f }
                Mood.THIRSTY -> { inner = -131f; outer = -123f }
                Mood.CHEER -> { inner = -131f; outer = -131f }
                else -> { inner = 0f; outer = 0f }
            }
            if (inner != 0f) {
                line.color = withAlpha(ink, 0.85f); line.strokeWidth = 4f
                c.drawLine(ex - side * 8f, inner, ex + side * 9f, outer, line)
            }
        }
        // mouth
        c.save(); c.translate(0f, -80f)
        when {
            sipping -> { fill.color = ink; tmp.set(-4f, -3f, 4f, 5f); c.drawOval(tmp, fill) }
            yawnAmt > 0.05f -> {
                fill.color = ink; val w = 5f + 4f * yawnAmt; tmp.set(-w, -4f, w, 2f + 20f * yawnAmt); c.drawOval(tmp, fill)
                fill.color = pal.rose; val tw = w * 0.6f; tmp.set(-tw, 2f + 12f * yawnAmt, tw, 2f + 19f * yawnAmt); c.drawOval(tmp, fill)
            }
            m == Mood.HAPPY -> { line.color = ink; line.strokeWidth = 4.5f; c.drawPath(smile, line) }
            m == Mood.PROUD -> { fill.color = ink; c.drawPath(bigSmile, fill) }
            m == Mood.CHEER -> {
                fill.color = ink; c.drawPath(cheerMouth, fill)
                c.save(); c.clipPath(cheerMouth); fill.color = pal.rose; tmp.set(-9f, 6f, 9f, 20f); c.drawOval(tmp, fill); c.restore()
            }
            m == Mood.HUNGRY -> {
                fill.color = ink; tmp.set(-7f, -6f, 7f, 8f); c.drawOval(tmp, fill)
                val d = (t % 2f) / 2f
                fill.color = withAlpha(pal.sky, 0.85f * (1f - d)); c.drawCircle(11f, 4f + d * 8f, 2.6f, fill)
            }
            m == Mood.THIRSTY -> { line.color = ink; line.strokeWidth = 4f; c.drawPath(wavy, line) }
            m == Mood.SLEEPY -> { fill.color = ink; tmp.set(-4f, -2f, 4f, 6f); c.drawOval(tmp, fill) }
        }
        c.restore()
    }

    private fun drawBubble(c: Canvas, anchorY: Float) {
        val l = layout ?: return
        val p = bubble.value
        if (p <= 0.01f) return
        val padH = dpf(context, 12f); val padV = dpf(context, 8f)
        val bw = l.width + padH * 2; val bh = l.height + padV * 2
        val tipX = width / 2f
        val tipY = anchorY.coerceAtLeast(bh + dpf(context, 10f))
        val left = (tipX - bw / 2f).coerceIn(dpf(context, 4f), width - bw - dpf(context, 4f))
        val top = tipY - dpf(context, 8f) - bh
        c.save()
        c.scale(p, p, tipX, tipY)
        bubblePaint.color = pal.surface
        bubblePaint.alpha = (Motion.clamp01(p) * 255).toInt()
        bubbleStroke.color = pal.line
        bubbleRect.set(left, top, left + bw, top + bh)
        val r = dpf(context, 16f)
        c.drawRoundRect(bubbleRect, r, r, bubblePaint)
        c.drawRoundRect(bubbleRect, r, r, bubbleStroke)
        tail.reset()
        tail.moveTo(tipX - dpf(context, 8f), top + bh - 1f); tail.lineTo(tipX, tipY); tail.lineTo(tipX + dpf(context, 8f), top + bh - 1f); tail.close()
        c.drawPath(tail, bubblePaint)
        c.translate(left + padH, top + padV)
        bubbleText.alpha = (Motion.clamp01(p) * 255).toInt()
        l.draw(c)
        c.restore()
    }

    private companion object {
        const val REST = 1.05f; const val ARM = 36f
        const val SPROUT_L = 26f
        const val SPROUT_K = 240f
        /** 2·ζ·√k with ζ ≈ 0.3: a lively but quickly settling wobble. */
        const val SPROUT_C = 9.3f
    }
}
