package com.raiyan.caltrack.engine

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Base64
import com.raiyan.caltrack.Flavor
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.Executors
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Partner sync with no account and no key in the app: both phones share a pairing code. From it each phone derives
 * an AES key and a random-looking channel name on the free public relay ntfy.sh. Each phone posts an encrypted
 * snapshot of its own person's last 30 days (and the shared plan and grocery list), and reads the partner's.
 * The relay only ever sees ciphertext; messages expire from it after about 12 hours, and each phone keeps
 * the last snapshot it received.
 */
object Sync {
    private const val RELAY = "https://ntfy.sh/"
    private const val PREFS = "caltrack_sync"
    private const val DAYS = 30
    private const val CHUNK = 3200
    private val io = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private val ALPHABET = "ABCDEFGHJKMNPQRSTUVWXYZ23456789"
    @Volatile var status: String = ""; private set
    private var appCtx: Context? = null
    private val publishLater = Runnable { appCtx?.let { publish(it) } }

    // ---------- pairing ----------
    private fun prefs(ctx: Context) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    fun code(ctx: Context): String? = prefs(ctx).getString("code", null)
    fun isPaired(ctx: Context) = code(ctx) != null
    fun newCode(): String { val r = SecureRandom(); return (0 until 16).map { ALPHABET[r.nextInt(ALPHABET.length)] }.chunked(4).joinToString("-") { it.joinToString("") } }
    fun normalize(raw: String): String? {
        val c = raw.uppercase().filter { it in ALPHABET }
        return if (c.length == 16) c.chunked(4).joinToString("-") else null
    }
    fun pair(ctx: Context, code: String) { prefs(ctx).edit().clear().putString("code", code).apply(); keyCache = null; start(ctx); schedule(ctx); syncNow(ctx) }
    fun unpair(ctx: Context) { prefs(ctx).edit().clear().apply(); keyCache = null; status = ""; (ctx.getSystemService(JobScheduler::class.java))?.cancel(JOB_ID) }
    fun lastReceived(ctx: Context): Long = prefs(ctx).getLong("partnerAt", 0L)
    fun lastSent(ctx: Context): Long = prefs(ctx).getLong("sentAt", 0L)

    private var keyCache: Pair<String, SecretKeySpec>? = null
    private fun key(code: String): SecretKeySpec {
        keyCache?.let { if (it.first == code) return it.second }
        val spec = PBEKeySpec(code.toCharArray(), "caltrack-sync-v1".toByteArray(), 60000, 256)
        val k = SecretKeySpec(SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded, "AES")
        keyCache = code to k; return k
    }
    private fun topic(code: String, person: String): String =
        "caltrack-" + MessageDigest.getInstance("SHA-256").digest("topic|$code".toByteArray()).joinToString("") { "%02x".format(it) }.take(24) + "-" + person

    // ---------- lifecycle ----------
    /** Call once from the activity: pushes changes about a minute after they happen. */
    fun start(ctx: Context) {
        if (appCtx != null) return
        appCtx = ctx.applicationContext
        Store.addListener { if (appCtx?.let { isPaired(it) } == true) { main.removeCallbacks(publishLater); main.postDelayed(publishLater, 45_000) } }
    }

    fun schedule(ctx: Context) {
        if (!isPaired(ctx)) return
        val js = ctx.getSystemService(JobScheduler::class.java) ?: return
        js.schedule(JobInfo.Builder(JOB_ID, ComponentName(ctx, SyncJob::class.java))
            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPeriodic(60 * 60 * 1000L).setPersisted(true).build())
    }

    /** Fetch the partner's snapshot, then send ours. [done] gets a short status line, on the main thread. */
    fun syncNow(ctx: Context, done: ((String) -> Unit)? = null) {
        val app = ctx.applicationContext
        if (!isPaired(app)) { done?.invoke("Not paired yet"); return }
        io.execute {
            val got = runCatching { fetch(app) }
            val sent = runCatching { publishBlocking(app) }
            val msg = when {
                got.isFailure && sent.isFailure -> "Couldn't reach the sync service. Check the internet connection."
                got.isFailure -> "Sent. Couldn't read your partner's data: ${got.exceptionOrNull()?.message ?: "error"}"
                else -> got.getOrNull() ?: "Synced"
            }
            status = msg
            main.post { done?.invoke(msg) }
        }
    }

    fun publish(ctx: Context) { val app = ctx.applicationContext; if (isPaired(app)) io.execute { runCatching { publishBlocking(app) } } }

    // ---------- snapshot ----------
    private fun hash(s: String) = MessageDigest.getInstance("SHA-256").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }.take(16)

    /** Must run on the main thread (reads the Store). */
    private fun snapshot(ctx: Context): JSONObject {
        val me = Flavor.ME
        val from = Dates.startMillis(Dates.today() - DAYS + 1)
        val p = prefs(ctx); val now = System.currentTimeMillis()
        val planJson = JSONArray().also { a -> Store.plan.forEach { a.put(it.toJson()) } }.toString()
        val grocJson = JSONArray().also { a -> Store.groceries.forEach { a.put(it.toJson()) } }.toString()
        val ed = p.edit()
        if (hash(planJson) != p.getString("planHash", "")) ed.putString("planHash", hash(planJson)).putLong("planTs", now)
        if (hash(grocJson) != p.getString("grocHash", "")) ed.putString("grocHash", hash(grocJson)).putLong("grocTs", now)
        ed.commit()
        fun <T> arr(list: List<T>, f: (T) -> JSONObject) = JSONArray().also { a -> list.forEach { a.put(f(it)) } }
        return JSONObject().put("v", 1).put("from", me).put("at", now).put("fromDay", Dates.today() - DAYS + 1)
            .put("person", Store.person(me).toJson())
            .put("log", arr(Store.log.filter { it.personId == me && it.timeMillis >= from }) { it.copy(photoPaths = emptyList()).toJson() })
            .put("water", arr(Store.water.filter { it.personId == me && it.timeMillis >= from }) { it.toJson() })
            .put("workouts", arr(Store.workouts.filter { it.personId == me && it.timeMillis >= from }) { it.toJson() })
            .put("weights", arr(Store.weights.filter { it.personId == me && it.timeMillis >= from }) { it.toJson() })
            .put("goals", arr(Store.goals.filter { it.id.startsWith("$me:") }) { it.toJson() })
            .put("expenses", arr(Store.expenses.filter { it.id.startsWith("$me:") && it.timeMillis >= from }) { it.toJson() })
            .put("planTs", p.getLong("planTs", 0L)).put("plan", JSONArray(planJson))
            .put("grocTs", p.getLong("grocTs", 0L)).put("groceries", JSONArray(grocJson))
            .put("budget", Store.settings.weeklyFoodBudget)
            // Cook-offs: only this phone's own dish and rating; the partner merges them into their copy.
            .put("cookOffs", arr(Store.cookOffs.filter { it.epochDay >= Dates.today() - DAYS + 1 &&
                (it.dishes.containsKey(me) || it.ratings.containsKey(me)) }) { it.toJsonFor(me) })
    }

    private fun publishBlocking(ctx: Context) {
        val code = code(ctx) ?: return
        val latch = java.util.concurrent.CountDownLatch(1)
        var snap: JSONObject? = null
        main.post { snap = runCatching { snapshot(ctx) }.getOrNull(); latch.countDown() }
        latch.await()
        val body = seal(code, (snap ?: return).toString())
        val id = (0 until 8).map { ALPHABET[SecureRandom().nextInt(ALPHABET.length)] }.joinToString("")
        val parts = body.chunked(CHUNK)
        val t = topic(code, Flavor.ME)
        parts.forEachIndexed { i, part -> post(t, "CT1|$id|$i|${parts.size}|$part") }
        prefs(ctx).edit().putLong("sentAt", System.currentTimeMillis()).apply()
    }

    private fun fetch(ctx: Context): String {
        val code = code(ctx) ?: return "Not paired yet"
        val raw = get(topic(code, Flavor.PARTNER) + "/json?poll=1&since=12h")
        val groups = LinkedHashMap<String, Array<String?>>(); val times = HashMap<String, Long>()
        raw.lineSequence().filter { it.isNotBlank() }.forEach { line ->
            val o = runCatching { JSONObject(line) }.getOrNull() ?: return@forEach
            if (o.optString("event") != "message") return@forEach
            val f = o.optString("message").split("|", limit = 5)
            if (f.size != 5 || f[0] != "CT1") return@forEach
            val n = f[3].toIntOrNull() ?: return@forEach; val i = f[2].toIntOrNull() ?: return@forEach
            if (n !in 1..40 || i !in 0 until n) return@forEach
            val g = groups.getOrPut(f[1]) { arrayOfNulls(n) }
            if (g.size == n) g[i] = f[4]
            times[f[1]] = maxOf(times[f[1]] ?: 0L, o.optLong("time"))
        }
        val best = groups.filter { it.value.all { p -> p != null } }.maxByOrNull { times[it.key] ?: 0L }
            ?: return if (lastReceived(ctx) > 0) "Up to date" else "Nothing from your partner yet"
        val json = JSONObject(open(code, best.value.joinToString("")))
        if (json.optString("from") != Flavor.PARTNER) throw IllegalStateException("that data isn't from your partner's app")
        val at = json.optLong("at")
        if (at <= lastReceived(ctx)) return "Up to date"
        val latch = java.util.concurrent.CountDownLatch(1)
        main.post { runCatching { apply(ctx, json) }; latch.countDown() }
        latch.await()
        prefs(ctx).edit().putLong("partnerAt", at).apply()
        return "Synced"
    }

    private fun apply(ctx: Context, o: JSONObject) {
        val pid = Flavor.PARTNER
        val fromDay = o.optLong("fromDay", Dates.today() - DAYS + 1)
        fun <T> list(key: String, f: (JSONObject) -> T?): List<T> { val a = o.optJSONArray(key) ?: return emptyList(); return (0 until a.length()).mapNotNull { a.optJSONObject(it)?.let { j -> runCatching { f(j) }.getOrNull() } } }
        Store.replacePartnerData(pid, fromDay,
            list("log") { LogEntry.fromJson(it) }.filter { it.personId == pid },
            list("water") { WaterEntry.fromJson(it) }.filter { it.personId == pid },
            list("workouts") { WorkoutEntry.fromJson(it) }.filter { it.personId == pid },
            list("weights") { WeightEntry.fromJson(it) }.filter { it.personId == pid },
            o.optJSONObject("person")?.let { pj -> runCatching { Person.fromJson(pj).also {
                // An older partner app doesn't send conditions: keep what we know rather than wiping them.
                val known = Store.people.firstOrNull { x -> x.id == pid }
                if (!pj.has("conditions")) it.conditions = known?.conditions ?: emptySet()
                if (!pj.has("fastEnabled") && known != null) { it.fastEnabled = known.fastEnabled; it.eatStartHour = known.eatStartHour; it.eatEndHour = known.eatEndHour }
                if (!pj.has("cheatDays") && known != null) it.cheatDays = known.cheatDays
            } }.getOrNull() }?.takeIf { it.id == pid },
            list("goals") { Goal.fromJson(it) }.filter { it.id.startsWith("$pid:") },
            list("expenses") { Expense.fromJson(it) }.filter { it.id.startsWith("$pid:") }, "$pid:")
        // Older partner apps don't send cook-offs: leave ours alone then.
        if (o.has("cookOffs")) Store.mergePartnerCookOffs(pid, fromDay, list("cookOffs") { CookOff.fromJson(it) }
            .map { c -> CookOff(c.epochDay, c.dishes.filterKeys { it == pid }.toMutableMap(), c.ratings.filterKeys { it == pid }.toMutableMap()) })
        val p = prefs(ctx); val ed = p.edit()
        val planTs = o.optLong("planTs")
        if (planTs > p.getLong("planTs", 0L)) {
            val slots = list("plan") { PlanSlot.fromJson(it) }
            Store.replacePlanAll(slots)
            ed.putLong("planTs", planTs).putString("planHash", hash(JSONArray().also { a -> Store.plan.forEach { a.put(it.toJson()) } }.toString()))
        }
        val grocTs = o.optLong("grocTs")
        if (grocTs > p.getLong("grocTs", 0L)) {
            Store.setGroceries(list("groceries") { GroceryItem.fromJson(it) })
            ed.putLong("grocTs", grocTs).putString("grocHash", hash(JSONArray().also { a -> Store.groceries.forEach { a.put(it.toJson()) } }.toString()))
            val b = o.optInt("budget", 0); if (b > 0) { Store.settings.weeklyFoodBudget = b; Store.updateSettings(Store.settings) }
        }
        ed.commit()
    }

    // ---------- crypto + transport ----------
    private fun seal(code: String, text: String): String {
        val bos = ByteArrayOutputStream(); GZIPOutputStream(bos).use { it.write(text.toByteArray(Charsets.UTF_8)) }
        val iv = ByteArray(12).also { SecureRandom().nextBytes(it) }
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key(code), GCMParameterSpec(128, iv)) }
        return Base64.encodeToString(iv + c.doFinal(bos.toByteArray()), Base64.NO_WRAP or Base64.URL_SAFE)
    }
    private fun open(code: String, b64: String): String {
        val all = Base64.decode(b64, Base64.NO_WRAP or Base64.URL_SAFE)
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, key(code), GCMParameterSpec(128, all.copyOfRange(0, 12))) }
        val plain = runCatching { c.doFinal(all, 12, all.size - 12) }.getOrElse { throw IllegalStateException("the pairing codes don't match") }
        return GZIPInputStream(ByteArrayInputStream(plain)).use { it.readBytes().toString(Charsets.UTF_8) }
    }
    private fun post(topic: String, body: String) {
        val c = (URL(RELAY + topic).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"; doOutput = true; connectTimeout = 15000; readTimeout = 20000
            setRequestProperty("Content-Type", "text/plain"); setRequestProperty("User-Agent", "CalTrack/1.1 (Android)")
        }
        try { c.outputStream.use { it.write(body.toByteArray()) }; if (c.responseCode !in 200..299) throw IllegalStateException("relay said ${c.responseCode}") } finally { c.disconnect() }
    }
    private fun get(path: String): String {
        val c = (URL(RELAY + path).openConnection() as HttpURLConnection).apply { connectTimeout = 15000; readTimeout = 20000; setRequestProperty("User-Agent", "CalTrack/1.1 (Android)") }
        try { if (c.responseCode !in 200..299) throw IllegalStateException("relay said ${c.responseCode}"); return c.inputStream.bufferedReader().use { it.readText() } } finally { c.disconnect() }
    }

    const val JOB_ID = 7101
}

/** Hourly background sync while paired. */
class SyncJob : JobService() {
    override fun onStartJob(params: JobParameters): Boolean {
        Store.init(applicationContext)
        Sync.syncNow(applicationContext) { jobFinished(params, false) }
        return true
    }
    override fun onStopJob(params: JobParameters) = true
}
