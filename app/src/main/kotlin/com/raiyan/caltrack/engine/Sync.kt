package com.raiyan.caltrack.engine

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.content.SharedPreferences
import android.net.ConnectivityManager
import android.os.Handler
import android.os.Looper
import com.raiyan.caltrack.BuildSecrets
import com.raiyan.caltrack.Flavor
import com.raiyan.caltrack.data.RecipeDb
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Partner sync with no account and no setup. Both apps are built with the same secret (BuildSecrets.SYNC_KEY), so
 * they meet on their own channel on the free public relay ntfy.sh the first time they start. There is nothing to set up
 * and nothing to pair.
 *
 * From the secret each phone derives an AES-GCM key and random-looking topic names. Each phone posts an encrypted,
 * gzipped snapshot of its own person's last 30 days (plus the shared plan and grocery list) and reads the partner's.
 * Nudges travel separately on a "-n" topic, right away. The relay only sees ciphertext; it drops messages after
 * about 12 hours, and each phone keeps what it last received.
 *
 * Nothing here throws: every path ends in a short [status] line. Network and crypto run on background threads; the
 * Store is only touched on the main thread, which never waits on anything.
 */
object Sync {
    private const val RELAY = "https://ntfy.sh/"
    private const val PREFS = "caltrack_sync"
    const val DAYS = 30
    const val JOB_ID = 7101
    const val NUDGE_JOB_ID = 7102
    const val RETRY_JOB_ID = 7103
    const val SNAPSHOT_VERSION = 2
    private const val HOUR = 60 * 60 * 1000L
    private const val STALE_MS = 120_000L
    private const val REFRESH_MS = 6 * HOUR
    private const val UA = "CalTrack/1.3 (Android)"

    private val io by lazy { Executors.newSingleThreadExecutor { r -> Thread(r, "caltrack-sync").apply { isDaemon = true } } }
    private val nio by lazy { Executors.newSingleThreadExecutor { r -> Thread(r, "caltrack-nudge").apply { isDaemon = true } } }
    private val main by lazy { Handler(Looper.getMainLooper()) }
    @Volatile var status: String = ""; private set
    @Volatile private var appCtx: Context? = null
    @Volatile private var lastAttempt = 0L
    @Volatile private var lastNudgePoll = 0L
    private val busy = AtomicBoolean(false)
    private val publishLater = Runnable { appCtx?.let { publish(it) } }
    private val storeListener: () -> Unit = {
        try { if (appCtx != null) { main.removeCallbacks(publishLater); main.postDelayed(publishLater, 45_000) } } catch (_: Throwable) {}
    }

    // ---------- mode ----------
    private fun prefs(ctx: Context): SharedPreferences = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    @Volatile private var migrated = false
    /** Prefs, after the one-time move of 1.2.x code pairings to the automatic channel. */
    private fun sp(ctx: Context): SharedPreferences {
        val p = prefs(ctx)
        if (!migrated) {
            try {
                if (!p.getBoolean("autoV2", false)) p.edit().remove("code").remove("partnerAt").remove("lastGroup")
                    .remove("nudgeSince").remove("sentHash").putBoolean("autoV2", true).commit()
            } catch (_: Throwable) {}
            try {
                // Private codes are gone: a phone that still has one goes back to the automatic channel.
                if (p.contains("pcode")) p.edit().remove("pcode").remove("partnerAt").remove("lastGroup").remove("nudgeSince")
                    .remove("sentHash").remove("sentAt").commit()
            } catch (_: Throwable) {}
            migrated = true
        }
        return p
    }

    /** True whenever there's a channel to sync on (the shared build key). */
    fun isPaired(ctx: Context): Boolean = BuildSecrets.SYNC_KEY.isNotBlank()
    fun lastReceived(ctx: Context): Long = try { sp(ctx).getLong("partnerAt", 0L) } catch (_: Throwable) { 0L }
    fun lastSent(ctx: Context): Long = try { sp(ctx).getLong("sentAt", 0L) } catch (_: Throwable) { 0L }
    /** [lastReceived] without a Context (0 before [start]). */
    fun lastReceivedAt(): Long = appCtx?.let { lastReceived(it) } ?: 0L

    private var keyCache: Codec.Keys? = null
    /** Background threads only. */
    @Synchronized private fun keys(@Suppress("UNUSED_PARAMETER") ctx: Context): Codec.Keys? {
        keyCache?.let { return it }
        val secret = BuildSecrets.SYNC_KEY.takeIf { it.isNotBlank() } ?: return null
        return Codec.deriveAuto(secret).also { keyCache = it }
    }

    // ---------- connection state (for the "Connected to …" card) ----------
    /** When the last sync attempt finished, and whether it reached the relay. */
    @Volatile var lastFinishedAt = 0L; private set
    @Volatile var lastOk = true; private set
    private val retryDelaysMin = longArrayOf(1, 2, 5, 15)
    @Volatile private var failures = 0
    private val retry = Runnable { appCtx?.let { lastAttempt = 0L; syncNow(it) } }

    /** "connected" | "waiting" | "offline", for the connection card. */
    fun connection(ctx: Context): String = when {
        !lastOk -> "offline"
        lastReceived(ctx) > 0L -> "connected"
        else -> "waiting"
    }

    /** After a failed sync: try again in 1, 2, 5, then every 15 minutes while the app is open, and once the network is back. */
    private fun onFinished(app: Context, ok: Boolean) {
        lastFinishedAt = System.currentTimeMillis(); lastOk = ok
        try {
            main.removeCallbacks(retry)
            if (ok) { failures = 0; return }
            val d = retryDelaysMin[failures.coerceAtMost(retryDelaysMin.size - 1)]
            failures++
            main.postDelayed(retry, d * 60_000L)
            scheduleOnNetwork(app)
        } catch (_: Throwable) {}
    }

    /** A one-shot job that runs a sync as soon as any network is available. */
    private fun scheduleOnNetwork(ctx: Context) {
        try {
            val js = ctx.getSystemService(JobScheduler::class.java) ?: return
            if (js.allPendingJobs.any { it.id == RETRY_JOB_ID }) return
            js.schedule(JobInfo.Builder(RETRY_JOB_ID, ComponentName(ctx, SyncJob::class.java))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setMinimumLatency(30_000L).setOverrideDeadline(6 * HOUR).build())
        } catch (_: Throwable) {}
    }

    // ---------- lifecycle ----------
    /** Call from the activity's onCreate. Sets everything up (jobs, reminders) and syncs. Idempotent, never throws. */
    fun start(ctx: Context) {
        try {
            val app = ctx.applicationContext ?: ctx
            if (appCtx == null) { appCtx = app; sp(app); Store.addListener(storeListener) }
            schedule(app)
            try { Reminders.reschedule(app) } catch (_: Throwable) {}
            if (System.currentTimeMillis() - lastAttempt > STALE_MS) syncNow(app)
        } catch (_: Throwable) {}
    }

    /** Call from onResume: picks up nudges right away, and syncs if it's been a couple of minutes. */
    fun onResume(ctx: Context) {
        try {
            val app = ctx.applicationContext ?: ctx
            if (appCtx == null) { start(app); return }
            if (System.currentTimeMillis() - lastAttempt > STALE_MS) syncNow(app) else pollNudges(app)
        } catch (_: Throwable) {}
    }

    /** Hourly full sync and a light 15-minute nudge check. Safe to call often. */
    fun schedule(ctx: Context) {
        try {
            val js = ctx.getSystemService(JobScheduler::class.java) ?: return
            val pending = try { js.allPendingJobs } catch (_: Throwable) { emptyList<JobInfo>() }
            fun has(id: Int, every: Long) = pending.any { it.id == id && it.intervalMillis == every }
            if (!has(JOB_ID, HOUR)) try {
                js.schedule(JobInfo.Builder(JOB_ID, ComponentName(ctx, SyncJob::class.java))
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPeriodic(HOUR).setPersisted(true).build())
            } catch (_: Throwable) {}
            val q = 15 * 60_000L
            if (!has(NUDGE_JOB_ID, q)) try {
                js.schedule(JobInfo.Builder(NUDGE_JOB_ID, ComponentName(ctx, NudgeJob::class.java))
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPeriodic(q, 5 * 60_000L).setPersisted(true).build())
            } catch (_: Throwable) {}
        } catch (_: Throwable) {}
    }

    /** Nudges, then the partner's snapshot, then ours. [done] gets a short status line on the main thread. Never throws. */
    fun syncNow(ctx: Context, done: ((String) -> Unit)? = null) {
        val app = ctx.applicationContext ?: ctx
        fun reply(msg: String) { if (done != null) postMain { done(msg) } }
        try {
            if (!isPaired(app)) { reply("Sync isn't set up in this build"); return }
            val now = System.currentTimeMillis()
            if (done == null && now - lastAttempt < 30_000) return
            lastAttempt = now
            if (!busy.compareAndSet(false, true)) { if (done != null) io.execute { reply(status.ifEmpty { "Synced" }) }; return }
            io.execute {
                var msg = "Couldn't sync just now. I'll try again soon."
                var ok = false
                try { val r = runSync(app); msg = r.first; ok = r.second } catch (_: Throwable) {} finally { busy.set(false) }
                status = msg
                postMain { onFinished(app, ok) }
                reply(msg)
            }
        } catch (_: Throwable) { busy.set(false); reply("Couldn't sync just now. I'll try again soon.") }
    }

    /** Pushes our snapshot (skipped when nothing changed). */
    fun publish(ctx: Context) {
        try {
            val app = ctx.applicationContext ?: ctx
            if (isPaired(app)) io.execute { try { keys(app)?.let { if (online(app)) publishBlocking(app, it) } } catch (_: Throwable) {} }
        } catch (_: Throwable) {}
    }

    /** Fetches only new nudges (and resends ones that didn't go out). [done] runs on the main thread. Never throws. */
    fun pollNudges(ctx: Context, done: (() -> Unit)? = null) {
        val app = ctx.applicationContext ?: ctx
        try {
            val now = System.currentTimeMillis()
            if (done == null && now - lastNudgePoll < 15_000) return
            lastNudgePoll = now
            nio.execute {
                try {
                    val k = keys(app)
                    if (k != null && online(app)) { resendPending(app, k); fetchNudges(app, k) }
                } catch (_: Throwable) {}
                if (done != null) postMain(done)
            }
        } catch (_: Throwable) { if (done != null) postMain(done) }
    }

    /** Sends one nudge right away on its own small message. [done] runs on the main thread. */
    internal fun sendNudge(ctx: Context, n: Nudge, done: (Boolean) -> Unit) {
        val app = ctx.applicationContext ?: ctx
        try {
            nio.execute {
                val ok = try { val k = keys(app); k != null && online(app) && run { sendNudgeBlocking(k, n); true } } catch (_: Throwable) { false }
                postMain { done(ok) }
            }
        } catch (_: Throwable) { postMain { done(false) } }
    }

    // ---------- the work (background threads) ----------
    private class RelayException(val code: Int) : IOException("relay said $code")

    private fun partnerName(): String =
        try { Store.people.firstOrNull { it.id == Flavor.PARTNER }?.name?.takeIf { it.isNotBlank() } } catch (_: Throwable) { null }
            ?: Flavor.PARTNER.replaceFirstChar { it.uppercase() }

    private fun online(ctx: Context): Boolean = try {
        (ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager)?.activeNetwork != null
    } catch (_: Throwable) { true }

    /** (status line, reached the relay). */
    private fun runSync(app: Context): Pair<String, Boolean> {
        val k = keys(app) ?: return "Sync isn't set up in this build" to true
        if (!online(app)) return "Offline · will retry" to false
        val name = partnerName()
        try { resendPending(app, k) } catch (_: Throwable) {}
        try { fetchNudges(app, k) } catch (_: Throwable) {}
        val got = runCatching { fetch(app, k) }
        val sent = runCatching { publishBlocking(app, k) }
        return when {
            got.isFailure && sent.isFailure -> describe(got.exceptionOrNull()) to false
            got.isFailure -> "Sent yours. Couldn't read $name's data just now." to true
            else -> (got.getOrNull() ?: "Synced") to true
        }
    }

    private fun describe(t: Throwable?): String = when {
        t is RelayException && t.code == 429 -> "The sync relay is busy. I'll try again a bit later."
        t is RelayException -> "The sync relay isn't answering right now. I'll try again later."
        else -> "Couldn't reach the sync service. Check the internet connection."
    }

    private fun fetch(app: Context, k: Codec.Keys): String {
        val p = sp(app); val name = partnerName()
        val groups = Codec.assemble(Codec.parseNtfy(get(Codec.topic(k, Flavor.PARTNER, false) + "/json?poll=1&since=12h")))
        if (groups.isEmpty()) return if (lastReceived(app) > 0) "Up to date" else "Nothing from $name yet. It shows up once their app syncs."
        val lastGroup = p.getString("lastGroup", "") ?: ""
        val now = System.currentTimeMillis()
        for (g in groups) {
            if (g.id == lastGroup) return "Up to date"
            val text = Codec.open(k.enc, g.body, Codec.AAD_SNAPSHOT) ?: continue
            val known = onMain { Store.people.firstOrNull { it.id == Flavor.PARTNER }?.copy() }
            val snap = Merge.decode(text, Flavor.PARTNER, Flavor.ME, known, now) ?: continue
            if (!Merge.shouldApply(snap.at, lastReceived(app))) return "Up to date"
            if (!onMainOk { apply(app, snap) }) return "Got $name's data. It'll show in a moment."
            p.edit().putLong("partnerAt", snap.at).putString("lastGroup", g.id).apply()
            return "Synced with $name"
        }
        return "Couldn't read $name's latest data. Make sure you both have the newest CalTrack."
    }

    private fun publishBlocking(app: Context, k: Codec.Keys) {
        val built = buildSnapshot(app)
        val json = built.first; val hash = built.second
        val p = sp(app); val now = System.currentTimeMillis()
        if (hash == p.getString("sentHash", "") && now - p.getLong("sentAt", 0L) < REFRESH_MS) return
        json.put("at", now)
        val parts = Codec.chunk(Codec.seal(k.enc, json.toString(), Codec.AAD_SNAPSHOT), Codec.randomId())
        if (parts.size > Codec.MAX_PARTS) throw IllegalStateException("snapshot too large")
        val t = Codec.topic(k, Flavor.ME, false)
        parts.forEach { post(t, it) }
        p.edit().putString("sentHash", hash).putLong("sentAt", now).apply()
    }

    private fun fetchNudges(app: Context, k: Codec.Keys) {
        val p = sp(app); val now = System.currentTimeMillis()
        val last = p.getLong("nudgeSince", 0L)
        val since = if (last <= 0L || now / 1000 - last > 86_400) "24h" else last.toString()
        val msgs = Codec.parseNtfy(get(Codec.topic(k, Flavor.PARTNER, true) + "/json?poll=1&since=$since"))
        val list = msgs.mapNotNull { m -> Codec.openNudge(k.enc, m.message)?.let { Merge.decodeNudge(it, Flavor.PARTNER, Flavor.ME, now) } }
        if (list.isNotEmpty()) onMainOk { Nudges.ingest(app, list) }
        msgs.maxOfOrNull { it.time }?.let { if (it > last) p.edit().putLong("nudgeSince", it).apply() }
    }

    private fun sendNudgeBlocking(k: Codec.Keys, n: Nudge) = post(Codec.topic(k, Flavor.ME, true), Codec.sealNudge(k.enc, n.toJson().toString()))

    private fun resendPending(app: Context, k: Codec.Keys) {
        val now = System.currentTimeMillis()
        val pending = onMain { Store.nudges.filter { it.from == Flavor.ME && !it.delivered && now - it.at < Nudges.MAX_AGE_MS }.map { it.id to it.copy() } } ?: return
        for ((id, n) in pending) {
            try { sendNudgeBlocking(k, n) } catch (_: Throwable) { return }
            onMainOk { Nudges.markDelivered(id) }
        }
    }

    // ---------- snapshot (main thread) ----------
    private fun hash(s: String) = Codec.hex(MessageDigest.getInstance("SHA-256").digest(s.toByteArray())).take(16)
    private fun planJson() = JSONArray().also { a -> Store.plan.forEach { a.put(it.toJson()) } }.toString()
    private fun grocJson() = JSONArray().also { a -> Store.groceries.forEach { a.put(it.toJson()) } }.toString()

    private class Captured(val o: JSONObject, val plan: JSONArray, val groc: JSONArray, val now: Long)

    /** Main thread: copies this phone's data into a JSON tree (the tree is not shared with the live model). */
    private fun capture(): Captured {
        val me = Flavor.ME
        val fromDay = Dates.today() - DAYS + 1
        val from = Dates.startMillis(fromDay)
        val now = System.currentTimeMillis()
        fun <T> arr(list: List<T>, f: (T) -> JSONObject?) = JSONArray().also { a -> list.forEach { x -> try { f(x)?.let { a.put(it) } } catch (_: Throwable) {} } }
        val o = JSONObject().put("v", SNAPSHOT_VERSION).put("from", me).put("fromDay", fromDay)
            .put("person", Store.person(me).toJson())
            .put("log", arr(Store.log.filter { it.personId == me && it.timeMillis >= from }) { it.copy(photoPaths = emptyList()).toJson() })
            .put("water", arr(Store.water.filter { it.personId == me && it.timeMillis >= from }) { it.toJson() })
            .put("workouts", arr(Store.workouts.filter { it.personId == me && it.timeMillis >= from }) { it.toJson() })
            .put("weights", arr(Store.weights.filter { it.personId == me && it.timeMillis >= from }) { it.toJson() })
            .put("goals", arr(Store.goals.filter { it.id.startsWith("$me:") }) { it.toJson() })
            .put("expenses", arr(Store.expenses.filter { it.id.startsWith("$me:") && it.timeMillis >= from }) { it.toJson() })
            .put("budget", Store.settings.weeklyFoodBudget)
            // Cook-offs: only this phone's own dish and rating; the partner merges them into their copy.
            .put("cookOffs", arr(Store.cookOffs.filter { it.epochDay >= fromDay && (it.dishes.containsKey(me) || it.ratings.containsKey(me)) }) { it.toJsonFor(me) })
            // Recent nudges ride along too, in case the instant message was missed.
            .put("nudges", arr(Store.nudges.filter { it.from == me && now - it.at < Nudges.MAX_AGE_MS }) { it.toJson(includeLocal = false) })
            .put("sleep", arr(Store.sleep.filter { it.personId == me && it.endMillis >= from }) { it.toJson() })
            .put("steps", arr(Store.steps.filter { it.personId == me && it.epochDay >= fromDay }) { it.toJson() })
            // To-dos: this phone's own list (wholesale on the other side) and the shared day plan with its tombstones (merged per item).
            .put("todos", arr(Store.todos.filter { it.list == me && !it.deleted }) { it.toJson() })
            .put("sharedTodos", arr(Store.todos.filter { it.list == Todos.SHARED }) { it.toJson() })
            // Groceries line by line with their stamps and removals (newer apps merge these; "groceries" stays for older ones).
            .put("groceryItems", arr(Store.groceryState) { it.toJson() })
        return Captured(o, arr(Store.plan) { it.toJson() }, arr(Store.groceries) { it.toJson() }, now)
    }

    /**
     * The snapshot without "at", and a hash of it (to skip sending when nothing changed). Sync thread: only the copy
     * runs on the main thread; text, hashes and prefs happen here.
     */
    private fun buildSnapshot(ctx: Context): Pair<JSONObject, String> {
        val c = onMain { capture() } ?: throw IllegalStateException("snapshot unavailable")
        val p = sp(ctx)
        val planJson = c.plan.toString(); val grocJson = c.groc.toString()
        val ed = p.edit()
        if (hash(planJson) != p.getString("planHash", "")) ed.putString("planHash", hash(planJson)).putLong("planTs", c.now)
        if (hash(grocJson) != p.getString("grocHash", "")) ed.putString("grocHash", hash(grocJson)).putLong("grocTs", c.now)
        ed.commit()
        val o = c.o
            .put("planTs", p.getLong("planTs", 0L)).put("plan", c.plan)
            .put("grocTs", p.getLong("grocTs", 0L)).put("groceries", c.groc)
        // The cheat-day ("cookOffs") and plan timestamps are part of the content; "at" isn't.
        return o to hash(o.toString())
    }

    private fun apply(ctx: Context, s: Snapshot) = Store.batch { applyAll(ctx, s) }   // one screen refresh, not five

    private fun applyAll(ctx: Context, s: Snapshot) {
        val pid = Flavor.PARTNER
        try { Store.replacePartnerData(pid, s.fromDay, s.log, s.water, s.workouts, s.weights, s.person, s.goals, s.expenses, "$pid:") } catch (_: Throwable) {}
        try { s.cookOffs?.let { Store.mergePartnerCookOffs(pid, s.fromDay, it) } } catch (_: Throwable) {}
        try { Store.replacePartnerHealth(pid, s.fromDay, s.sleep, s.steps) } catch (_: Throwable) {}
        try { Store.replacePartnerTodos(pid, s.todos) } catch (_: Throwable) {}
        try { Store.mergeSharedTodos(s.sharedTodos) } catch (_: Throwable) {}
        val p = sp(ctx); val ed = p.edit()
        try {
            if (s.plan != null && Merge.takeTheirs(s.planTs, p.getLong("planTs", 0L))) {
                Store.replacePlanAll(s.plan)
                ed.putLong("planTs", s.planTs).putString("planHash", hash(planJson()))
            }
        } catch (_: Throwable) {}
        try {
            val newer = Merge.takeTheirs(s.grocTs, p.getLong("grocTs", 0L))
            if (s.groceryItems != null) {
                // Line by line: a tick or removal made here since our last send survives, and so does theirs.
                Store.mergeGroceries(s.groceryItems)
                if (newer) ed.putLong("grocTs", s.grocTs)
            } else if (s.groceries != null && newer) {
                // An older partner app sends only its whole list.
                Store.setGroceries(s.groceries)
                ed.putLong("grocTs", s.grocTs).putString("grocHash", hash(grocJson()))
            }
            if (newer && (s.groceryItems != null || s.groceries != null) && s.budget in 100..10_000_000 && s.budget != Store.settings.weeklyFoodBudget) {
                Store.settings.weeklyFoodBudget = s.budget; Store.updateSettings(Store.settings)
            }
        } catch (_: Throwable) {}
        ed.apply()
        try { s.nudges?.let { Nudges.ingest(ctx, it) } } catch (_: Throwable) {}
    }

    // ---------- threads ----------
    private fun postMain(block: () -> Unit) { try { main.post { try { block() } catch (_: Throwable) {} } } catch (_: Throwable) {} }

    /** Runs [block] on the main thread and waits up to [timeoutMs]; runs inline when already there (never blocks main). */
    private fun <T> onMain(timeoutMs: Long = 10_000, block: () -> T): T? {
        if (Looper.myLooper() == Looper.getMainLooper()) return try { block() } catch (_: Throwable) { null }
        val latch = CountDownLatch(1); val box = AtomicReference<T?>(null)
        main.post { try { box.set(block()) } catch (_: Throwable) {} finally { latch.countDown() } }
        return if (latch.await(timeoutMs, TimeUnit.MILLISECONDS)) box.get() else null
    }
    private fun onMainOk(block: () -> Unit): Boolean = onMain { block(); true } == true

    // ---------- transport ----------
    private fun post(topic: String, body: String) {
        val c = (URL(RELAY + topic).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"; doOutput = true; connectTimeout = 12_000; readTimeout = 15_000
            setRequestProperty("Content-Type", "text/plain"); setRequestProperty("User-Agent", UA)
        }
        try {
            c.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val code = c.responseCode
            if (code !in 200..299) throw RelayException(code)
        } finally { try { c.disconnect() } catch (_: Throwable) {} }
    }

    private fun get(path: String): String {
        val c = (URL(RELAY + path).openConnection() as HttpURLConnection).apply {
            connectTimeout = 12_000; readTimeout = 20_000; setRequestProperty("User-Agent", UA)
        }
        try {
            val code = c.responseCode
            if (code !in 200..299) throw RelayException(code)
            return c.inputStream.use { Codec.readCapped(it, 8 * 1024 * 1024) }.toString(Charsets.UTF_8)
        } finally { try { c.disconnect() } catch (_: Throwable) {} }
    }

    // ---------- pure helpers (no Context, JVM-testable) ----------

    /** Keys, encryption, chunking and relay-line parsing. */
    object Codec {
        const val SNAP = "CT2"
        const val NUDGE_PREFIX = "CT2N|"
        const val CHUNK = 3900          // ntfy.sh keeps messages up to 4096 bytes inline
        const val MAX_PARTS = 60
        const val MAX_PLAIN = 4 * 1024 * 1024
        val AAD_SNAPSHOT: ByteArray = "caltrack/snapshot/v2".toByteArray()
        val AAD_NUDGE: ByteArray = "caltrack/nudge/v2".toByteArray()
        private val ID_CHARS = "ABCDEFGHJKMNPQRSTUVWXYZabcdefghjkmnpqrstuvwxyz23456789"
        private val rnd by lazy { SecureRandom() }

        class Keys(val enc: ByteArray, val topicId: String)
        data class NtfyMsg(val id: String, val time: Long, val message: String)
        data class Group(val id: String, val time: Long, val body: String)

        /** Auto mode: a strong build secret, so one HKDF step is enough. */
        fun deriveAuto(secret: String): Keys = expandKeys(hmac("caltrack-sync-v2".toByteArray(), secret.trim().toByteArray(Charsets.UTF_8)))
        /** Private mode: a typed code, stretched with PBKDF2 first. Formatting (dashes, case) doesn't matter. */
        fun derivePrivate(code: String, iterations: Int = 20_000): Keys {
            val c = code.uppercase().filter { it.isLetterOrDigit() }
            val prk = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
                .generateSecret(PBEKeySpec(c.toCharArray(), "caltrack-private-v2".toByteArray(), iterations, 256)).encoded
            return expandKeys(prk)
        }
        private fun expandKeys(prk: ByteArray) = Keys(expand(prk, "enc", 32), hex(expand(prk, "topic", 12)))

        fun hmac(key: ByteArray, data: ByteArray): ByteArray =
            Mac.getInstance("HmacSHA256").run { init(SecretKeySpec(key, "HmacSHA256")); doFinal(data) }
        /** HKDF-Expand (RFC 5869) with SHA-256. */
        fun expand(prk: ByteArray, info: String, len: Int): ByteArray {
            val out = ByteArrayOutputStream(); var t = ByteArray(0); var i = 1
            while (out.size() < len) { t = hmac(prk, t + info.toByteArray() + byteArrayOf(i.toByte())); out.write(t); i++ }
            return out.toByteArray().copyOf(len)
        }
        fun hex(b: ByteArray): String { val h = "0123456789abcdef"; val sb = StringBuilder(b.size * 2); for (x in b) { val v = x.toInt() and 0xff; sb.append(h[v shr 4]).append(h[v and 15]) }; return sb.toString() }

        /** ntfy topic for [person]'s snapshots, or their nudges. */
        fun topic(k: Keys, person: String, nudges: Boolean): String = "ct2-${k.topicId}-$person" + if (nudges) "-n" else ""

        fun randomId(len: Int = 10): String = (0 until len).map { ID_CHARS[rnd.nextInt(ID_CHARS.length)] }.joinToString("")

        /** gzip, then AES-256-GCM with a random 96-bit IV; URL-safe base64 of iv+ciphertext. */
        fun seal(key: ByteArray, text: String, aad: ByteArray): String {
            val bos = ByteArrayOutputStream(); GZIPOutputStream(bos).use { it.write(text.toByteArray(Charsets.UTF_8)) }
            val iv = ByteArray(12).also { rnd.nextBytes(it) }
            val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv)); updateAAD(aad) }
            return java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(iv + c.doFinal(bos.toByteArray()))
        }
        /** The plain text, or null for anything wrong: other key, truncated, tampered, not base64, too big. */
        fun open(key: ByteArray, b64: String, aad: ByteArray): String? = try {
            val all = java.util.Base64.getUrlDecoder().decode(b64.trim())
            if (all.size < 12 + 16) null else {
                val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, all, 0, 12)); updateAAD(aad) }
                val plain = c.doFinal(all, 12, all.size - 12)
                GZIPInputStream(ByteArrayInputStream(plain)).use { readCapped(it, MAX_PLAIN) }.toString(Charsets.UTF_8)
            }
        } catch (_: Throwable) { null }

        fun sealNudge(key: ByteArray, json: String): String = NUDGE_PREFIX + seal(key, json, AAD_NUDGE)
        fun openNudge(key: ByteArray, message: String): String? =
            if (!message.startsWith(NUDGE_PREFIX)) null else open(key, message.substring(NUDGE_PREFIX.length), AAD_NUDGE)

        /** Reads at most [cap] bytes; throws when there's more. */
        fun readCapped(input: java.io.InputStream, cap: Int): ByteArray {
            val out = ByteArrayOutputStream(); val buf = ByteArray(16 * 1024)
            while (true) { val n = input.read(buf); if (n < 0) break; out.write(buf, 0, n); if (out.size() > cap) throw IOException("too large") }
            return out.toByteArray()
        }

        /** "CT2|id|i|n|part" messages. */
        fun chunk(body: String, id: String, size: Int = CHUNK): List<String> {
            val parts = if (body.isEmpty()) listOf("") else body.chunked(size)
            return parts.mapIndexed { i, part -> "$SNAP|$id|$i|${parts.size}|$part" }
        }

        /** ntfy's JSON lines (poll=1): messages only; junk lines are skipped. */
        fun parseNtfy(raw: String): List<NtfyMsg> = raw.lineSequence().filter { it.isNotBlank() }.mapNotNull { line ->
            try {
                val o = JSONObject(line)
                if (o.optString("event") != "message") null
                else NtfyMsg(o.optString("id"), o.optLong("time"), o.optString("message"))
            } catch (_: Throwable) { null }
        }.toList()

        /** Complete chunk groups, newest first. Incomplete, inconsistent or malformed groups are dropped. */
        fun assemble(msgs: List<NtfyMsg>): List<Group> {
            val parts = LinkedHashMap<String, Array<String?>>(); val times = HashMap<String, Long>(); val bad = HashSet<String>()
            for (m in msgs) {
                val f = m.message.split("|", limit = 5)
                if (f.size != 5 || f[0] != SNAP) continue
                val id = f[1]
                if (id.length !in 4..24 || !id.all { it.isLetterOrDigit() }) continue
                val i = f[2].toIntOrNull() ?: continue; val n = f[3].toIntOrNull() ?: continue
                if (n !in 1..MAX_PARTS || i !in 0 until n) continue
                val g = parts.getOrPut(id) { arrayOfNulls(n) }
                if (g.size != n) { bad.add(id); continue }
                g[i] = f[4]
                times[id] = maxOf(times[id] ?: 0L, m.time)
            }
            return parts.filter { it.key !in bad && it.value.all { p -> p != null } }
                .map { Group(it.key, times[it.key] ?: 0L, it.value.joinToString("")) }
                .sortedByDescending { it.time }
        }
    }

    /** What a partner's snapshot holds. A null list means "not sent" (older app): keep what we have. */
    class Snapshot(
        val at: Long, val fromDay: Long, val version: Int, val person: Person?,
        val log: List<LogEntry>?, val water: List<WaterEntry>?, val workouts: List<WorkoutEntry>?, val weights: List<WeightEntry>?,
        val goals: List<Goal>?, val expenses: List<Expense>?, val cookOffs: List<CookOff>?,
        val planTs: Long, val plan: List<PlanSlot>?, val grocTs: Long, val groceries: List<GroceryItem>?, val budget: Int,
        val nudges: List<Nudge>?,
        val sleep: List<SleepEntry>? = null, val steps: List<StepsDay>? = null,
        val todos: List<TodoItem>? = null, val sharedTodos: List<TodoItem>? = null,
        /** Grocery lines with stamps and tombstones (null from an older app: use [groceries]). */
        val groceryItems: List<GroceryItem>? = null
    )

    /** Decoding and merge decisions. Garbage never throws: it's null, or dropped item by item. */
    object Merge {
        const val DAY_MS = 86_400_000L
        fun shouldApply(incomingAt: Long, lastAppliedAt: Long): Boolean = incomingAt > lastAppliedAt
        /** Last writer wins for the shared plan and grocery list. */
        fun takeTheirs(theirTs: Long, ourTs: Long): Boolean = theirTs > 0L && theirTs > ourTs
        fun clampFromDay(fromDay: Long, today: Long): Long = fromDay.coerceIn(today - 60, today)
        fun validTime(t: Long, now: Long): Boolean = t > now - 400 * DAY_MS && t < now + 2 * DAY_MS
        private fun fin(f: Float, lo: Float, hi: Float, dflt: Float) = if (f.isNaN() || f.isInfinite()) dflt else f.coerceIn(lo, hi)

        /** Keeps a synced profile inside sane bounds (so no screen divides by zero or rounds a NaN). */
        fun sanitizePerson(p: Person): Person = p.copy(
            name = p.name.trim().take(40).ifEmpty { p.id.replaceFirstChar { it.uppercase() } },
            ageYears = p.ageYears.coerceIn(10, 110), heightCm = fin(p.heightCm, 100f, 250f, 165f),
            weightKg = fin(p.weightKg, 25f, 350f, 65f), goalWeightKg = fin(p.goalWeightKg, 25f, 350f, fin(p.weightKg, 25f, 350f, 65f)),
            activity = fin(p.activity, 1.2f, 1.9f, 1.375f), fitnessLevel = p.fitnessLevel.coerceIn(1, 3),
            waterGoalMl = p.waterGoalMl?.takeIf { it in 500..8000 }, kcalTargetOverride = p.kcalTargetOverride?.takeIf { it in 800..6000 },
            eatStartHour = p.eatStartHour.coerceIn(0, 23), eatEndHour = p.eatEndHour.coerceIn(0, 23),
            cheatDays = p.cheatDays.filter { it in 1..7 }.toSet(), cheatMealDays = p.cheatMealDays.filter { it in 1..7 }.toSet(),
            fastStartedAt = p.fastStartedAt.takeIf { it > 0L && it < System.currentTimeMillis() + 2 * DAY_MS } ?: 0L,
            fastEndedAt = p.fastEndedAt.takeIf { it > 0L && it < System.currentTimeMillis() + 2 * DAY_MS } ?: 0L,
            fastLog = p.fastLog.filter { it.end < System.currentTimeMillis() + 2 * DAY_MS }.sortedBy { it.start }.takeLast(FastRecord.KEEP)
        )

        /** Parses a decrypted snapshot; null unless it's from [partner]. Missing parts stay null. */
        fun decode(text: String, partner: String, me: String, known: Person?, now: Long, today: Long = Dates.today()): Snapshot? {
            val o = try { JSONObject(text) } catch (_: Throwable) { return null }
            if (o.optString("from") != partner) return null
            val at = o.optLong("at", 0L)
            if (at <= 0L) return null
            val fromDay = clampFromDay(o.optLong("fromDay", today - DAYS + 1), today)
            val from = try { Dates.startMillis(fromDay) } catch (_: Throwable) { now - DAYS * DAY_MS }
            fun <T> list(key: String, f: (JSONObject) -> T?): List<T>? {
                if (!o.has(key)) return null
                val a = o.optJSONArray(key) ?: return null
                val out = ArrayList<T>()
                for (i in 0 until a.length()) { val j = a.optJSONObject(i) ?: continue; try { f(j)?.let { out.add(it) } } catch (_: Throwable) {} }
                return out
            }
            fun ok(t: Long) = t >= from && validTime(t, now)
            val person = o.optJSONObject("person")?.let { pj ->
                try {
                    Person.fromJson(pj).also {
                        // An older partner app may not send newer fields: keep what we know rather than wiping them.
                        if (!pj.has("conditions")) it.conditions = known?.conditions ?: emptySet()
                        if (!pj.has("fastEnabled") && known != null) { it.fastEnabled = known.fastEnabled; it.eatStartHour = known.eatStartHour; it.eatEndHour = known.eatEndHour }
                        if (!pj.has("cheatDays") && known != null) it.cheatDays = known.cheatDays
                        if (!pj.has("cheatMealDays") && known != null) it.cheatMealDays = known.cheatMealDays
                        if (!pj.has("fastLog") && known != null) { it.fastStartedAt = known.fastStartedAt; it.fastEndedAt = known.fastEndedAt; it.fastLog = known.fastLog }
                    }.takeIf { it.id == partner }?.let { sanitizePerson(it) }
                } catch (_: Throwable) { null }
            }
            return Snapshot(
                at = at, fromDay = fromDay, version = o.optInt("v", 1), person = person,
                log = list("log") { LogEntry.fromJson(it).takeIf { e -> e.personId == partner && ok(e.timeMillis) }?.let { e ->
                    e.copy(photoPaths = emptyList(), kcal = e.kcal.coerceIn(0, 20_000), kcalLow = e.kcalLow.coerceIn(0, 20_000), kcalHigh = e.kcalHigh.coerceIn(0, 20_000),
                        grams = e.grams.coerceIn(0, 20_000), protein = fin(e.protein, 0f, 2000f, 0f), carbs = fin(e.carbs, 0f, 3000f, 0f),
                        fat = fin(e.fat, 0f, 2000f, 0f), fiber = fin(e.fiber, 0f, 500f, 0f), priceBdt = e.priceBdt.coerceIn(0, 10_000_000)) } }?.distinctBy { it.id },
                water = list("water") { WaterEntry.fromJson(it).takeIf { e -> e.personId == partner && ok(e.timeMillis) && e.ml in 1..5000 } }?.distinctBy { it.id },
                workouts = list("workouts") { WorkoutEntry.fromJson(it).takeIf { e -> e.personId == partner && ok(e.timeMillis) }?.let { e ->
                    e.copy(minutes = fin(e.minutes, 0f, 1440f, 0f), kcal = e.kcal.coerceIn(0, 10_000)) } }?.distinctBy { it.id },
                weights = list("weights") { WeightEntry.fromJson(it).takeIf { e -> e.personId == partner && ok(e.timeMillis) && !e.kg.isNaN() && e.kg in 20f..400f } }?.distinctBy { it.id },
                goals = list("goals") { Goal.fromJson(it)?.takeIf { g -> g.id.startsWith("$partner:") && !g.target.isNaN() && !g.target.isInfinite() && !g.startValue.isNaN() && !g.startValue.isInfinite() } }?.distinctBy { it.id },
                expenses = list("expenses") { Expense.fromJson(it).takeIf { e -> e.id.startsWith("$partner:") && ok(e.timeMillis) && e.amountBdt in 0..100_000_000 } }?.distinctBy { it.id },
                cookOffs = list("cookOffs") { CookOff.fromJson(it).let { c -> CookOff(c.epochDay, c.dishes.filterKeys { k -> k == partner }.toMutableMap(), c.ratings.filterKeys { k -> k == partner }.toMutableMap()) } }
                    ?.filter { it.epochDay >= fromDay && it.epochDay <= today + 1 }?.distinctBy { it.epochDay },
                planTs = o.optLong("planTs", 0L),
                plan = list("plan") { PlanSlot.fromJson(it).takeIf { s -> s.personIds.isNotEmpty() && RecipeDb.byId(s.recipeId) != null } }?.distinctBy { it.id },
                grocTs = o.optLong("grocTs", 0L),
                groceries = list("groceries") { GroceryItem.fromJson(it).takeIf { g -> g.name.isNotBlank() }?.let { g -> g.copy(qty = fin(g.qty, 0f, 100_000f, 1f), priceBdt = g.priceBdt.coerceIn(0, 10_000_000)) } }?.distinctBy { it.key },
                budget = o.optInt("budget", 0),
                nudges = list("nudges") { decodeNudge(it, partner, me, now) },
                sleep = list("sleep") { SleepEntry.fromJson(it).takeIf { e -> e.personId == partner && ok(e.endMillis) && Sleep.valid(e.startMillis, e.endMillis) } }?.distinctBy { it.id },
                steps = list("steps") { StepsDay.fromJson(it).takeIf { d -> d.personId == partner && d.epochDay >= fromDay && d.epochDay <= today + 1 } }?.distinctBy { it.epochDay },
                todos = list("todos") { TodoItem.fromJson(it)?.takeIf { t -> t.list == partner && !t.deleted }?.let { t -> todoClock(t, now) } }?.distinctBy { it.id },
                sharedTodos = list("sharedTodos") { TodoItem.fromJson(it)?.takeIf { t -> t.list == Todos.SHARED }?.let { t -> todoClock(t, now) } }?.distinctBy { it.id },
                groceryItems = list("groceryItems") { GroceryItem.fromJson(it).takeIf { g -> g.name.isNotBlank() }?.let { g ->
                    g.copy(name = g.name.trim().take(80), qty = fin(g.qty, 0f, 100_000f, 1f), priceBdt = g.priceBdt.coerceIn(0, 10_000_000),
                        updatedAt = if (g.updatedAt > now + MAX_CLOCK_AHEAD_MS) now else g.updatedAt) } }
                    ?.groupBy { it.key }?.values?.map { dup -> dup.reduce { a, b -> if (Groceries.wins(b, a)) b else a } }
            )
        }

        /**
         * A partner clock wildly in the future must not make an item win every later merge: a stamp over a day ahead is
         * pulled back to now. Smaller skews are kept as they are, because a local edit is always stamped just after the
         * item's current stamp (see Store.updateTodo), so it still wins; pulling those back would make the partner's copy
         * look newer again on every sync and undo ticks made in between.
         */
        const val MAX_CLOCK_AHEAD_MS = DAY_MS
        fun todoClock(t: TodoItem, now: Long): TodoItem = if (t.updatedAt > now + MAX_CLOCK_AHEAD_MS) t.copy(updatedAt = now) else t

        fun decodeNudge(text: String, partner: String, me: String, now: Long): Nudge? =
            try { decodeNudge(JSONObject(text), partner, me, now) } catch (_: Throwable) { null }
        /** A nudge from [partner] to [me] at most a day old (a little clock skew allowed); else null. */
        fun decodeNudge(o: JSONObject, partner: String, me: String, now: Long): Nudge? {
            val n = Nudge.fromJson(o) ?: return null
            if (n.from != partner || n.to != me) return null
            if (n.at < now - Nudges.MAX_AGE_MS || n.at > now + 10 * 60_000L) return null
            return n.copy(seen = false, delivered = true)
        }
    }
}

/** Hourly background sync. */
class SyncJob : JobService() {
    override fun onStartJob(params: JobParameters): Boolean {
        val app = applicationContext
        try {
            Store.init(app)
            try { Reminders.reschedule(app) } catch (_: Throwable) {}
            Sync.syncNow(app) { try { jobFinished(params, false) } catch (_: Throwable) {} }
            return true
        } catch (_: Throwable) { return false }
    }
    override fun onStopJob(params: JobParameters) = true
}

/** Light 15-minute check for new nudges only. */
class NudgeJob : JobService() {
    override fun onStartJob(params: JobParameters): Boolean {
        val app = applicationContext
        try {
            Store.init(app)
            Sync.pollNudges(app) { try { jobFinished(params, false) } catch (_: Throwable) {} }
            return true
        } catch (_: Throwable) { return false }
    }
    override fun onStopJob(params: JobParameters) = true
}
