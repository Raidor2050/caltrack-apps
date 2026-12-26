package com.raiyan.caltrack.ml

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.os.Handler
import android.os.Looper
import com.raiyan.caltrack.engine.DishInfo
import com.raiyan.caltrack.engine.FoodGuess
import com.raiyan.caltrack.engine.FoodGuesses
import com.raiyan.caltrack.engine.Updater
import org.tensorflow.lite.Interpreter
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.util.concurrent.Executors

import kotlin.math.min

/**
 * On-device food recognition, no API key: Google's open AIY food classifier (2,023 dishes, Apache 2.0) run by
 * TensorFlow Lite. The model (21 MB) is downloaded once from the app's own site and checked against a fixed
 * SHA-256 before it is used; nothing about the photo leaves the phone.
 */
object FoodModel {
    const val FILE = "models/food-v1.tflite"
    const val SIZE_MB = 21
    private const val SHA256 = "03dd6d9129501f97be00775d9e17b5d9ad13be730149352adb8f4ca953b7a650"
    private const val BYTES = 21151551L

    private val worker by lazy { Executors.newSingleThreadExecutor { r -> Thread(r, "caltrack-foodml").apply { isDaemon = true } } }
    private val main by lazy { Handler(Looper.getMainLooper()) }
    @Volatile private var interpreter: Interpreter? = null
    @Volatile private var table: Map<Int, DishInfo>? = null
    @Volatile var downloading = false; private set

    private fun file(ctx: Context) = File(ctx.filesDir, FILE)
    fun ready(ctx: Context): Boolean = file(ctx).let { it.isFile && it.length() == BYTES }

    /** Downloads and verifies the model. [progress] gets 0–100 on the main thread; [done] gets null or an error. */
    fun download(ctx: Context, progress: (Int) -> Unit, done: (String?) -> Unit) {
        val app = ctx.applicationContext ?: ctx
        if (downloading) { done("Already downloading"); return }
        downloading = true
        worker.execute {
            val err = runCatching { fetch(app) { p -> main.post { runCatching { progress(p) } } } }.exceptionOrNull()
            downloading = false
            main.post { runCatching { done(err?.let { friendly(it) }) } }
        }
    }

    private fun fetch(ctx: Context, progress: (Int) -> Unit) {
        val target = file(ctx); target.parentFile?.mkdirs()
        val tmp = File(target.path + ".part")
        var last: Throwable? = null
        for (base in listOf(Updater.base(ctx), "https://raidor2050.github.io/caltrack-apps/").distinct()) {
            try {
                val conn = (URL(base + FILE).openConnection() as HttpURLConnection).apply { connectTimeout = 20_000; readTimeout = 60_000 }
                try {
                    if (conn.responseCode != 200) throw java.io.IOException("HTTP ${conn.responseCode}")
                    val md = MessageDigest.getInstance("SHA-256"); var got = 0L; var shown = -1
                    conn.inputStream.use { input -> tmp.outputStream().use { out ->
                        val buf = ByteArray(64 * 1024)
                        while (true) {
                            val n = input.read(buf); if (n < 0) break
                            out.write(buf, 0, n); md.update(buf, 0, n); got += n
                            if (got > BYTES) throw java.io.IOException("too large")
                            val pct = (got * 100 / BYTES).toInt(); if (pct != shown) { shown = pct; progress(pct) }
                        }
                    } }
                    val hex = md.digest().joinToString("") { "%02x".format(it) }
                    if (got != BYTES || hex != SHA256) { tmp.delete(); throw SecurityException("The download didn't match") }
                    if (!tmp.renameTo(target)) throw java.io.IOException("Couldn't save")
                    return
                } finally { conn.disconnect() }
            } catch (t: Throwable) { last = t; tmp.delete() }
        }
        throw last ?: java.io.IOException("download failed")
    }

    /** Top dishes for the photos of one meal, or an error, delivered on the main thread. */
    fun recognise(ctx: Context, photoPaths: List<String>, done: (List<FoodGuess>, String?) -> Unit) {
        val app = ctx.applicationContext ?: ctx
        worker.execute {
            val r = runCatching {
                val tab = table ?: FoodGuesses.parseTable(app.assets.open("food_labels.tsv").bufferedReader().use { it.readText() }).also { table = it }
                val interp = interpreter ?: Interpreter(file(app), Interpreter.Options().setNumThreads(2)).also { interpreter = it }
                val scores = photoPaths.take(4).mapNotNull { p -> load(p)?.let { score(interp, it) } }
                if (scores.isEmpty()) throw IllegalStateException("photo")
                FoodGuesses.top(FoodGuesses.average(scores), tab, 3)
            }
            main.post {
                runCatching {
                    r.fold({ done(it, if (it.isEmpty()) "I couldn't tell what this is. Pick it below." else null) },
                        { e -> if (e is IllegalStateException) done(emptyList(), "Couldn't open the photo. Try taking it again.")
                               else { if (e is UnsatisfiedLinkError || e is IllegalArgumentException) runCatching { interpreter?.close(); interpreter = null }
                                      done(emptyList(), "Photo recognition isn't working on this phone. Pick the food below.") } })
                }
            }
        }
    }

    private fun score(interp: Interpreter, bmp: Bitmap): FloatArray {
        val inT = interp.getInputTensor(0); val shape = inT.shape()
        val h = shape.getOrElse(1) { 192 }; val w = shape.getOrElse(2) { 192 }
        val scaled = Bitmap.createScaledBitmap(bmp, w, h, true)
        val px = IntArray(w * h); scaled.getPixels(px, 0, w, 0, 0, w, h)
        val isFloat = inT.dataType() == org.tensorflow.lite.DataType.FLOAT32
        val input = ByteBuffer.allocateDirect(w * h * 3 * (if (isFloat) 4 else 1)).order(ByteOrder.nativeOrder())
        for (c in px) {
            val r = (c shr 16) and 255; val g = (c shr 8) and 255; val b = c and 255
            if (isFloat) { input.putFloat(r / 255f); input.putFloat(g / 255f); input.putFloat(b / 255f) }
            else { input.put(r.toByte()); input.put(g.toByte()); input.put(b.toByte()) }
        }
        input.rewind()
        val outT = interp.getOutputTensor(0); val n = outT.shape().last()
        return if (outT.dataType() == org.tensorflow.lite.DataType.FLOAT32) {
            val out = Array(1) { FloatArray(n) }; interp.run(input, out); out[0]
        } else {
            val out = Array(1) { ByteArray(n) }; interp.run(input, out)
            val q = outT.quantizationParams(); val s = if (q.scale > 0f) q.scale else 1f / 255f
            FloatArray(n) { ((out[0][it].toInt() and 255) - q.zeroPoint) * s }
        }
    }

    /** Decodes a photo, upright, centre-cropped to a square of about 384 px. */
    private fun load(path: String): Bitmap? = runCatching {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }; BitmapFactory.decodeFile(path, o)
        if (o.outWidth <= 0) return null
        var sample = 1; while (min(o.outWidth, o.outHeight) / (sample * 2) >= 384) sample *= 2
        var bmp = BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null
        val rot = when (runCatching { ExifInterface(path).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1) }.getOrDefault(1)) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f; ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f; else -> 0f
        }
        val s = min(bmp.width, bmp.height)
        val m = Matrix().apply { if (rot != 0f) postRotate(rot) }
        bmp = Bitmap.createBitmap(bmp, (bmp.width - s) / 2, (bmp.height - s) / 2, s, s, m, true)
        bmp
    }.getOrNull()

    private fun friendly(t: Throwable): String = when (t) {
        is java.net.UnknownHostException -> "No internet connection. Try again when you're online."
        is java.net.SocketTimeoutException -> "The download took too long. Try again on Wi-Fi."
        is SecurityException -> "The download didn't check out, so I didn't use it. Try again."
        else -> "Couldn't download photo recognition. Try again later."
    }

}
