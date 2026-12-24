package com.raiyan.caltrack.engine

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Handler
import android.os.Looper
import com.raiyan.caltrack.Flavor
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.Executors

/**
 * In-app updates. The update address serves `version.json`:
 * {"raiyan": {"versionCode": 3, "versionName": "1.2", "apk": "CalTrack-Raiyan.apk", "sha256": "…", "notes": "…"}, "afra": {…}}
 * A newer build is downloaded, its checksum checked, and handed to Android's package installer, which asks the
 * person to confirm. Android only accepts it if it is signed with the same key as the installed app.
 */
object Updater {
    /** Tried in order until one serves version.json: the apps-only download site, then the full showcase site. */
    val DEFAULT_BASES = listOf("https://raidor2050.github.io/caltrack-apps/", "https://raidor2050.github.io/caltrack/")
    private const val PREFS = "caltrack_update"
    private val io = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())

    data class Release(val versionCode: Int, val versionName: String, val apkUrl: String, val sha256: String?, val notes: String)

    fun customBase(ctx: Context): String? = ctx.getSharedPreferences(PREFS, 0).getString("base", null)?.takeIf { it.isNotBlank() }?.let { if (it.endsWith("/")) it else "$it/" }
    fun base(ctx: Context): String = customBase(ctx) ?: DEFAULT_BASES.first()
    private fun bases(ctx: Context): List<String> = customBase(ctx)?.let { listOf(it) } ?: DEFAULT_BASES
    fun setBase(ctx: Context, url: String) { ctx.getSharedPreferences(PREFS, 0).edit().putString("base", url.trim()).apply() }
    fun installedCode(ctx: Context): Long = runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).longVersionCode }.getOrDefault(0L)
    fun installedName(ctx: Context): String = runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: "" }.getOrDefault("")
    fun lastCheck(ctx: Context): Long = ctx.getSharedPreferences(PREFS, 0).getLong("checked", 0L)

    /** Looks for a newer version. Callback (main thread): the release if newer, null if up to date, or an error message. */
    fun check(ctx: Context, done: (Release?, String?) -> Unit) {
        val app = ctx.applicationContext
        io.execute {
            val r = runCatching {
                var base = ""; var o: JSONObject? = null; var lastErr: Exception? = null
                for (b in bases(app)) {
                    if (!b.startsWith("https://")) continue
                    try { o = JSONObject(httpText(b + "version.json")).getJSONObject(Flavor.ME); base = b; break } catch (e: Exception) { lastErr = e }
                }
                val j = o ?: throw (lastErr ?: IllegalStateException("no update address set"))
                val apk = j.getString("apk").let { if (it.startsWith("https://")) it else base + it }
                Release(j.getInt("versionCode"), j.optString("versionName"), apk, j.optString("sha256").ifBlank { null }, j.optString("notes"))
            }
            app.getSharedPreferences(PREFS, 0).edit().putLong("checked", System.currentTimeMillis()).apply()
            main.post {
                r.fold({ rel -> done(if (rel.versionCode > installedCode(app)) rel else null, null) },
                    { e -> done(null, "Couldn't check for updates: " + (e.message ?: "no connection")) })
            }
        }
    }

    /** Downloads the release and opens Android's install prompt. Progress 0..1 and errors come on the main thread. */
    fun install(ctx: Context, rel: Release, progress: (Float) -> Unit, failed: (String) -> Unit) {
        val app = ctx.applicationContext
        io.execute {
            try {
                val f = File(app.cacheDir, "update.apk")
                val c = (URL(rel.apkUrl).openConnection() as HttpURLConnection).apply { connectTimeout = 20000; readTimeout = 60000; instanceFollowRedirects = true }
                if (c.responseCode !in 200..299) throw IllegalStateException("download failed (${c.responseCode})")
                val total = c.contentLength.toLong().coerceAtLeast(1L)
                val md = MessageDigest.getInstance("SHA-256")
                c.inputStream.use { inp -> f.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024); var n: Int; var done = 0L; var last = 0L
                    while (inp.read(buf).also { n = it } > 0) {
                        out.write(buf, 0, n); md.update(buf, 0, n); done += n
                        if (done - last > 128 * 1024) { last = done; val p = done.toFloat() / total; main.post { progress(p.coerceIn(0f, 1f)) } }
                    }
                } }
                c.disconnect()
                val sum = md.digest().joinToString("") { "%02x".format(it) }
                if (rel.sha256 != null && !rel.sha256.equals(sum, ignoreCase = true)) throw IllegalStateException("the download was damaged, try again")
                val pi = app.packageManager.packageInstaller
                val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply { setAppPackageName(app.packageName) }
                val id = pi.createSession(params)
                pi.openSession(id).use { s ->
                    s.openWrite("caltrack", 0, f.length()).use { out -> f.inputStream().use { it.copyTo(out) }; s.fsync(out) }
                    val intent = Intent(app, UpdateReceiver::class.java).setAction("com.raiyan.caltrack.UPDATE_STATUS")
                    val flags = PendingIntent.FLAG_UPDATE_CURRENT or (if (android.os.Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
                    s.commit(PendingIntent.getBroadcast(app, 77, intent, flags).intentSender)
                }
                main.post { progress(1f) }
            } catch (e: Exception) {
                main.post { failed(e.message ?: "update failed") }
            }
        }
    }

    private fun httpText(url: String): String {
        val c = (URL(url).openConnection() as HttpURLConnection).apply { connectTimeout = 15000; readTimeout = 20000; setRequestProperty("Cache-Control", "no-cache") }
        try { if (c.responseCode !in 200..299) throw IllegalStateException("server said ${c.responseCode}"); return c.inputStream.bufferedReader().use { it.readText() } } finally { c.disconnect() }
    }
}

/** Receives the installer's status; shows Android's confirm screen when it asks for the person's OK. */
class UpdateReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                @Suppress("DEPRECATION") val confirm = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT) ?: return
                ctx.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
            PackageInstaller.STATUS_SUCCESS -> {}
            else -> android.widget.Toast.makeText(ctx, "Update didn't install: " + (intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: "unknown reason") +
                ". If you installed CalTrack from an older test build, uninstall it once and install the new APK.", android.widget.Toast.LENGTH_LONG).show()
        }
    }
}
