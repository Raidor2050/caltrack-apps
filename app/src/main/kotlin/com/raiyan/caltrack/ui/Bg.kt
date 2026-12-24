package com.raiyan.caltrack.ui

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.util.Log
import android.util.LruCache
import android.view.View
import java.util.concurrent.Executors

/**
 * One background thread for UI work that must not block the main thread (plan generation, search ranking,
 * photo decoding, ...). [run] computes off the main thread and delivers on it; the result is dropped if [owner]
 * left the window meanwhile. Work must only read snapshots (copies) of Store data, never the live lists.
 */
object Bg {
    private val exec = Executors.newSingleThreadExecutor { r ->
        Thread({ runCatching { Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND) }; r.run() }, "caltrack-bg").apply { isDaemon = true }
    }
    private val io = Executors.newFixedThreadPool(2) { r ->
        Thread({ runCatching { Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND) }; r.run() }, "caltrack-img").apply { isDaemon = true }
    }
    val main = Handler(Looper.getMainLooper())

    fun <T> run(owner: View?, work: () -> T, done: (T) -> Unit) = submit(exec, owner, work, done)

    /** Same as [run] on the image threads (so a slow decode never delays a search or a plan). */
    fun <T> image(owner: View?, work: () -> T, done: (T) -> Unit) = submit(io, owner, work, done)

    private fun <T> submit(ex: java.util.concurrent.Executor, owner: View?, work: () -> T, done: (T) -> Unit) {
        ex.execute {
            val r = runCatching(work)
            main.post {
                if (owner != null && !owner.isAttachedToWindow) return@post
                r.onSuccess { v -> runCatching { done(v) }.onFailure { Log.w("CalTrack", "bg result", it) } }
                    .onFailure { Log.w("CalTrack", "bg work", it) }
            }
        }
    }

    /** Fire-and-forget on the background thread. */
    fun execute(work: () -> Unit) = exec.execute { runCatching(work).onFailure { Log.w("CalTrack", "bg", it) } }

    // ---------- thumbnails ----------
    private val thumbs = object : LruCache<String, Bitmap>(8 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }

    /** Sets a cached, downsampled thumbnail of [path] on [iv], decoding off the main thread the first time. */
    fun thumbInto(iv: android.widget.ImageView, path: String, maxPx: Int) {
        val key = "$path@$maxPx"
        thumbs.get(key)?.let { iv.setImageBitmap(it); return }
        iv.tag = key
        image(null, { com.raiyan.caltrack.PhotoProvider.thumb(path, maxPx) }) { b ->
            if (b != null) thumbs.put(key, b)
            if (iv.tag == key) iv.setImageBitmap(b)
        }
    }
}
