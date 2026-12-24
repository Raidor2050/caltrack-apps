package com.raiyan.caltrack

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import android.view.Gravity
import android.widget.FrameLayout
import com.raiyan.caltrack.engine.Store
import com.raiyan.caltrack.screens.*
import com.raiyan.caltrack.ui.*
import java.io.File

/**
 * Single activity. Four tabs (Today, Plan, Insights, Move) around a centre "+" that opens meal logging.
 * Detail screens are pushed on a [Navigator]; sheets and snacks overlay the window.
 */
class MainActivity : Activity() {
    lateinit var nav: Navigator
    private lateinit var bottom: BottomNav
    private var tab = 0
    private var photoCallback: ((String?) -> Unit)? = null
    private var pendingPhoto: File? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        val t0 = android.os.SystemClock.uptimeMillis()
        super.onCreate(savedInstanceState)
        installCrashLog()
        AnrWatchdog.start(this)
        Store.init(this)
        // (Store.init also starts warming the food-matching caches for both profiles in the background.)
        val tStore = android.os.SystemClock.uptimeMillis()
        Motion.sync(this)
        EdgeToEdge.setup(this)
        val root = FrameLayout(this)
        val content = FrameLayout(this)
        root.addView(content, FrameLayout.LayoutParams(-1, -1))
        nav = Navigator(content)
        bottom = BottomNav(this, listOf(
            NavTab(IconKind.HOME, "Today"), NavTab(IconKind.PLAN, "Plan"),
            NavTab(IconKind.CHART, "Insights"), NavTab(IconKind.RUN, "Move")))
        root.addView(bottom, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))
        root.setOnApplyWindowInsetsListener { v, insets ->
            bottom.setBottomInset(EdgeToEdge.bars(insets).bottom); v.onApplyWindowInsets(insets); insets
        }
        bottom.onSelect = { showTab(it) }
        bottom.onCenter = { LogFlow.openChooser(this) }
        nav.onChange = { bottom.animate().translationY(if (nav.canPop) bottom.height.toFloat() * 1.3f else 0f).setDuration(240).start() }
        setContentView(root)
        // One background under the screens: the window's, in the app colour (no extra full-screen layer in the root).
        window.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(Theme.c(this).bg))
        if (!Store.settings.onboarded) {
            bottom.visibility = android.view.View.GONE
            val afterSetup = {
                bottom.visibility = android.view.View.VISIBLE; showTab(0)
                root.postDelayed({ runCatching { maybeShowTogetherIntro() } }, 700L)
                Unit
            }
            // Setup can't fail: if it can't even be built, mark it done and go straight to Today.
            val ob = runCatching { Onboarding.build(this) { afterSetup() } }.getOrNull()
            if (ob != null) nav.replaceRoot(ob, Transition.NONE)
            else { runCatching { Store.settings.onboarded = true; Store.updateSettings(Store.settings) }; afterSetup() }
        } else {
            showTab(0, first = true)
            handleIntent(intent)
            root.postDelayed({ maybeShowTogetherIntro() }, 900L)
        }
        val tBuilt = android.os.SystemClock.uptimeMillis()
        // First frame's own cost (FrameMetrics): where a cold start's time goes after the screen is built.
        runCatching {
            val fm = object : android.view.Window.OnFrameMetricsAvailableListener {
                override fun onFrameMetricsAvailable(w: android.view.Window, m: android.view.FrameMetrics, dropped: Int) {
                    runCatching { w.removeOnFrameMetricsAvailableListener(this) }
                    fun ms(id: Int) = m.getMetric(id) / 1_000_000
                    val gpu = if (android.os.Build.VERSION.SDK_INT >= 31) " gpu ${ms(android.view.FrameMetrics.GPU_DURATION)}ms" else ""
                    android.util.Log.i("CalTrack", "startup: first frame total ${ms(android.view.FrameMetrics.TOTAL_DURATION)}ms = " +
                        "measure/layout ${ms(android.view.FrameMetrics.LAYOUT_MEASURE_DURATION)} draw ${ms(android.view.FrameMetrics.DRAW_DURATION)} " +
                        "sync ${ms(android.view.FrameMetrics.SYNC_DURATION)} issue ${ms(android.view.FrameMetrics.COMMAND_ISSUE_DURATION)} " +
                        "swap ${ms(android.view.FrameMetrics.SWAP_BUFFERS_DURATION)}$gpu")
                }
            }
            window.addOnFrameMetricsAvailableListener(fm, Bg.main)
        }
        // Startup trace (logcat "CalTrack: startup"): process start → onCreate → store loaded → screen built → first frame.
        root.viewTreeObserver.addOnPreDrawListener(object : android.view.ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean {
                root.viewTreeObserver.removeOnPreDrawListener(this)
                val now = android.os.SystemClock.uptimeMillis()
                android.util.Log.i("CalTrack", "startup: process→onCreate ${t0 - android.os.Process.getStartUptimeMillis()}ms, " +
                    "store ${tStore - t0}ms, build ${tBuilt - tStore}ms, resume+layout ${now - tBuilt}ms")
                return true
            }
        })
        // Everything that isn't needed for the first frame waits until after it (jobs, alarms, network, update check).
        root.post {
            root.postDelayed({
                if (isFinishing) return@postDelayed
                runCatching { com.raiyan.caltrack.engine.Sync.start(this) }
                runCatching { com.raiyan.caltrack.engine.Sync.schedule(this) }
                runCatching { com.raiyan.caltrack.engine.Reminders.reschedule(this) }
                reportLastCrash(); dailyUpdateCheck()
            }, 300L)
        }
    }

    /** Safety net: a view tree rebuilt while a touch is being delivered can make the framework's own
     *  dispatch throw. Drop that one gesture (send a cancel) instead of crashing the app. */
    override fun dispatchTouchEvent(ev: android.view.MotionEvent): Boolean = try { super.dispatchTouchEvent(ev) } catch (e: RuntimeException) {
        if (e !is NullPointerException && e !is IndexOutOfBoundsException && e !is IllegalStateException) throw e
        android.util.Log.w("CalTrack", "touch dispatch recovered", e)
        runCatching { val c = android.view.MotionEvent.obtain(ev); c.action = android.view.MotionEvent.ACTION_CANCEL; super.dispatchTouchEvent(c); c.recycle() }
        true
    }

    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); handleIntent(intent) }

    private fun handleIntent(i: Intent?) {
        if (i == null) return
        when (i.getStringExtra("open")) {
            "log" -> root().post { LogFlow.openChooser(this) }
            "camera" -> root().post { LogFlow.startWithCamera(this) }
            "water" -> root().post { openWater() }
            "todo" -> root().post { runCatching { openTodo() } }
        }
        i.removeExtra("open")
        // reminder notification taps (Reminders.EXTRA_OPEN)
        val open = runCatching { i.getStringExtra(EXTRA_REMINDER_OPEN) }.getOrNull()
        if (open != null) {
            i.removeExtra(EXTRA_REMINDER_OPEN)
            root().post {
                runCatching {
                    when (open) {
                        "water" -> { if (tab != 0) showTab(0); openWater() }
                        "log" -> LogFlow.openChooser(this)
                        "move" -> showTab(3)
                        "fast" -> openFast()
                        com.raiyan.caltrack.engine.UpdateNotifier.OPEN_UPDATES -> openProfiles()
                        com.raiyan.caltrack.engine.Reminders.OPEN_TODO -> openTodo(TodoScreen.MINE)
                        com.raiyan.caltrack.engine.Reminders.OPEN_TODO_SHARED -> openTodo(TodoScreen.TOGETHER)
                    }
                }
            }
        }
        // nudge notification taps (Nudges.EXTRA_NUDGE)
        if (i.hasExtra(com.raiyan.caltrack.engine.Nudges.EXTRA_NUDGE)) {
            val id = runCatching { i.getStringExtra(com.raiyan.caltrack.engine.Nudges.EXTRA_NUDGE) }.getOrNull()
            i.removeExtra(com.raiyan.caltrack.engine.Nudges.EXTRA_NUDGE)
            root().postDelayed({ runCatching { NudgeOverlay.showById(this, id) } }, 250L)
        }
    }

    // ---------- reminders & nudges ----------

    private val nudgeListener: () -> Unit = { if (Store.settings.onboarded) runCatching { NudgeOverlay.showUnseen(this) } }

    private fun togetherPrefs() = getSharedPreferences("together_ui", MODE_PRIVATE)

    private fun notificationsMissing(): Boolean =
        android.os.Build.VERSION.SDK_INT >= 33 &&
            (checkSelfPermission(PERM_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED ||
                runCatching { com.raiyan.caltrack.engine.Reminders.needsPermission(this) }.getOrDefault(false))

    /** Once, after onboarding: a friendly sheet about reminders and nudges, then the notification permission. */
    private fun maybeShowTogetherIntro() {
        if (isFinishing || !Store.settings.onboarded) return
        val prefs = togetherPrefs()
        if (prefs.getBoolean("intro_shown", false)) return
        prefs.edit().putBoolean("intro_shown", true).apply()
        introThisSession = true
        runCatching { showTogetherIntro() }
    }

    private fun showTogetherIntro() {
        val p = Theme.c(this)
        val partnerName = Together.partnerName()
        val col = vcol(this)
        val pip = MascotView(this)
        col.addView(pip, android.widget.LinearLayout.LayoutParams(dp(this, 120), dp(this, 140)).apply { gravity = Gravity.CENTER_HORIZONTAL })
        col.addView(text(this, TextStyle.BODY, p.inkSoft, "Little reminders, and little love notes for $partnerName.").apply { gravity = Gravity.CENTER })
        val q = runCatching { com.raiyan.caltrack.engine.Reminders.prefs(this) }.getOrNull()
        fun hourLabel(h: Int) = runCatching { com.raiyan.caltrack.engine.Dates.clock(h * 60, Store.settings.use24h) }.getOrDefault("$h:00")
        val quiet = if (q != null) "Quiet from ${hourLabel(q.quietStart)} to ${hourLabel(q.quietEnd)}." else "Quiet at night."
        val rows = listOf(
            Triple("💧", "Gentle reminders", "To drink water, eat and move during the day. $quiet"),
            Triple("❤️", "Nudges for $partnerName", "Send an I love you, a water reminder or a hug. It pops up on $partnerName's phone with hearts."),
            Triple("⚙️", "Your choice", "Change or turn them off any time in Profiles.")
        )
        rows.forEachIndexed { i, (e, t, c) ->
            val r = hrow(this).apply { setPadding(0, dp(this@MainActivity, 8), 0, dp(this@MainActivity, 8)) }
            r.addView(emojiBubble(this, e, if (i == 1) p.rose else p.sky))
            val tc = vcol(this).apply { setPadding(dp(this@MainActivity, 12), 0, 0, 0) }
            tc.addView(text(this, TextStyle.BODY_STRONG, p.ink, t))
            tc.addView(text(this, TextStyle.CAPTION, p.inkSoft, c))
            r.addView(tc, android.widget.LinearLayout.LayoutParams(0, -2, 1f))
            col.addView(r, android.widget.LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(this@MainActivity, if (i == 0) 12 else 0) })
        }
        val need = notificationsMissing()
        val go = PrimaryButton(this, if (need) "🔔  Turn on notifications" else "Sounds lovely ❤️", null, p.rose)
        col.addView(go, android.widget.LinearLayout.LayoutParams(-1, dp(this, 56)).apply { topMargin = dp(this@MainActivity, 16) })
        var later: android.widget.TextView? = null
        if (need) {
            later = text(this, TextStyle.BODY_STRONG, p.inkSoft, "Maybe later").apply { gravity = Gravity.CENTER; setPadding(0, dp(this@MainActivity, 14), 0, dp(this@MainActivity, 6)) }
            col.addView(later, android.widget.LinearLayout.LayoutParams(-1, -2))
        }
        val h = Sheet.show(this, col, "Reminders & nudges")
        go.onClick = { h.dismiss(); if (need) root().postDelayed({ requestNotifications() }, 250L) }
        later?.pressable(0.96f) { h.dismiss() }
        pip.postDelayed({ pip.wave() }, 400L)
        col.staggerIn(40L, 60L)
    }

    /** Asks for the notification permission on Android 13+ (Profile's reminders card calls this too). */
    fun requestNotifications() {
        runCatching {
            if (notificationsMissing() && checkSelfPermission(PERM_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                requestPermissions(arrayOf(PERM_NOTIFICATIONS), REQ_NOTIF)
            } else {
                com.raiyan.caltrack.engine.Reminders.reschedule(this)
                Snack.show(this, "Notifications are on", "🔔", 1800L)
            }
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == com.raiyan.caltrack.engine.Health.REQ) { onHealthPermissions(); return }
        if (requestCode != REQ_NOTIF) return
        val ok = grantResults.isNotEmpty() && grantResults[0] == android.content.pm.PackageManager.PERMISSION_GRANTED
        runCatching { com.raiyan.caltrack.engine.Reminders.reschedule(this) }
        if (ok) Snack.show(this, "Reminders and nudges are on", "🔔", 2200L)
        else Snack.show(this, "Notifications are off. You can turn them on in Settings.", "🔕", "Settings") {
            runCatching {
                startActivity(Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, packageName))
            }
        }
    }

    private fun root() = window.decorView

    private fun onHealthPermissions() {
        val h = com.raiyan.caltrack.engine.Health
        val n = h.granted(this).size
        if (n == 0) {
            // Some phones answer the request without showing Health Connect's screen: offer CalTrack's page in Health Connect instead.
            Snack.show(this, "Not connected yet. Turn CalTrack on in Health Connect.", "🌙", "Open") {
                if (!h.openSettings(this)) Snack.show(this, "Open Settings → Health Connect → App permissions → CalTrack", "⚙️")
            }
            return
        }
        Snack.show(this, "Connected. Reading your health data…", "⌚", 1800L)
        Store.changed()   // the Sleep screen's health card switches to "Connected" straight away
        h.refresh(this, force = true) { msg ->
            if (isFinishing) return@refresh
            Store.changed()
            if (msg != null) Snack.show(this, msg, "⌚", 2600L)
            if (h.lastEmpty(this)) Snack.show(this, "Nothing in Health Connect yet. Open Samsung Health or Google Fit → Settings → Health Connect and allow sharing.", "💡", 6000L)
        }
    }

    fun showTab(i: Int, first: Boolean = false) {
        tab = i
        while (nav.canPop) nav.pop(Transition.NONE)
        val v = try {
            when (i) {
                0 -> TodayScreen.build(this)
                1 -> PlanScreen.build(this)
                2 -> InsightsScreen.build(this)
                else -> MoveScreen.build(this)
            }
        } catch (e: Exception) {
            saveCrash(e); errorView()
        }
        nav.replaceRoot(v, if (first) Transition.NONE else Transition.FADE_THROUGH)
        bottom.select(i, animate = !first)
    }

    fun openWater(origin: android.view.View? = null) = nav.push(WaterScreen.build(this), if (origin != null) Transition.CONTAINER else Transition.SHARED_AXIS, origin)
    fun openProfiles() = nav.push(ProfileScreen.build(this))
    fun openFast() = nav.push(FastScreen.build(this))
    /** The to-do lists (segment [TodoScreen.MINE], [TodoScreen.PARTNER] or [TodoScreen.TOGETHER]). */
    fun openTodo(segment: Int = TodoScreen.MINE, origin: android.view.View? = null) =
        nav.push(TodoScreen.build(this, segment), if (origin != null) Transition.CONTAINER else Transition.SHARED_AXIS, origin)
    fun openSleep(origin: android.view.View? = null) = nav.push(SleepScreen.build(this), if (origin != null) Transition.CONTAINER else Transition.SHARED_AXIS, origin)

    /** Once, on a later start than the reminders intro (never during setup): the Health Connect offer (Android 14+). */
    private var introThisSession = false
    private fun maybeOfferHealth() {
        if (isFinishing || !Store.settings.onboarded || introThisSession) return
        if (!togetherPrefs().getBoolean("intro_shown", false)) return
        val h = com.raiyan.caltrack.engine.Health
        if (h.offered(this) || !h.sdkOk()) return
        if (!runCatching { h.available(this) && !h.connected(this) }.getOrDefault(false)) { runCatching { h.markOffered(this) }; return }
        runCatching { HealthOffer.show(this) }
    }

    @Deprecated("Activity back handling for API 26+")
    override fun onBackPressed() {
        if (NudgeOverlay.handleBack(this)) return
        if (Sheet.handleBack(this)) return
        if (nav.handleBack()) return
        if (tab != 0) { showTab(0); return }
        @Suppress("DEPRECATION") super.onBackPressed()
    }

    // ---------- photos ----------

    /** Opens the camera app; the full-size photo is saved in app storage. Callback gets its path, or null. */
    fun takePhoto(cb: (String?) -> Unit) {
        val f = PhotoProvider.newFile(this)
        pendingPhoto = f; photoCallback = cb
        val uri = PhotoProvider.uriFor(this, f)
        val i = Intent(MediaStore.ACTION_IMAGE_CAPTURE).apply {
            putExtra(MediaStore.EXTRA_OUTPUT, uri)
            addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            clipData = android.content.ClipData.newRawUri("photo", uri)
        }
        try { startActivityForResult(i, REQ_CAMERA) } catch (e: Exception) {
            photoCallback = null; Snack.show(this, "No camera app found. Try choosing a photo instead.", "📷"); cb(null)
        }
    }

    /** Lets them choose a photo from the gallery; it's copied into app storage. */
    fun pickPhoto(cb: (String?) -> Unit) {
        photoCallback = cb
        val i = Intent(Intent.ACTION_GET_CONTENT).apply { type = "image/*"; addCategory(Intent.CATEGORY_OPENABLE) }
        try { startActivityForResult(Intent.createChooser(i, "Choose a meal photo"), REQ_PICK) } catch (e: Exception) { photoCallback = null; cb(null) }
    }

    @Deprecated("Activity results for API 26+")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION") super.onActivityResult(requestCode, resultCode, data)
        val cb = photoCallback ?: return
        photoCallback = null
        when (requestCode) {
            // Copying and shrinking the photo happen off the main thread (a 12 MP decode takes a while).
            REQ_CAMERA -> {
                val f = pendingPhoto
                if (resultCode == RESULT_OK && f != null && f.exists() && f.length() > 0)
                    Bg.image(null, { PhotoProvider.downsampleInPlace(f.absolutePath); f.absolutePath }) { if (!isFinishing) cb(it) }
                else { f?.delete(); cb(null) }
            }
            REQ_PICK -> {
                val uri: Uri? = data?.data
                if (resultCode != RESULT_OK || uri == null) { cb(null); return }
                val f = PhotoProvider.newFile(this)
                val cr = contentResolver
                Bg.image(null, {
                    val ok = runCatching { cr.openInputStream(uri)!!.use { inp -> f.outputStream().use { inp.copyTo(it) } } }.isSuccess
                    if (ok) { PhotoProvider.downsampleInPlace(f.absolutePath); f.absolutePath } else { f.delete(); null }
                }) { if (!isFinishing) cb(it) }
            }
        }
    }

    override fun onPause() {
        super.onPause()
        runCatching { com.raiyan.caltrack.engine.Nudges.removeListener(nudgeListener) }
        Store.flushNow()
    }

    override fun onResume() {
        super.onResume()
        runCatching { com.raiyan.caltrack.engine.Nudges.addListener(nudgeListener) }
        if (Store.settings.onboarded) root().postDelayed({ if (!isFinishing) nudgeListener() }, 600L)
        // Health Connect: fresh sleep and steps at most every 30 minutes; the one-time offer on a later start.
        if (Store.settings.onboarded) root().postDelayed({
            if (isFinishing) return@postDelayed
            runCatching { com.raiyan.caltrack.engine.Health.refresh(this) }
            runCatching { maybeOfferHealth() }
        }, 1500L)
        val s = com.raiyan.caltrack.engine.Sync
        window.decorView.postDelayed({
            if (!isFinishing) runCatching { if (s.isPaired(this) && System.currentTimeMillis() - s.lastSent(this) > 120_000) s.syncNow(this) }
        }, 500L)
    }

    fun openGoals() = nav.push(GoalsScreen.build(this))

    // ---------- stability ----------
    private fun crashFile() = File(filesDir, "last_crash.txt")

    private fun saveCrash(e: Throwable) = runCatching {
        val sw = java.io.StringWriter(); e.printStackTrace(java.io.PrintWriter(sw))
        crashFile().writeText("CalTrack ${packageName} ${android.os.Build.MODEL} Android ${android.os.Build.VERSION.RELEASE}\n${java.util.Date()}\n$sw".take(12000))
    }

    /** Keep a note of a crash so the next start can say so (nothing is sent anywhere). */
    private fun installCrashLog() {
        val prev = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e -> saveCrash(e); runCatching { Store.flushBlocking() }; prev?.uncaughtException(t, e) }
    }

    private fun reportLastCrash() {
        val crash = crashFile()
        val anr = AnrWatchdog.file(this)
        val f = if (crash.exists()) crash else if (anr.exists()) anr else return
        val report = runCatching { f.readText() }.getOrDefault("")
        crash.delete(); anr.delete()
        val msg = if (f === crash) "CalTrack closed unexpectedly last time. Sorry!" else "CalTrack froze for a moment last time. Sorry!"
        Snack.show(this, msg, "🩹", "Share report") {
            val i = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, report)
            startActivity(Intent.createChooser(i, "Share the crash report"))
        }
    }

    private fun dailyUpdateCheck() {
        runCatching { com.raiyan.caltrack.engine.UpdateNotifier.schedule(this) }
        val u = com.raiyan.caltrack.engine.Updater
        if (System.currentTimeMillis() - u.lastCheck(this) < 20 * 3600_000L) return
        u.check(this) { rel, _ ->
            if (rel != null) Snack.show(this, "CalTrack ${rel.versionName} is ready", "⬆️", "Update") { openProfiles() }
        }
    }

    private fun errorView(): android.view.View {
        val p = Theme.c(this)
        val col = vcol(this).apply { gravity = Gravity.CENTER; setPadding(dp(this@MainActivity, 32), 0, dp(this@MainActivity, 32), 0); setBackgroundColor(p.bg) }
        col.addView(MascotView(this).apply { setMood(Mood.SLEEPY) }, android.widget.LinearLayout.LayoutParams(dp(this, 140), dp(this, 140)))
        col.addView(text(this, TextStyle.TITLE, p.ink, "This screen hit a problem").apply { gravity = Gravity.CENTER })
        col.addView(text(this, TextStyle.BODY, p.inkSoft, "Your data is safe. Try another tab, or reopen the app.").apply { gravity = Gravity.CENTER })
        return col
    }

    companion object {
        const val REQ_CAMERA = 41; const val REQ_PICK = 42; const val REQ_NOTIF = 43
        const val PERM_NOTIFICATIONS = "android.permission.POST_NOTIFICATIONS"
        /** Same value as Reminders.EXTRA_OPEN ("water" | "log" | "move" | "fast"). */
        const val EXTRA_REMINDER_OPEN = "com.raiyan.caltrack.OPEN"
    }
}
