package com.raiyan.caltrack.engine

import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import com.raiyan.caltrack.data.FoodDb
import com.raiyan.caltrack.data.MealType
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.Executors
import kotlin.math.roundToInt

/**
 * All app state in memory, persisted as one JSON file (filesDir/caltrack.json).
 * Mutate on the main thread only; each change notifies listeners synchronously (screens coalesce to one refresh per
 * frame, see bindStore), then (debounced ~400 ms) writes a JSON snapshot on a background executor, refreshes the widget prefs and broadcasts WIDGET_REFRESH.
 * Before init() it works purely in memory (handy for JVM tests).
 */
object Store {

    const val FILE_NAME = "caltrack.json"
    const val WIDGET_PREFS = "caltrack_widget"
    const val ACTION_WIDGET_REFRESH = "com.raiyan.caltrack.WIDGET_REFRESH"

    private var appContext: Context? = null
    private val io by lazy { Executors.newSingleThreadExecutor { r -> Thread(r, "caltrack-store").apply { isDaemon = true } } }
    private val main by lazy { Handler(Looper.getMainLooper()) }
    private val listeners = ArrayList<() -> Unit>()
    private val flushRunnable = Runnable { flushNow() }

    private val _people = Person.defaults().toMutableList()
    private val _log = ArrayList<LogEntry>()
    private val _water = ArrayList<WaterEntry>()
    private val _workouts = ArrayList<WorkoutEntry>()
    private val _weights = ArrayList<WeightEntry>()
    private val _expenses = ArrayList<Expense>()
    private val _plan = ArrayList<PlanSlot>()
    private val _groceries = ArrayList<GroceryItem>()
    private val _goals = ArrayList<Goal>()
    val goals: List<Goal> get() = _goals
    private val _cookOffs = ArrayList<CookOff>()
    val cookOffs: List<CookOff> get() = _cookOffs
    private val _nudges = ArrayList<Nudge>()
    /** Nudges sent and received (the newest [Nudges.KEEP]), oldest first. Use [Nudges] to read them. */
    val nudges: List<Nudge> get() = _nudges

    private val _sleep = ArrayList<SleepEntry>()
    /** Sleep sessions for both people (the partner's are read-only here), oldest first. See [Sleep]. */
    val sleep: List<SleepEntry> get() = _sleep
    private val _steps = ArrayList<StepsDay>()
    /** Daily steps (and average heart rate) imported from Health Connect, per person. */
    val steps: List<StepsDay> get() = _steps
    /** This phone's person's sleep goal, minutes. */
    var sleepGoalMin = Sleep.DEFAULT_GOAL_MIN; private set
    fun setSleepGoal(min: Int) { val v = min.coerceIn(240, 720); if (v != sleepGoalMin) { sleepGoalMin = v; changed() } }

    private val _todos = ArrayList<TodoItem>()
    /** To-dos: this phone's person's list, the partner's (read-only, synced wholesale) and the shared day plan, tombstones included. See [Todos]. */
    val todos: List<TodoItem> get() = _todos

    var settings = Settings(); private set
    val people: List<Person> get() = _people
    val log: List<LogEntry> get() = _log
    val water: List<WaterEntry> get() = _water
    val workouts: List<WorkoutEntry> get() = _workouts
    val weights: List<WeightEntry> get() = _weights
    val expenses: List<Expense> get() = _expenses
    val plan: List<PlanSlot> get() = _plan
    /** The grocery list as the screens show it (removed lines left out). */
    val groceries: List<GroceryItem> get() = _groceries.filter { !it.deleted }
    /** Every grocery line, removed ones (tombstones) included: what the sync sends and merges. */
    val groceryState: List<GroceryItem> get() = _groceries

    val isInitialized: Boolean get() = appContext != null
    /** The application context once [init] ran (for engine code that may run before an Activity exists). */
    fun appContextOrNull(): Context? = appContext

    /** One-time: adds Raiyan's okra dislikes to profiles saved before they existed. Health conditions are only ever entered on the phone. */
    private var migratedV2 = false

    internal fun migrateV2() {
        for (p in _people) when (p.id) {
            "raiyan" -> p.dislikes = p.dislikes + Person.RAIYAN_DISLIKES
        }
    }

    /** One-time (1.3.2), on each phone for its own person only: one cheat day and one cheat-meal day; Raiyan's eating
     *  window covers breakfast and lunch, fasting through snack and dinner (as he asked). Changeable in Profiles. */
    private var migratedV3 = false
    internal fun migrateV3() {
        val me = _people.firstOrNull { it.id == com.raiyan.caltrack.Flavor.ME } ?: return
        me.cheatDays = me.cheatDays.minOrNull()?.let { setOf(it) } ?: setOf(5)          // Friday unless one was picked
        if (me.cheatMealDays.isEmpty() || me.cheatMealDays.any { it in me.cheatDays })
            me.cheatMealDays = setOf(if (me.cheatDays.first() == 2) 3 else 2)            // Tuesday (Wednesday if Tuesday is the cheat day)
        else me.cheatMealDays = setOf(me.cheatMealDays.min())
        if (me.id == "raiyan") { me.fastEnabled = true; me.eatStartHour = 8; me.eatEndHour = 15 }
    }

    // ---------- lifecycle ----------

    /** Loads synchronously (one small file) so the first frame has data. Safe to call repeatedly. */
    fun init(context: Context) {
        if (appContext != null) return
        val ctx = context.applicationContext ?: context
        val f = File(ctx.filesDir, FILE_NAME)
        if (f.exists()) runCatching { load(JSONObject(f.readText())) } else settings.activePersonId = com.raiyan.caltrack.Flavor.ME
        appContext = ctx
        if (!migratedV2) { runCatching { migrateV2() }; migratedV2 = true; changed() }
        if (!migratedV3) { runCatching { migrateV3() }; migratedV3 = true; changed() }
        runCatching { settings.use24h = android.text.format.DateFormat.is24HourFormat(ctx) }
        // Warm the food-matching caches for every profile off the main thread (first suggestions, search, plan, widget).
        val copies = _people.map { it.copy() }
        Thread({ runCatching { android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND) }
            copies.forEach { p -> runCatching { Diet.warm(p) } } }, "caltrack-warm").apply { isDaemon = true }.start()
        // The widget can wait until the first frame is drawn (it runs the coach for both people).
        main.postDelayed({ widgetWhenWarm(0) }, 1500L)
    }

    /** Writes the widget once the coach's caches are warm (MainActivity warms them in the background), max ~10 s. */
    private fun widgetWhenWarm(tries: Int) {
        if (tries < 8 && _people.any { !Diet.isWarm(it) }) main.postDelayed({ widgetWhenWarm(tries + 1) }, 1000L) else writeWidget()
    }

    fun addListener(l: () -> Unit) { if (l !in listeners) listeners.add(l) }
    fun removeListener(l: () -> Unit) { listeners.remove(l) }

    /** Bumped on every change; screens compare it to skip refreshes when nothing changed. */
    @Volatile var version = 0L; private set
    private var batchDepth = 0
    private var batchDirty = false

    /** Runs [block] (main thread) and notifies listeners once at the end, however many changes it makes. */
    fun <T> batch(block: () -> T): T {
        batchDepth++
        try { return block() } finally {
            batchDepth--
            if (batchDepth == 0 && batchDirty) { batchDirty = false; changed() }
        }
    }

    /** Call after mutating any object in place. */
    fun changed() {
        version++
        if (batchDepth > 0) { batchDirty = true; return }
        listeners.toList().forEach { runCatching { it() } }
        if (appContext == null) return
        main.removeCallbacks(flushRunnable)
        main.postDelayed(flushRunnable, 400)
    }

    private val writeLock = Any()
    private fun writeFile(ctx: Context, json: JSONObject) = synchronized(writeLock) {
        val bytes = json.toString().toByteArray(Charsets.UTF_8)
        val dir = ctx.filesDir
        val tmp = File(dir, "$FILE_NAME.tmp")
        tmp.outputStream().use { it.write(bytes); it.fd.sync() }
        if (!tmp.renameTo(File(dir, FILE_NAME))) { File(dir, FILE_NAME).delete(); tmp.renameTo(File(dir, FILE_NAME)) }
    }

    /**
     * Persist + widget refresh now (coalesced saves end here too). Main thread. The in-memory model is copied into a
     * JSON tree here (cheap); turning it into text and writing the file happen on the store thread.
     */
    fun flushNow() {
        val ctx = appContext ?: return
        main.removeCallbacks(flushRunnable)
        // Never let one odd value (e.g. a NaN from somewhere) crash the app: skip this write, keep the last good file.
        val snapshot = runCatching { toJson() }.getOrNull()
        if (snapshot != null) io.execute { runCatching { writeFile(ctx, snapshot) } }
        writeWidget()
    }

    /** Synchronous save on the calling thread (crash handler): the process may be gone before the store thread runs. */
    fun flushBlocking() {
        val ctx = appContext ?: return
        runCatching { main.removeCallbacks(flushRunnable) }
        runCatching { writeFile(ctx, toJson()) }
    }

    /** Rewrites the widget's SharedPreferences and pings TodayWidget. Also call on day change / boot. */
    fun refreshWidget() = writeWidget()

    private fun writeWidget() { runCatching { writeWidgetUnsafe() } }

    private fun writeWidgetUnsafe() {
        val ctx = appContext ?: return
        val day = Dates.today(); val now = System.currentTimeMillis()
        val ed = ctx.getSharedPreferences(WIDGET_PREFS, Context.MODE_PRIVATE).edit()
        ed.putString("active", com.raiyan.caltrack.Flavor.ME).putLong("day", day).putLong("updated", now)
        ed.putString("people", _people.joinToString(",") { it.id })
        ed.putString("currency", settings.currencySymbol)
        ed.putBoolean("use24h", settings.use24h)
        for (p in _people) {
            val t = totalsFor(p.id, day)
            val next = runCatching { Coach.suggestions(p, now).firstOrNull() }.getOrNull()
            ed.putString("${p.id}_name", p.name)
            ed.putInt("${p.id}_color", p.colorIndex)
            ed.putInt("${p.id}_kcal", t.kcal)
            ed.putInt("${p.id}_target", Nutrition.targetKcal(p))
            ed.putInt("${p.id}_water", t.waterMl)
            ed.putInt("${p.id}_water_goal", Nutrition.waterGoalMl(p))
            ed.putInt("${p.id}_protein", t.protein.roundToInt())
            ed.putInt("${p.id}_protein_target", Nutrition.proteinTargetG(p))
            ed.putInt("${p.id}_workout_kcal", t.workoutKcal)
            ed.putString("${p.id}_next", next?.title ?: "")
            ed.putString("${p.id}_next_emoji", next?.emoji ?: "")
            ed.putString("${p.id}_next_when", next?.whenLabel ?: "")
            val fast = runCatching { Fasting.state(p, now) }.getOrNull()
            ed.putLong("${p.id}_fast_until", if (fast != null && fast.fasting) fast.until else 0L)
        }
        ed.apply()
        runCatching { ctx.sendBroadcast(Intent(ACTION_WIDGET_REFRESH).setPackage(ctx.packageName)) }
    }

    // ---------- people & settings ----------

    fun person(id: String): Person = _people.firstOrNull { it.id == id } ?: _people.first()
    val activePerson: Person get() = person(settings.activePersonId)
    fun partnerOf(id: String): Person? = _people.firstOrNull { it.id != id }

    fun updatePerson(p: Person) {
        val i = _people.indexOfFirst { it.id == p.id }
        if (i >= 0) _people[i] = p else _people.add(p)
        changed()
    }

    fun updateSettings(s: Settings) { settings = s; changed() }
    fun setActivePerson(id: String) { settings.activePersonId = id; changed() }

    // ---------- generic list helpers ----------

    private inline fun <T> upsert(list: MutableList<T>, item: T, same: (T) -> Boolean) {
        val i = list.indexOfFirst(same)
        if (i >= 0) list[i] = item else list.add(item)
        changed()
    }

    fun addLog(e: LogEntry) { _log.add(e); changed() }
    fun updateLog(e: LogEntry) = upsert(_log, e) { it.id == e.id }
    fun removeLog(id: String) { if (_log.removeAll { it.id == id }) changed() }

    fun addWater(personId: String, ml: Int, timeMillis: Long = System.currentTimeMillis()): WaterEntry =
        WaterEntry(personId = personId, timeMillis = timeMillis, ml = ml).also { _water.add(it); changed() }
    fun addWater(e: WaterEntry) { _water.add(e); changed() }
    fun updateWater(e: WaterEntry) = upsert(_water, e) { it.id == e.id }
    fun removeWater(id: String) { if (_water.removeAll { it.id == id }) changed() }
    /** Undo the most recent glass today. */
    fun undoLastWater(personId: String) {
        val today = Dates.today()
        _water.filter { it.personId == personId && Dates.epochDay(it.timeMillis) == today }.maxByOrNull { it.timeMillis }?.let { removeWater(it.id) }
    }

    fun addWorkout(e: WorkoutEntry) { _workouts.add(e); changed() }
    fun updateWorkout(e: WorkoutEntry) = upsert(_workouts, e) { it.id == e.id }
    fun removeWorkout(id: String) { if (_workouts.removeAll { it.id == id }) changed() }

    /** Also updates the person's current weight when it's the newest entry. */
    fun addWeight(e: WeightEntry) {
        _weights.add(e)
        val newest = _weights.filter { it.personId == e.personId }.maxByOrNull { it.timeMillis }
        if (newest?.id == e.id) _people.firstOrNull { it.id == e.personId }?.weightKg = e.kg
        changed()
    }
    fun updateWeight(e: WeightEntry) = upsert(_weights, e) { it.id == e.id }
    fun removeWeight(id: String) { if (_weights.removeAll { it.id == id }) changed() }

    fun addExpense(e: Expense) { _expenses.add(e); changed() }
    fun updateExpense(e: Expense) = upsert(_expenses, e) { it.id == e.id }
    fun removeExpense(id: String) { if (_expenses.removeAll { it.id == id }) changed() }

    /** Replace every slot in [fromDay, fromDay+days) with [slots]. */
    fun setPlan(slots: List<PlanSlot>, fromDay: Long = slots.minOfOrNull { it.epochDay } ?: Dates.today(), days: Int = 7) {
        _plan.removeAll { it.epochDay in fromDay until fromDay + days }
        _plan.addAll(slots); _plan.sortWith(compareBy<PlanSlot> { it.epochDay }.thenBy { it.meal.ordinal })
        changed()
    }
    fun updateSlot(s: PlanSlot) = upsert(_plan, s) { it.id == s.id }
    fun removeSlot(id: String) { if (_plan.removeAll { it.id == id }) changed() }
    fun planFor(epochDay: Long): List<PlanSlot> = _plan.filter { it.epochDay == epochDay }.sortedBy { it.meal.ordinal }
    fun planWeek(fromDay: Long): List<PlanSlot> = _plan.filter { it.epochDay in fromDay until fromDay + 7 }

    // Every change below is stamped (Groceries.stamp) and a removal leaves a tombstone, so the partner's phone merges it
    // line by line instead of one whole list overwriting the other.
    private fun putGroceries(items: List<GroceryItem>) {
        if (items == _groceries) return
        _groceries.clear(); _groceries.addAll(items); changed()
    }
    private fun liveGrocery(key: String) = _groceries.firstOrNull { it.key == key && !it.deleted }

    /** The whole live list becomes [items] (changed lines stamped now, missing ones removed). */
    fun setGroceries(items: List<GroceryItem>) = putGroceries(Groceries.replaceAll(_groceries, items, System.currentTimeMillis()))

    /** Adds a line. One that's already there isn't replaced (its amount and price stay); if it was ticked it's back on the list. */
    fun addGrocery(g: GroceryItem) {
        val name = g.name.trim()
        if (name.isEmpty()) return
        val now = System.currentTimeMillis()
        val live = liveGrocery(g.key)
        if (live != null) { if (live.checked) { live.checked = false; live.updatedAt = Groceries.stamp(live, now); changed() }; return }
        val old = _groceries.firstOrNull { it.key == g.key }
        val item = g.copy(name = name, checked = false, deleted = false, updatedAt = Groceries.stamp(old, now))
        putGroceries(Groceries.sorted(_groceries.filter { it.key != g.key } + item))
    }
    /** Replaces the live line with the same key. */
    fun updateGrocery(g: GroceryItem) {
        val old = liveGrocery(g.key) ?: return
        putGroceries(Groceries.sorted(_groceries.filter { it.key != g.key } + g.copy(deleted = false, updatedAt = Groceries.stamp(old, System.currentTimeMillis()))))
    }
    /**
     * Long-press edit: new name and amount for the line [key]. A new name is a new line (the old one is removed); it
     * then counts as added by hand, so a rebuild from the plan doesn't overwrite it. False when the line is gone.
     */
    fun editGrocery(key: String, name: String, qty: Float): Boolean {
        val old = liveGrocery(key) ?: return false
        val n = name.trim().take(80)
        if (n.isEmpty() || qty.isNaN() || qty.isInfinite() || qty <= 0f) return false
        val now = System.currentTimeMillis()
        val edited = old.copy(name = n, qty = qty.coerceAtMost(100_000f))
        if (edited.key == key) { if (edited != old) putGroceries(Groceries.sorted(_groceries.filter { it.key != key } + edited.copy(updatedAt = Groceries.stamp(old, now)))); return true }
        val other = _groceries.firstOrNull { it.key == edited.key }
        val gone = old.copy(deleted = true, checked = false, updatedAt = Groceries.stamp(old, now))
        putGroceries(Groceries.sorted(_groceries.filter { it.key != key && it.key != edited.key } + gone + edited.copy(fromPlan = false, updatedAt = Groceries.stamp(other, now))))
        return true
    }
    fun toggleGrocery(key: String) {
        liveGrocery(key)?.let { it.checked = !it.checked; it.updatedAt = Groceries.stamp(it, System.currentTimeMillis()); changed() }
    }
    /** Removes a line (a tombstone, so the removal syncs); returns it as it was, for Undo. */
    fun removeGrocery(key: String): GroceryItem? {
        val old = liveGrocery(key) ?: return null
        val was = old.copy()
        old.deleted = true; old.updatedAt = Groceries.stamp(old, System.currentTimeMillis())
        changed(); return was
    }
    /** Undo for [removeGrocery]: the line comes back as it was. */
    fun restoreGrocery(g: GroceryItem) {
        val cur = _groceries.firstOrNull { it.key == g.key }
        if (cur != null && !cur.deleted) return
        putGroceries(Groceries.sorted(_groceries.filter { it.key != g.key } + g.copy(deleted = false, updatedAt = Groceries.stamp(cur, System.currentTimeMillis()))))
    }
    fun clearCheckedGroceries() {
        val now = System.currentTimeMillis()
        var any = false
        for (g in _groceries) if (g.checked && !g.deleted) { g.deleted = true; g.checked = false; g.updatedAt = Groceries.stamp(g, now); any = true }
        if (any) changed()
    }
    /** Sync: the partner's lines (tombstones included) merged into ours, newest change per line wins. */
    fun mergeGroceries(incoming: List<GroceryItem>) = putGroceries(Groceries.merge(_groceries, incoming, System.currentTimeMillis()))

    /** Rebuild the grocery list from the plan from [fromDay] for [days], keeping manual items and ticks. */
    fun rebuildGroceries(fromDay: Long = Dates.today(), days: Int = 7) =
        putGroceries(Groceries.refresh(_groceries, _plan.filter { it.epochDay in fromDay until fromDay + days && !it.cooked }, _people))

    /** Wipes all history (keeps profiles + settings). */
    fun clearHistory() {
        _sleep.clear(); _steps.clear()
        _log.clear(); _water.clear(); _workouts.clear(); _weights.clear(); _expenses.clear(); _plan.clear(); _groceries.clear()
        _cookOffs.clear()
        changed()
    }

    // ---------- sleep & health ----------
    fun addSleep(e: SleepEntry) { if (!Sleep.valid(e.startMillis, e.endMillis)) return; _sleep.add(e); _sleep.sortBy { it.startMillis }; changed() }
    fun removeSleep(id: String) { if (_sleep.removeAll { it.id == id }) changed() }
    fun sleepFor(personId: String): List<SleepEntry> = _sleep.filter { it.personId == personId }
    /** Adds Health Connect sessions that aren't here yet (see [Sleep.newImports]); returns how many were new. */
    fun importSleep(incoming: List<SleepEntry>): Int {
        // A session Samsung Health later extends (same id, new times) replaces the old copy.
        var updated = 0
        for (e in incoming) {
            val i = _sleep.indexOfFirst { it.id == e.id && it.source == "health" }
            if (i >= 0 && (_sleep[i].startMillis != e.startMillis || _sleep[i].endMillis != e.endMillis) && Sleep.valid(e.startMillis, e.endMillis)) { _sleep[i] = e; updated++ }
        }
        if (updated > 0) changed()
        val add = Sleep.newImports(_sleep, incoming)
        if (add.isEmpty()) return 0
        _sleep.addAll(add); _sleep.sortBy { it.startMillis }; changed(); return add.size
    }
    fun importSteps(incoming: List<StepsDay>) { if (incoming.isEmpty()) return; Sleep.upsertSteps(_steps, incoming); while (_steps.size > 800) _steps.removeAt(0); changed() }
    fun stepsFor(personId: String, epochDay: Long): StepsDay? = _steps.firstOrNull { it.personId == personId && it.epochDay == epochDay }
    /** Imported workouts (by id) not already logged; returns how many were new. */
    fun importWorkouts(incoming: List<WorkoutEntry>): Int {
        val ids = _workouts.mapTo(HashSet()) { it.id }
        val add = incoming.filter { it.id !in ids }.distinctBy { it.id }
        if (add.isEmpty()) return 0
        _workouts.addAll(add); changed(); return add.size
    }
    /** An imported weight, added only when it's newer than every weight already logged for that person. */
    fun importWeight(e: WeightEntry): Boolean {
        if (_weights.any { it.id == e.id }) return false
        val newest = _weights.filter { it.personId == e.personId }.maxOfOrNull { it.timeMillis } ?: 0L
        if (e.timeMillis <= newest + 60_000L || e.kg.isNaN() || e.kg !in 20f..400f) return false
        addWeight(e); return true
    }
    /** Sync: the partner's sleep and steps from [fromDay] on, replaced by what their phone sent (null = not sent: keep ours). */
    fun replacePartnerHealth(personId: String, fromDay: Long, sleep: List<SleepEntry>?, steps: List<StepsDay>?) {
        if (sleep != null) Sleep.replaceFor(_sleep, personId, Dates.startMillis(fromDay), sleep)
        if (steps != null) Sleep.replaceSteps(_steps, personId, fromDay, steps)
        if (sleep != null || steps != null) changed()
    }

    // ---------- nudges ----------
    /** Adds nudges (by id; an existing id is replaced), keeps the newest [Nudges.KEEP]. Main thread. */
    fun addNudges(list: List<Nudge>) {
        for (n in list) { val i = _nudges.indexOfFirst { it.id == n.id }; if (i >= 0) _nudges[i] = n else _nudges.add(n) }
        _nudges.sortBy { it.at }
        while (_nudges.size > Nudges.KEEP) _nudges.removeAt(0)
        changed()
    }

    // ---------- queries ----------

    fun entriesFor(personId: String, epochDay: Long): List<LogEntry> =
        _log.filter { it.personId == personId && Dates.epochDay(it.timeMillis) == epochDay }.sortedBy { it.timeMillis }

    fun entriesFor(personId: String, epochDay: Long, meal: MealType): List<LogEntry> = entriesFor(personId, epochDay).filter { it.meal == meal }

    fun waterFor(personId: String, epochDay: Long): List<WaterEntry> =
        _water.filter { it.personId == personId && Dates.epochDay(it.timeMillis) == epochDay }.sortedBy { it.timeMillis }

    fun workoutsFor(personId: String, epochDay: Long): List<WorkoutEntry> =
        _workouts.filter { it.personId == personId && Dates.epochDay(it.timeMillis) == epochDay }.sortedBy { it.timeMillis }

    fun weightsFor(personId: String): List<WeightEntry> = _weights.filter { it.personId == personId }.sortedBy { it.timeMillis }

    fun totalsFor(personId: String, epochDay: Long): DayTotals {
        val e = entriesFor(personId, epochDay)
        return DayTotals(
            kcal = e.sumOf { it.kcal },
            protein = e.fold(0f) { a, x -> a + x.protein }, carbs = e.fold(0f) { a, x -> a + x.carbs },
            fat = e.fold(0f) { a, x -> a + x.fat }, fiber = e.fold(0f) { a, x -> a + x.fiber },
            waterMl = waterFor(personId, epochDay).sumOf { it.ml },
            workoutKcal = workoutsFor(personId, epochDay).sumOf { it.kcal },
            spendBdt = e.filter { Budget.countsAsSpend(it) }.sumOf { it.priceBdt }
        )
    }

    /** Distinct foods (by foodId, else name), most recent first — use as one-tap re-log templates. */
    fun recentFoods(personId: String, limit: Int = 12): List<LogEntry> =
        _log.filter { it.personId == personId }.sortedByDescending { it.timeMillis }
            .distinctBy { it.foodId ?: it.name.lowercase() }.take(limit)

    /** Most-logged foods in the last [days] days, most frequent first (ties: most recent). */
    fun frequentFoods(personId: String, limit: Int = 12, days: Int = 30): List<LogEntry> {
        val since = Dates.today() - days
        return _log.filter { it.personId == personId && Dates.epochDay(it.timeMillis) >= since }
            .groupBy { it.foodId ?: it.name.lowercase() }.values
            .sortedWith(compareByDescending<List<LogEntry>> { it.size }.thenByDescending { g -> g.maxOf { it.timeMillis } })
            .map { g -> g.maxByOrNull { it.timeMillis }!! }.take(limit)
    }

    /** Mean logged kcal over the last [days] days that have any log (null if < 7 such days). */
    fun avgIntake(personId: String, days: Int = 21): Double? {
        val since = Dates.today() - days
        val byDay = _log.filter { it.personId == personId && Dates.epochDay(it.timeMillis) in since until Dates.today() }
            .groupBy { Dates.epochDay(it.timeMillis) }
        if (byDay.size < 7) return null
        return byDay.values.map { d -> d.sumOf { it.kcal } }.average()
    }

    fun adaptiveFor(p: Person): Adaptive? = Nutrition.adaptiveTarget(p, weightsFor(p.id), avgIntake(p.id))

    /** Consecutive days up to today (or yesterday) with at least one food log. */
    fun streak(personId: String): Int {
        val days = _log.filter { it.personId == personId }.map { Dates.epochDay(it.timeMillis) }.toHashSet()
        var d = Dates.today(); if (d !in days) d -= 1
        var n = 0
        while (d in days) { n++; d-- }
        return n
    }

    // ---------- JSON ----------

    fun toJson(): JSONObject = JSONObject()
        .put("v", 1)
        .put("migratedV2", migratedV2).put("migratedV3", migratedV3)
        .put("settings", settings.toJson())
        .put("people", JSONArray().also { a -> _people.forEach { a.put(it.toJson()) } })
        .put("log", JSONArray().also { a -> _log.forEach { a.put(it.toJson()) } })
        .put("water", JSONArray().also { a -> _water.forEach { a.put(it.toJson()) } })
        .put("workouts", JSONArray().also { a -> _workouts.forEach { a.put(it.toJson()) } })
        .put("weights", JSONArray().also { a -> _weights.forEach { a.put(it.toJson()) } })
        .put("expenses", JSONArray().also { a -> _expenses.forEach { a.put(it.toJson()) } })
        .put("plan", JSONArray().also { a -> _plan.forEach { a.put(it.toJson()) } })
        .put("groceries", JSONArray().also { a -> _groceries.forEach { a.put(it.toJson()) } })
        .put("goals", JSONArray().also { a -> _goals.forEach { a.put(it.toJson()) } })
        .put("cookOffs", JSONArray().also { a -> _cookOffs.forEach { a.put(it.toJson()) } })
        .put("nudges", JSONArray().also { a -> _nudges.forEach { n -> runCatching { a.put(n.toJson()) } } })
        .put("sleep", JSONArray().also { a -> _sleep.forEach { a.put(it.toJson()) } })
        .put("steps", JSONArray().also { a -> _steps.forEach { a.put(it.toJson()) } })
        .put("sleepGoalMin", sleepGoalMin)
        .put("todos", JSONArray().also { a -> _todos.forEach { t -> runCatching { a.put(t.toJson()) } } })

    private fun load(o: JSONObject) {
        version++
        migratedV2 = o.optBoolean("migratedV2", false)
        migratedV3 = o.optBoolean("migratedV3", false)
        o.optJSONObject("settings")?.let { settings = Settings.fromJson(it) }
        val ppl = o.optJSONArray("people").mapObjects { Person.fromJson(it) }
        if (ppl.isNotEmpty()) { _people.clear(); _people.addAll(ppl) }
        _log.clear(); _log.addAll(o.optJSONArray("log").mapObjects { LogEntry.fromJson(it) })
        _water.clear(); _water.addAll(o.optJSONArray("water").mapObjects { WaterEntry.fromJson(it) })
        _workouts.clear(); _workouts.addAll(o.optJSONArray("workouts").mapObjects { WorkoutEntry.fromJson(it) })
        _weights.clear(); _weights.addAll(o.optJSONArray("weights").mapObjects { WeightEntry.fromJson(it) })
        _expenses.clear(); _expenses.addAll(o.optJSONArray("expenses").mapObjects { Expense.fromJson(it) })
        _plan.clear(); _plan.addAll(o.optJSONArray("plan").mapObjects { PlanSlot.fromJson(it) })
        _groceries.clear(); _groceries.addAll(o.optJSONArray("groceries").mapObjects { GroceryItem.fromJson(it) })
        _goals.clear(); _goals.addAll(o.optJSONArray("goals").mapObjects { Goal.fromJson(it) }.filterNotNull())
        _cookOffs.clear(); _cookOffs.addAll(o.optJSONArray("cookOffs").mapObjects { CookOff.fromJson(it) }.distinctBy { it.id })
        _sleep.clear(); _sleep.addAll(o.optJSONArray("sleep").mapObjects { SleepEntry.fromJson(it) }.filter { Sleep.valid(it.startMillis, it.endMillis) }.distinctBy { it.id }.sortedBy { it.startMillis })
        _steps.clear(); _steps.addAll(o.optJSONArray("steps").mapObjects { StepsDay.fromJson(it) }.sortedBy { it.epochDay })
        sleepGoalMin = o.optInt("sleepGoalMin", Sleep.DEFAULT_GOAL_MIN).coerceIn(240, 720)
        _todos.clear(); _todos.addAll(o.optJSONArray("todos").mapObjects { TodoItem.fromJson(it) }.filterNotNull().distinctBy { it.id })
        _nudges.clear(); _nudges.addAll(o.optJSONArray("nudges").mapObjects { Nudge.fromJson(it) }.filterNotNull().distinctBy { it.id }.sortedBy { it.at }.takeLast(Nudges.KEEP))
    }

    // ---------- to-dos ----------
    private val todoReschedule = Runnable { appContext?.let { runCatching { Reminders.reschedule(it) } } }
    private fun todosChanged() {
        changed()
        if (appContext != null) runCatching { main.removeCallbacks(todoReschedule); main.postDelayed(todoReschedule, 800L) }
    }
    /** This phone may change its own person's list and the shared one, never the partner's. */
    private fun canEdit(list: String) = list == com.raiyan.caltrack.Flavor.ME || list == Todos.SHARED
    fun todo(id: String): TodoItem? = _todos.firstOrNull { it.id == id && !it.deleted }
    fun addTodo(t: TodoItem) {
        if (!canEdit(t.list) || t.title.isBlank()) return
        _todos.removeAll { it.id == t.id }
        _todos.add(t.copy(title = t.title.trim().take(Todos.MAX_TITLE), by = t.by.ifEmpty { com.raiyan.caltrack.Flavor.ME }, updatedAt = System.currentTimeMillis()))
        todosChanged()
    }
    /** Replaces the item with the same id (stamped now, so it wins the shared merge). */
    fun updateTodo(t: TodoItem) {
        val i = _todos.indexOfFirst { it.id == t.id }
        if (i < 0 || !canEdit(_todos[i].list) || t.list != _todos[i].list) return
        _todos[i] = t.copy(updatedAt = maxOf(System.currentTimeMillis(), _todos[i].updatedAt + 1)); todosChanged()
    }
    /**
     * The edit sheet's Save: applies the new words, day and time to the item as it is now (a tick or edit that synced in
     * while the sheet was open is kept). False when it's gone or can't be edited here.
     */
    fun editTodo(id: String, title: String, note: String, epochDay: Long?, timeMinutes: Int?): Boolean {
        val t = todo(id) ?: return false
        val clean = title.trim().take(Todos.MAX_TITLE)
        if (clean.isEmpty() || !canEdit(t.list)) return false
        updateTodo(t.copy(title = clean, note = note.trim().take(Todos.MAX_NOTE), epochDay = epochDay,
            timeMinutes = if (epochDay != null) timeMinutes?.coerceIn(0, 1439) else null))
        return true
    }
    fun toggleTodo(id: String) {
        val t = todo(id) ?: return
        updateTodo(t.copy(done = !t.done, doneBy = if (t.done) null else com.raiyan.caltrack.Flavor.ME))
    }
    /** Tombstones it (so the delete syncs); returns the item as it was, for Undo. */
    fun deleteTodo(id: String): TodoItem? {
        val t = todo(id) ?: return null
        if (!canEdit(t.list)) return null
        updateTodo(t.copy(deleted = true)); return t
    }
    fun restoreTodo(t: TodoItem) {
        val i = _todos.indexOfFirst { it.id == t.id }
        if (i < 0) addTodo(t) else updateTodo(t.copy(deleted = false))
    }
    /** Sync: the partner's own list as their phone sent it (null = older app: keep ours). */
    fun replacePartnerTodos(partnerId: String, incoming: List<TodoItem>?) {
        if (incoming == null) return
        val next = Todos.replacePartner(_todos, partnerId, incoming)
        _todos.clear(); _todos.addAll(next); todosChanged()
    }
    /** Sync: shared items merged by updatedAt (null = older app: keep ours). */
    fun mergeSharedTodos(incoming: List<TodoItem>?) {
        if (incoming == null) return
        val shared = Todos.mergeShared(_todos.filter { it.list == Todos.SHARED }, incoming, System.currentTimeMillis())
        val own = Todos.prune(_todos.filter { it.list != Todos.SHARED }, System.currentTimeMillis())
        _todos.clear(); _todos.addAll(own); _todos.addAll(shared); todosChanged()
    }

    // ---------- goals ----------
    fun addGoal(g: Goal) { _goals.add(g); changed() }
    fun removeGoal(id: String) { if (_goals.removeAll { it.id == id }) changed() }

    // ---------- cook-offs ----------
    fun addCookOff(c: CookOff) = upsert(_cookOffs, c) { it.id == c.id }
    /** Insert or replace by id (one cook-off per day). */
    fun updateCookOff(c: CookOff) = upsert(_cookOffs, c) { it.id == c.id }
    fun removeCookOff(id: String) { if (_cookOffs.removeAll { it.id == id }) changed() }

    /**
     * Sync: the partner's own fields (dish and the rating they gave) for each day they sent, merged into the matching
     * day's cook-off (created if missing). This phone's fields are never touched.
     */
    fun mergePartnerCookOffs(partnerId: String, fromDay: Long, incoming: List<CookOff>) {
        val byDay = incoming.associateBy { it.epochDay }
        val days = (byDay.keys + _cookOffs.filter { it.epochDay >= fromDay }.map { it.epochDay }).toSet()
        for (day in days) {
            val inc = byDay[day]
            val existing = _cookOffs.firstOrNull { it.epochDay == day }
            if (existing == null && inc == null) continue
            val c = existing ?: CookOff(day).also { _cookOffs.add(it) }
            val dish = inc?.dishes?.get(partnerId); val rating = inc?.ratings?.get(partnerId)
            if (dish != null) c.dishes[partnerId] = dish else c.dishes.remove(partnerId)
            if (rating != null) c.ratings[partnerId] = rating else c.ratings.remove(partnerId)
            if (c.dishes.isEmpty() && c.ratings.isEmpty()) _cookOffs.remove(c)
        }
        _cookOffs.sortBy { it.epochDay }
        changed()
    }

    // ---------- sync: replace what the partner's phone owns ----------
    /**
     * Replace the partner's entries from [fromDay] on with what their phone sent. A null list means their app didn't
     * send that kind (an older version): ours is kept as it is.
     */
    fun replacePartnerData(personId: String, fromDay: Long, log: List<LogEntry>?, water: List<WaterEntry>?, workouts: List<WorkoutEntry>?,
                           weights: List<WeightEntry>?, profile: Person?, goals: List<Goal>?, expenses: List<Expense>?, expensePrefix: String) {
        val from = Dates.startMillis(fromDay)
        if (log != null) { _log.removeAll { it.personId == personId && it.timeMillis >= from }; _log.addAll(log.filter { it.personId == personId && it.timeMillis >= from }) }
        if (water != null) { _water.removeAll { it.personId == personId && it.timeMillis >= from }; _water.addAll(water.filter { it.personId == personId && it.timeMillis >= from }) }
        if (workouts != null) { _workouts.removeAll { it.personId == personId && it.timeMillis >= from }; _workouts.addAll(workouts.filter { it.personId == personId && it.timeMillis >= from }) }
        if (weights != null) { _weights.removeAll { it.personId == personId && it.timeMillis >= from }; _weights.addAll(weights.filter { it.personId == personId && it.timeMillis >= from }) }
        if (expenses != null) { _expenses.removeAll { it.id.startsWith(expensePrefix) && it.timeMillis >= from }; _expenses.addAll(expenses.filter { it.id.startsWith(expensePrefix) && it.timeMillis >= from }) }
        if (goals != null) { _goals.removeAll { it.id.startsWith("$personId:") }; _goals.addAll(goals.filter { it.id.startsWith("$personId:") }) }
        if (profile != null) {
            val i = _people.indexOfFirst { it.id == personId }
            if (i >= 0) _people[i] = profile.copy(colorIndex = _people[i].colorIndex) else _people.add(profile)
        }
        changed()
    }
    fun replacePlanAll(slots: List<PlanSlot>) { _plan.clear(); _plan.addAll(slots); _plan.sortWith(compareBy<PlanSlot> { it.epochDay }.thenBy { it.meal.ordinal }); changed() }

    // ---------- demo ----------

    /** Adds ~10 days of plausible history for every person so charts can be previewed. Not called automatically. */
    fun seedDemoIfEmpty(): Boolean {
        if (_log.isNotEmpty() || _water.isNotEmpty()) return false
        val rnd = java.util.Random(42)
        val today = Dates.today()
        val byMeal = mapOf(
            MealType.BREAKFAST to listOf("ruti", "paratha", "boiled_egg", "omelette", "oats_milk", "chira_doi", "khichuri", "banana"),
            MealType.LUNCH to listOf("plain_rice", "masoor_dal_thin", "rui_curry", "chicken_curry", "mixed_sabji", "lal_shak", "khichuri"),
            MealType.SNACK to listOf("banana", "guava", "apple", "jhalmuri", "milk_tea", "peanuts", "doi_plain", "singara"),
            MealType.DINNER to listOf("plain_rice", "ruti", "masoor_dal_thin", "chicken_curry", "pangas_curry", "egg_curry", "mixed_sabji")
        )
        fun foodsFor(p: Person, meal: MealType) = byMeal.getValue(meal).mapNotNull { FoodDb.byId(it) }.filter { Diet.fitsFood(it, p) }
            .ifEmpty { FoodDb.foods.filter { Diet.fitsFood(it, p) && it.kcal in 80..450 } }
        for (d in 10 downTo 0) {
            val day = today - d
            for (p in _people) {
                for (meal in MealType.values()) {
                    if (d == 0 && meal.hour > 13) continue
                    if (meal == MealType.SNACK && rnd.nextInt(3) == 0) continue
                    val pool = foodsFor(p, meal)
                    val picks = if (meal == MealType.SNACK) 1 else 2
                    repeat(picks) {
                        val f = pool[rnd.nextInt(pool.size)]
                        val est = Estimate.forFood(f, null, listOf(0.75f, 1f, 1f, 1.25f)[rnd.nextInt(4)], rnd.nextInt(3))
                        val t = Dates.at(day, meal.hour, rnd.nextInt(50))
                        val outside = meal == MealType.SNACK && rnd.nextBoolean()
                        _log.add(Estimate.toLogEntry(f, est, p.id, meal, t).copy(bought = outside))
                    }
                }
                val glasses = if (d == 0) 3 else 5 + rnd.nextInt(5)
                for (g in 0 until glasses) _water.add(WaterEntry(personId = p.id, timeMillis = Dates.at(day, 8 + g * 14 / glasses, rnd.nextInt(59)), ml = 250))
                if (d % 2 == 0 && d > 0) {
                    val items = Routine.today(p, day)
                    val mins = Routine.minutes(items).toFloat()
                    _workouts.add(WorkoutEntry(personId = p.id, timeMillis = Dates.at(day, 18, 30), exerciseId = items.getOrNull(1)?.exerciseId ?: "squat",
                        minutes = mins, kcal = Routine.kcal(items, p.weightKg)))
                }
                val trend = if (Nutrition.isLosing(p)) 0.07f else 0f
                _weights.add(WeightEntry(personId = p.id, timeMillis = Dates.at(day, 7, 15),
                    kg = ((p.weightKg + d * trend + (rnd.nextFloat() - 0.5f) * 0.4f) * 10).roundToInt() / 10f))
            }
            if (d % 3 == 1) _expenses.add(Expense(timeMillis = Dates.at(day, 10), amountBdt = 1200 + rnd.nextInt(9) * 100, label = "Bazaar run", category = "groceries"))
            if (d % 4 == 2) _expenses.add(Expense(timeMillis = Dates.at(day, 21), amountBdt = 600 + rnd.nextInt(6) * 100, label = "Dinner out", category = "eating_out"))
        }
        changed()
        return true
    }
}
