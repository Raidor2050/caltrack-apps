package com.raiyan.caltrack.engine

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import com.raiyan.caltrack.Flavor
import java.util.concurrent.Executors
import kotlin.math.roundToInt

/**
 * Sleep, steps, workouts, weight and heart rate from Health Connect, where Samsung Health and Google Fit share their
 * data. Android 14+ only (Health Connect is part of the system there; older Android needs a library this app can't use).
 * Read-only. Everything runs off the main thread; nothing here ever throws to the caller.
 */
object Health {
    val PERMISSIONS = arrayOf(
        "android.permission.health.READ_SLEEP", "android.permission.health.READ_STEPS",
        "android.permission.health.READ_EXERCISE", "android.permission.health.READ_WEIGHT",
        "android.permission.health.READ_HEART_RATE")
    const val REQ = 44
    const val REFRESH_MS = 5 * 60_000L
    const val DAYS = 14
    private const val PREFS = "caltrack_health"

    private val exec by lazy { Executors.newSingleThreadExecutor { r -> Thread(r, "caltrack-health").apply { isDaemon = true; priority = Thread.MIN_PRIORITY } } }
    private val main by lazy { Handler(Looper.getMainLooper()) }
    @Volatile private var running = false

    fun sdkOk(): Boolean = Build.VERSION.SDK_INT >= 34
    /** Health Connect is on this phone and answering. */
    fun available(ctx: Context): Boolean = sdkOk() && runCatching { Hc.manager(ctx) != null }.getOrDefault(false)
    fun granted(ctx: Context): Set<String> = runCatching {
        PERMISSIONS.filter { ctx.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }.toSet() }.getOrDefault(emptySet())
    fun connected(ctx: Context): Boolean = available(ctx) && granted(ctx).isNotEmpty()

    private fun sp(ctx: Context) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    /** The once-after-setup offer was shown. */
    fun offered(ctx: Context): Boolean = sp(ctx).getBoolean("offered", false)
    fun markOffered(ctx: Context) = sp(ctx).edit().putBoolean("offered", true).apply()
    fun lastRead(ctx: Context): Long = sp(ctx).getLong("lastRead", 0L)
    /** What the last read brought in, e.g. "3 nights, 7 days of steps" ("" before the first read). */
    fun lastSummary(ctx: Context): String = sp(ctx).getString("summary", "") ?: ""
    /** The last read found nothing at all (likely no app shares into Health Connect yet). */
    fun lastEmpty(ctx: Context): Boolean = sp(ctx).getBoolean("empty", false)
    /** The last error Health Connect gave (empty when the last read worked). */
    fun lastError(ctx: Context): String = sp(ctx).getString("error", "") ?: ""
    /** Apps whose data Health Connect gave us on the last read, as friendly names. */
    fun lastSources(ctx: Context): String = sp(ctx).getString("sources", "") ?: ""
    fun sourceName(pkg: String): String = when (pkg) {
        "com.sec.android.app.shealth" -> "Samsung Health"; "com.google.android.apps.fitness" -> "Google Fit"
        "com.google.android.apps.healthdata", "com.android.healthconnect.controller" -> "Health Connect"
        else -> pkg.substringAfterLast('.').replaceFirstChar { it.uppercase() }
    }
    /** What Health Connect holds for the last 7 days: data type -> (app name -> number of records). Callback on the main thread. */
    fun diagnose(ctx: Context, done: (Map<String, Map<String, Int>>?, String?) -> Unit) {
        val app = ctx.applicationContext ?: ctx
        if (!available(app)) { done(null, "Health Connect isn't on this phone"); return }
        val perms = granted(app)
        runCatching {
            exec.execute {
                Hc.lastError = null
                val r = runCatching { Hc.diagnose(app, perms) }.getOrNull()
                val err = Hc.lastError
                main.post { runCatching { done(r?.mapValues { (_, m) -> m.mapKeys { sourceName(it.key) } }, err) } }
            }
        }.onFailure { done(null, it.message) }
    }
    /** Health Connect's home screen (where every app's access is managed). */
    fun openHome(a: Activity): Boolean = runCatching { a.startActivity(Intent("android.health.connect.action.HEALTH_HOME_SETTINGS")); true }.getOrDefault(false)

    /** Opens Galaxy Wearable, the app a Galaxy Fit or Watch pairs and syncs through. */
    fun openGalaxyWearable(a: Activity): Boolean = runCatching {
        val i = a.packageManager.getLaunchIntentForPackage("com.samsung.android.app.watchmanager") ?: return false
        a.startActivity(i); true
    }.getOrDefault(false)

    /** Opens Samsung Health, where its Health Connect sharing is switched on. */
    fun openSamsungHealth(a: Activity): Boolean = runCatching {
        val i = a.packageManager.getLaunchIntentForPackage("com.sec.android.app.shealth") ?: return false
        a.startActivity(i); true
    }.getOrDefault(false)

    /** Opens Health Connect's own permission screen (Android 14 shows it for these permissions). */
    fun request(a: Activity): Boolean = runCatching {
        if (!sdkOk()) return false
        a.requestPermissions(PERMISSIONS, REQ); true
    }.getOrDefault(false)

    /** Health Connect's settings for this app (to change or revoke access), else its home screen. */
    fun openSettings(a: Activity): Boolean {
        if (!sdkOk()) return false
        val tries = listOf(
            Intent("android.health.connect.action.MANAGE_HEALTH_PERMISSIONS").putExtra(Intent.EXTRA_PACKAGE_NAME, a.packageName),
            Intent("android.health.connect.action.HEALTH_HOME_SETTINGS"))
        for (i in tries) if (runCatching { a.startActivity(i) }.isSuccess) return true
        return false
    }

    class Result(val sleep: List<SleepEntry>, val steps: List<StepsDay>, val workouts: List<WorkoutEntry>, val weight: WeightEntry?, val failed: Int)

    /**
     * Reads the last [DAYS] days and merges them into the Store (main thread). At most every [REFRESH_MS] unless [force].
     * [done] gets a short summary, or null when nothing was read (not connected, throttled, or failed).
     */
    fun refresh(ctx: Context, force: Boolean = false, done: ((String?) -> Unit)? = null) {
        val app = ctx.applicationContext ?: ctx
        val now = System.currentTimeMillis()
        val ok = runCatching { connected(app) }.getOrDefault(false)
        if (!ok || running || (!force && now - lastRead(app) in 0 until REFRESH_MS)) { done?.invoke(null); return }
        running = true
        runCatching { sp(app).edit().putLong("lastRead", now).apply() }
        val me = Flavor.ME
        val kg = runCatching { Store.person(me).weightKg }.getOrDefault(65f)
        val perms = granted(app)
        runCatching {
            exec.execute {
                Hc.lastError = null; Hc.sources.clear()
                val r = runCatching { Hc.readAll(app, me, kg, perms, now) }.getOrNull()
                runCatching { sp(app).edit().putString("error", Hc.lastError ?: "")
                    .putString("sources", Hc.sources.map { sourceName(it) }.distinct().sorted().joinToString(", ")).apply() }
                if (r == null) runCatching { sp(app).edit().putLong("lastRead", 0L).apply() }   // try again on the next open
                main.post {
                    running = false
                    val summary = if (r == null) null else runCatching { applyResult(app, r) }.getOrNull()
                    runCatching { done?.invoke(summary) }
                }
            }
        }.onFailure { running = false; done?.invoke(null) }
    }

    private fun applyResult(ctx: Context, r: Result): String {
        var nights = 0; var workouts = 0; var weight = false
        Store.batch {
            nights = Store.importSleep(r.sleep)
            Store.importSteps(r.steps)
            workouts = Store.importWorkouts(r.workouts)
            r.weight?.let { weight = Store.importWeight(it) }
        }
        val parts = ArrayList<String>()
        if (nights > 0) parts.add("$nights new night" + if (nights == 1) "" else "s")
        val stepDays = r.steps.count { it.steps > 0 }
        if (stepDays > 0) parts.add("steps for $stepDays day" + if (stepDays == 1) "" else "s")
        if (workouts > 0) parts.add("$workouts workout" + if (workouts == 1) "" else "s")
        if (weight) parts.add("your latest weight")
        val empty = r.sleep.isEmpty() && stepDays == 0 && r.workouts.isEmpty() && r.weight == null && r.steps.none { it.avgHeartRate > 0 }
        val s = if (parts.isEmpty()) (if (empty) "No data in Health Connect yet" else "Up to date") else "Brought in " + parts.joinToString(", ")
        sp(ctx).edit().putString("summary", s).putBoolean("empty", empty).apply()
        return s
    }

    /** A guess at kcal for an imported workout (MET × kg × hours), by Health Connect exercise type. */
    fun metFor(type: Int, name: String): Float = when (name) {
        "Running" -> 8.5f; "Cycling" -> 6.5f; "Swimming" -> 6f; "Hiking" -> 6f; "Strength training" -> 5f
        "HIIT" -> 8f; "Calisthenics" -> 4.5f; "Yoga" -> 2.5f; "walk" -> 3.5f
        else -> if (type == 0) 4f else 4.5f
    }
}

/** Health Connect calls (API 34 classes): only touched after [Health.sdkOk]. */
private object Hc {
    private val direct = java.util.concurrent.Executor { it.run() }
    @Volatile var lastError: String? = null
    val sources: MutableSet<String> = java.util.Collections.synchronizedSet(HashSet())

    /** Steps per local day from the raw records, when the aggregate comes back empty (for example when the source app
     *  isn't in Health Connect's priority list yet). Per day, the source with the most steps wins, so a phone and a
     *  watch counting the same walk aren't added together. */
    private fun stepsFromRecords(m: android.health.connect.HealthConnectManager, start: java.time.Instant, end: java.time.Instant): Map<Long, Long> {
        val zone = java.time.ZoneId.systemDefault()
        val bySource = HashMap<Long, HashMap<String, Long>>()
        for (r in read(m, android.health.connect.datatypes.StepsRecord::class.java, start, end)) {
            val day = r.startTime.atZone(zone).toLocalDate().toEpochDay()
            val src = r.metadata.dataOrigin.packageName ?: "?"
            val d = bySource.getOrPut(day) { HashMap() }; d[src] = (d[src] ?: 0L) + r.count
        }
        return bySource.mapValues { it.value.values.maxOrNull() ?: 0L }
    }

    fun manager(ctx: Context): android.health.connect.HealthConnectManager? =
        ctx.getSystemService(android.health.connect.HealthConnectManager::class.java)

    private fun <T : android.health.connect.datatypes.Record> read(
        m: android.health.connect.HealthConnectManager, cls: Class<T>, start: java.time.Instant, end: java.time.Instant
    ): List<T> {
        val out = ArrayList<T>()
        var token = -1L; var pages = 0
        do {
            val filter = android.health.connect.TimeInstantRangeFilter.Builder().setStartTime(start).setEndTime(end).build()
            val b = android.health.connect.ReadRecordsRequestUsingFilters.Builder(cls).setTimeRangeFilter(filter).setPageSize(1000)
            if (token != -1L) b.setPageToken(token)
            val latch = java.util.concurrent.CountDownLatch(1)
            var res: android.health.connect.ReadRecordsResponse<T>? = null
            m.readRecords(b.build(), direct, object : android.os.OutcomeReceiver<android.health.connect.ReadRecordsResponse<T>, android.health.connect.HealthConnectException> {
                override fun onResult(r: android.health.connect.ReadRecordsResponse<T>) { res = r; latch.countDown() }
                override fun onError(e: android.health.connect.HealthConnectException) { lastError = e.message ?: "error ${e.errorCode}"; latch.countDown() }
            })
            if (!latch.await(20, java.util.concurrent.TimeUnit.SECONDS)) break
            val r = res ?: break
            out.addAll(r.records)
            runCatching { r.records.forEach { rec -> rec.metadata.dataOrigin.packageName?.let { sources.add(it) } } }
            token = r.nextPageToken
        } while (token != -1L && ++pages < 30)
        return out
    }

    /** Per-day totals (local days) of one aggregation, epochDay → value. */
    private fun perDay(m: android.health.connect.HealthConnectManager, type: android.health.connect.datatypes.AggregationType<Long>,
                       fromDay: Long, toDay: Long): Map<Long, Long> {
        val filter = android.health.connect.LocalTimeRangeFilter.Builder()
            .setStartTime(java.time.LocalDate.ofEpochDay(fromDay).atStartOfDay())
            .setEndTime(java.time.LocalDate.ofEpochDay(toDay + 1).atStartOfDay()).build()
        val req = android.health.connect.AggregateRecordsRequest.Builder<Long>(filter).addAggregationType(type).build()
        val latch = java.util.concurrent.CountDownLatch(1)
        val out = HashMap<Long, Long>()
        m.aggregateGroupByPeriod(req, java.time.Period.ofDays(1), direct,
            object : android.os.OutcomeReceiver<List<android.health.connect.AggregateRecordsGroupedByPeriodResponse<Long>>, android.health.connect.HealthConnectException> {
                override fun onResult(r: List<android.health.connect.AggregateRecordsGroupedByPeriodResponse<Long>>) {
                    runCatching { for (g in r) { val v = g.get(type) ?: continue; out[g.startTime.toLocalDate().toEpochDay()] = v } }
                    latch.countDown()
                }
                override fun onError(e: android.health.connect.HealthConnectException) { lastError = e.message ?: "error ${e.errorCode}"; latch.countDown() }
            })
        latch.await(20, java.util.concurrent.TimeUnit.SECONDS)
        return out
    }

    private fun exerciseName(type: Int): String = when (type) {
        android.health.connect.datatypes.ExerciseSessionType.EXERCISE_SESSION_TYPE_WALKING -> "walk"
        android.health.connect.datatypes.ExerciseSessionType.EXERCISE_SESSION_TYPE_RUNNING -> "Running"
        android.health.connect.datatypes.ExerciseSessionType.EXERCISE_SESSION_TYPE_BIKING -> "Cycling"
        android.health.connect.datatypes.ExerciseSessionType.EXERCISE_SESSION_TYPE_SWIMMING_POOL,
        android.health.connect.datatypes.ExerciseSessionType.EXERCISE_SESSION_TYPE_SWIMMING_OPEN_WATER -> "Swimming"
        android.health.connect.datatypes.ExerciseSessionType.EXERCISE_SESSION_TYPE_HIKING -> "Hiking"
        android.health.connect.datatypes.ExerciseSessionType.EXERCISE_SESSION_TYPE_STRENGTH_TRAINING -> "Strength training"
        android.health.connect.datatypes.ExerciseSessionType.EXERCISE_SESSION_TYPE_HIGH_INTENSITY_INTERVAL_TRAINING -> "HIIT"
        android.health.connect.datatypes.ExerciseSessionType.EXERCISE_SESSION_TYPE_CALISTHENICS -> "Calisthenics"
        android.health.connect.datatypes.ExerciseSessionType.EXERCISE_SESSION_TYPE_YOGA -> "Yoga"
        else -> "Workout"
    }

    fun diagnose(ctx: Context, perms: Set<String>): Map<String, Map<String, Int>> {
        val m = manager(ctx) ?: return emptyMap()
        val end = java.time.Instant.now(); val start = end.minus(java.time.Duration.ofDays(7))
        fun has(p: String) = "android.permission.health.$p" in perms
        fun <T : android.health.connect.datatypes.Record> count(cls: Class<T>): Map<String, Int> = runCatching {
            read(m, cls, start, end).groupingBy { it.metadata.dataOrigin.packageName ?: "?" }.eachCount()
        }.getOrDefault(emptyMap())
        val out = LinkedHashMap<String, Map<String, Int>>()
        if (has("READ_STEPS")) out["Steps"] = count(android.health.connect.datatypes.StepsRecord::class.java)
        if (has("READ_SLEEP")) out["Sleep"] = count(android.health.connect.datatypes.SleepSessionRecord::class.java)
        if (has("READ_EXERCISE")) out["Workouts"] = count(android.health.connect.datatypes.ExerciseSessionRecord::class.java)
        if (has("READ_WEIGHT")) out["Weight"] = count(android.health.connect.datatypes.WeightRecord::class.java)
        if (has("READ_HEART_RATE")) out["Heart rate"] = count(android.health.connect.datatypes.HeartRateRecord::class.java)
        return out
    }

    fun readAll(ctx: Context, me: String, kg: Float, perms: Set<String>, now: Long): Health.Result {
        val m = manager(ctx) ?: return Health.Result(emptyList(), emptyList(), emptyList(), null, 1)
        val end = java.time.Instant.ofEpochMilli(now)
        val start = end.minus(java.time.Duration.ofDays(Health.DAYS.toLong()))
        val today = Dates.today()
        var failed = 0
        fun has(p: String) = "android.permission.health.$p" in perms
        fun <T> safe(f: () -> T, dflt: T): T = runCatching(f).getOrElse { failed++; dflt }

        val sleep = if (!has("READ_SLEEP")) emptyList() else safe({
            read(m, android.health.connect.datatypes.SleepSessionRecord::class.java, start, end).mapNotNull { r ->
                val s = r.startTime.toEpochMilli(); val e = r.endTime.toEpochMilli()
                if (!Sleep.valid(s, e)) null else SleepEntry(id = "hc:" + r.metadata.id, personId = me, startMillis = s, endMillis = e, source = "health")
            }
        }, emptyList())

        val steps = if (!has("READ_STEPS")) emptyMap() else safe({
            val agg = perDay(m, android.health.connect.datatypes.StepsRecord.STEPS_COUNT_TOTAL, today - Health.DAYS + 1, today)
            // Health Connect's totals only count apps in its priority list; a newly connected Samsung Health can be missing
            // from it. So per day, take the larger of the total and the best single app's own records (last 7 days).
            val raw = runCatching { stepsFromRecords(m, end.minus(java.time.Duration.ofDays(7)), end) }.getOrDefault(emptyMap())
            (agg.keys + raw.keys).filter { it in (today - Health.DAYS + 1)..today }.associateWith { d -> maxOf(agg[d] ?: 0L, raw[d] ?: 0L) }
        }, emptyMap())
        val hr = if (!has("READ_HEART_RATE")) emptyMap() else safe({ perDay(m, android.health.connect.datatypes.HeartRateRecord.BPM_AVG, today - 6, today) }, emptyMap())
        val days = (steps.keys + hr.keys).toSortedSet()
        val stepDays = days.map { d -> StepsDay(me, d, (steps[d] ?: 0L).coerceIn(0L, 200_000L).toInt(), (hr[d] ?: 0L).coerceIn(0L, 250L).toInt()) }

        val workouts = if (!has("READ_EXERCISE")) emptyList() else safe({
            read(m, android.health.connect.datatypes.ExerciseSessionRecord::class.java, start, end).mapNotNull { r ->
                val s = r.startTime.toEpochMilli(); val mins = (r.endTime.toEpochMilli() - s) / 60_000f
                if (mins < 3f || mins > 600f) return@mapNotNull null
                val name = exerciseName(r.exerciseType)
                WorkoutEntry(id = "hc:" + r.metadata.id, personId = me, timeMillis = s, exerciseId = name, minutes = (mins * 10).roundToInt() / 10f,
                    kcal = Nutrition.exerciseKcal(Health.metFor(r.exerciseType, name), mins, kg))
            }
        }, emptyList())

        val weight = if (!has("READ_WEIGHT")) null else safe({
            read(m, android.health.connect.datatypes.WeightRecord::class.java, start, end).maxByOrNull { it.time }?.let { r ->
                WeightEntry(id = "hc:" + r.metadata.id, personId = me, timeMillis = r.time.toEpochMilli(), kg = ((r.weight.inGrams / 100.0).roundToInt() / 10f))
            }
        }, null)
        return Health.Result(sleep, stepDays, workouts, weight, failed)
    }
}
