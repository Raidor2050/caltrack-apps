package com.raiyan.caltrack

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import java.io.File

/**
 * Lightweight main-thread watchdog: a low-priority thread pings the main looper every second; if a ping waits more
 * than 2 s, the main thread's stack is written once to filesDir/last_anr.txt (shown next start with "Share report").
 * Nothing is sent anywhere.
 */
object AnrWatchdog {
    private const val LIMIT_MS = 2_000L
    @Volatile private var pong = 0L
    @Volatile private var started = false

    fun file(ctx: Context) = File(ctx.filesDir, "last_anr.txt")

    fun start(ctx: Context) {
        if (started) return
        started = true
        val app = ctx.applicationContext ?: ctx
        val looper = Looper.getMainLooper()
        val main = Handler(looper)
        val t = Thread({
            var written = false
            var ping = 0L
            val bump = Runnable { pong = SystemClock.uptimeMillis() }
            pong = SystemClock.uptimeMillis()
            while (true) {
                try {
                    val sent = SystemClock.uptimeMillis()
                    main.post(bump)
                    Thread.sleep(1_000L)
                    ping = sent
                    var waited = 0L
                    var last = SystemClock.uptimeMillis()
                    var start = if (last - sent > 2_000L) last else sent   // this thread was frozen too (cached app): restart
                    while (pong < ping) {
                        Thread.sleep(250L)
                        val now = SystemClock.uptimeMillis()
                        if (now - last > 1_000L) start = now                 // frozen with the process, not blocked
                        last = now
                        waited = now - start
                        if (waited > LIMIT_MS && !written && !android.os.Debug.isDebuggerConnected()) {
                            written = true
                            val stack = looper.thread.stackTrace.joinToString("\n") { "  at $it" }
                            Log.w("CalTrack", "main thread blocked ${waited} ms\n$stack")
                            runCatching {
                                file(app).writeText("CalTrack ${app.packageName} ${android.os.Build.MODEL} Android ${android.os.Build.VERSION.RELEASE}\n" +
                                    "${java.util.Date()}\nMain thread blocked for more than ${waited} ms:\n$stack".take(12000))
                            }
                        }
                        if (waited > 60_000L) break
                    }
                } catch (_: InterruptedException) { return@Thread } catch (_: Throwable) {}
            }
        }, "caltrack-watchdog")
        t.isDaemon = true
        t.priority = Thread.MIN_PRIORITY
        t.start()
    }
}
