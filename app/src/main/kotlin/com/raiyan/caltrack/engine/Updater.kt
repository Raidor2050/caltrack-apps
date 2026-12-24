package com.raiyan.caltrack.engine

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import com.raiyan.caltrack.BuildSecrets
import com.raiyan.caltrack.Flavor
import org.json.JSONObject
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.Executors
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * In-app updates. The update address serves `version.json`. Since 1.3 the apps only read its "v2" part:
 * {"v2": {"raiyan": {"versionCode": 6, "versionName": "1.3.1", "file": "CalTrack-Raiyan-1.3.1.ctu",
 *                    "sha256": "<of the .ctu>", "apkSha256": "<of the APK inside>", "size": 123, "notes": "…"}, "afra": {…}}}
 * (The top-level "raiyan"/"afra" entries are for 1.2.x apps.)
 * The public files are encrypted (see [Crypt]); the app downloads, checks, unlocks, checks the APK is ours
 * (same package, newer, same signing certificate), then hands it to Android's installer, which asks the person to confirm.
 */
object Updater {
    /** Tried in order until one serves version.json: the apps-only download site, then the full showcase site. */
    val DEFAULT_BASES = listOf("https://raidor2050.github.io/caltrack-apps/", "https://raidor2050.github.io/caltrack/")
    private const val PREFS = "caltrack_update"
    private val io = Executors.newSingleThreadExecutor()
    private val main by lazy { Handler(Looper.getMainLooper()) }

    data class Release(val versionCode: Int, val versionName: String, val apkUrl: String, val sha256: String?, val notes: String,
                       val apkSha256: String? = null, val size: Long = 0L)

    /** Encrypted update files: "CTU1" + 12-byte IV + AES-256-GCM(ciphertext+tag), AAD "caltrack-update-v1|<package>". */
    object Crypt {
        val MAGIC = byteArrayOf('C'.code.toByte(), 'T'.code.toByte(), 'U'.code.toByte(), '1'.code.toByte())
        fun keyBytes(b64: String): ByteArray = java.util.Base64.getDecoder().decode(b64.trim())
        fun aad(pkg: String) = "caltrack-update-v1|$pkg".toByteArray(Charsets.UTF_8)
        /** Streams [inp] (whole .ctu) to [out] as the plain APK. Throws SecurityException if it can't be unlocked. */
        fun decrypt(key: ByteArray, pkg: String, inp: InputStream, out: OutputStream) {
            val head = ByteArray(16)
            var got = 0
            while (got < 16) { val n = inp.read(head, got, 16 - got); if (n <= 0) break; got += n }
            if (got < 16 || !head.copyOfRange(0, 4).contentEquals(MAGIC)) throw SecurityException("not a CalTrack update file")
            val c = Cipher.getInstance("AES/GCM/NoPadding")
            c.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, head.copyOfRange(4, 16)))
            c.updateAAD(aad(pkg))
            val buf = ByteArray(64 * 1024)
            try {
                while (true) { val n = inp.read(buf); if (n <= 0) break; c.update(buf, 0, n)?.let { out.write(it) } }
                out.write(c.doFinal())
            } catch (e: javax.crypto.AEADBadTagException) { throw SecurityException("this update couldn't be unlocked") }
        }
        fun encrypt(key: ByteArray, pkg: String, plain: ByteArray, iv: ByteArray): ByteArray {
            val c = Cipher.getInstance("AES/GCM/NoPadding")
            c.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv)); c.updateAAD(aad(pkg))
            return MAGIC + iv + c.doFinal(plain)
        }
    }

    fun customBase(ctx: Context): String? = ctx.getSharedPreferences(PREFS, 0).getString("base", null)?.takeIf { it.isNotBlank() }?.let { if (it.endsWith("/")) it else "$it/" }
    fun base(ctx: Context): String = customBase(ctx) ?: DEFAULT_BASES.first()
    private fun bases(ctx: Context): List<String> = customBase(ctx)?.let { listOf(it) } ?: DEFAULT_BASES
    fun setBase(ctx: Context, url: String) { ctx.getSharedPreferences(PREFS, 0).edit().putString("base", url.trim()).apply() }
    fun installedCode(ctx: Context): Long = runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).longVersionCode }.getOrDefault(0L)
    fun installedName(ctx: Context): String = runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: "" }.getOrDefault("")
    fun lastCheck(ctx: Context): Long = ctx.getSharedPreferences(PREFS, 0).getLong("checked", 0L)

    /** Parses the v2 entry for [me] from a version.json text; null when there is none. */
    fun parseV2(text: String, me: String, base: String): Release? {
        val j = JSONObject(text).optJSONObject("v2")?.optJSONObject(me) ?: return null
        val file = j.getString("file").let { if (it.startsWith("https://")) it else base + it }
        return Release(j.getInt("versionCode"), j.optString("versionName"), file, j.optString("sha256").ifBlank { null },
            j.optString("notes"), j.optString("apkSha256").ifBlank { null }, j.optLong("size"))
    }

    /** Looks for a newer version. Callback (main thread): the release if newer, null if up to date, or an error message. */
    fun check(ctx: Context, done: (Release?, String?) -> Unit) {
        val app = ctx.applicationContext
        io.execute {
            val r = runCatching {
                var rel: Release? = null; var found = false; var lastErr: Exception? = null
                for (b in bases(app)) {
                    if (!b.startsWith("https://")) continue
                    try { rel = parseV2(httpText(b + "version.json"), Flavor.ME, b); found = true; break } catch (e: Exception) { lastErr = e }
                }
                if (!found) throw (lastErr ?: IllegalStateException("no update address set"))
                rel
            }
            app.getSharedPreferences(PREFS, 0).edit().putLong("checked", System.currentTimeMillis()).apply()
            main.post {
                r.fold({ rel -> done(if (rel != null && rel.versionCode > installedCode(app)) rel else null, null) },
                    { e -> done(null, "Couldn't check for updates: " + (e.message ?: "no connection")) })
            }
        }
    }

    private fun sha(f: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        f.inputStream().use { val b = ByteArray(64 * 1024); while (true) { val n = it.read(b); if (n <= 0) break; md.update(b, 0, n) } }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    @Suppress("DEPRECATION")
    private fun certs(pi: PackageInfo?): Set<String> {
        if (pi == null) return emptySet()
        val sigs = if (android.os.Build.VERSION.SDK_INT >= 28) pi.signingInfo?.let { if (it.hasMultipleSigners()) it.apkContentsSigners else it.signingCertificateHistory } else pi.signatures
        return sigs.orEmpty().map { s -> MessageDigest.getInstance("SHA-256").digest(s.toByteArray()).joinToString("") { "%02x".format(it) } }.toSet()
    }

    @Suppress("DEPRECATION")
    private fun verifyApk(app: Context, apk: File, rel: Release) {
        val flags = if (android.os.Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES
        val pm = app.packageManager
        val info = pm.getPackageArchiveInfo(apk.path, flags) ?: throw SecurityException("the update file isn't a valid app")
        if (info.packageName != app.packageName) throw SecurityException("the update is for a different app")
        if (info.longVersionCode <= installedCode(app)) throw SecurityException("the update isn't newer than this app")
        val mine = certs(pm.getPackageInfo(app.packageName, flags))
        val theirs = certs(info)
        if (mine.isEmpty() || theirs.isEmpty() || !theirs.any { it in mine }) throw SecurityException("the update isn't signed by CalTrack")
    }

    /** Downloads the encrypted release, unlocks and checks it, then opens Android's install prompt. Callbacks on the main thread. */
    fun install(ctx: Context, rel: Release, progress: (Float) -> Unit, failed: (String) -> Unit) {
        val app = ctx.applicationContext
        io.execute {
            val enc = File(app.cacheDir, "update.ctu"); val apk = File(app.cacheDir, "update.apk")
            try {
                val c = (URL(rel.apkUrl).openConnection() as HttpURLConnection).apply { connectTimeout = 20000; readTimeout = 60000; instanceFollowRedirects = true }
                if (c.responseCode !in 200..299) throw IllegalStateException("download failed (${c.responseCode})")
                val total = (if (c.contentLength > 0) c.contentLength.toLong() else rel.size).coerceAtLeast(1L)
                if (app.cacheDir.usableSpace < total * 3) throw IllegalStateException("not enough free space for the update")
                c.inputStream.use { inp -> enc.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024); var n: Int; var done = 0L; var last = 0L
                    while (inp.read(buf).also { n = it } > 0) {
                        out.write(buf, 0, n); done += n
                        if (done - last > 128 * 1024) { last = done; val p = 0.9f * done / total; main.post { progress(p.coerceIn(0f, 0.9f)) } }
                    }
                } }
                c.disconnect()
                if (rel.sha256 == null || !rel.sha256.equals(sha(enc), ignoreCase = true)) throw IllegalStateException("the download was damaged, try again")
                enc.inputStream().buffered().use { inp -> apk.outputStream().buffered().use { out -> Crypt.decrypt(Crypt.keyBytes(BuildSecrets.UPDATE_KEY), app.packageName, inp, out) } }
                enc.delete()
                if (rel.apkSha256 != null && !rel.apkSha256.equals(sha(apk), ignoreCase = true)) throw SecurityException("the unlocked update doesn't match")
                verifyApk(app, apk, rel)
                val pi = app.packageManager.packageInstaller
                val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply { setAppPackageName(app.packageName) }
                val id = pi.createSession(params)
                pi.openSession(id).use { s ->
                    s.openWrite("caltrack", 0, apk.length()).use { out -> apk.inputStream().use { it.copyTo(out) }; s.fsync(out) }
                    val intent = Intent(app, UpdateReceiver::class.java).setAction("com.raiyan.caltrack.UPDATE_STATUS")
                    val flags = PendingIntent.FLAG_UPDATE_CURRENT or (if (android.os.Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
                    s.commit(PendingIntent.getBroadcast(app, 77, intent, flags).intentSender)
                }
                main.post { progress(1f) }
            } catch (e: SecurityException) {
                android.util.Log.w("CalTrack", "update refused: ${e.message}")
                main.post { failed("This update couldn't be checked, so it wasn't installed (${e.message}).") }
            } catch (e: Throwable) {
                main.post { failed(e.message ?: "update failed") }
            } finally { runCatching { enc.delete(); apk.delete() } }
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


/** Background update check a few times a day: posts one notification per new version (tap opens App updates). */
object UpdateNotifier {
    const val JOB_ID = 7110
    const val OPEN_UPDATES = "updates"
    private const val CH = "updates"
    private const val PREFS = "caltrack_update"

    fun schedule(ctx: Context) {
        try {
            val js = ctx.getSystemService(android.app.job.JobScheduler::class.java) ?: return
            if (js.allPendingJobs.any { it.id == JOB_ID }) return
            js.schedule(android.app.job.JobInfo.Builder(JOB_ID, android.content.ComponentName(ctx, UpdateJob::class.java))
                .setRequiredNetworkType(android.app.job.JobInfo.NETWORK_TYPE_ANY)
                .setPeriodic(6 * 3600_000L).setPersisted(true).build())
        } catch (_: Throwable) {}
    }

    /** Called with a newer release: notifies once per version. */
    fun announce(ctx: Context, rel: Updater.Release) {
        try {
            val sp = ctx.getSharedPreferences(PREFS, 0)
            if (sp.getInt("announced", 0) >= rel.versionCode) return
            if (!Reminders.canPost(ctx)) return
            val nm = ctx.getSystemService(android.app.NotificationManager::class.java) ?: return
            if (nm.getNotificationChannel(CH) == null)
                nm.createNotificationChannel(android.app.NotificationChannel(CH, "App updates", android.app.NotificationManager.IMPORTANCE_DEFAULT)
                    .apply { description = "When a new CalTrack version is ready" })
            val launch = (ctx.packageManager.getLaunchIntentForPackage(ctx.packageName) ?: return)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP).putExtra(Reminders.EXTRA_OPEN, OPEN_UPDATES)
            val pi = PendingIntent.getActivity(ctx, 7110, launch, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            val text = (if (rel.notes.isNotBlank()) rel.notes + " " else "") + "Tap to update."
            val n = android.app.Notification.Builder(ctx, CH).setSmallIcon(com.raiyan.caltrack.R.drawable.ic_notify)
                .setContentTitle("CalTrack ${rel.versionName} is ready ⬆️").setContentText(text)
                .setStyle(android.app.Notification.BigTextStyle().bigText(text)).setContentIntent(pi).setAutoCancel(true)
                .setColor(0xFF2BB3A3.toInt()).build()
            nm.notify(7110, n)
            sp.edit().putInt("announced", rel.versionCode).apply()
        } catch (_: Throwable) {}
    }
}

class UpdateJob : android.app.job.JobService() {
    override fun onStartJob(params: android.app.job.JobParameters): Boolean {
        return try {
            Updater.check(applicationContext) { rel, _ ->
                runCatching { if (rel != null) UpdateNotifier.announce(applicationContext, rel) }
                jobFinished(params, false)
            }
            true
        } catch (_: Throwable) { false }
    }
    override fun onStopJob(params: android.app.job.JobParameters) = true
}
