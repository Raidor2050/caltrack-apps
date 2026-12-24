package com.raiyan.caltrack.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.raiyan.caltrack.MainActivity
import com.raiyan.caltrack.R
import com.raiyan.caltrack.engine.Store
import java.text.NumberFormat

/**
 * Home-screen widget: calories left and water for the active person, the coach's next tip,
 * and one-tap "+250 ml" / "Log meal". Data comes from the prefs file the Store writes after every change.
 */
class TodayWidget : AppWidgetProvider() {

    override fun onUpdate(ctx: Context, mgr: AppWidgetManager, ids: IntArray) {
        // Refresh the numbers (also rolls the day over), then draw.
        runCatching { Store.init(ctx.applicationContext); Store.refreshWidget() }
        runCatching { render(ctx, mgr, ids) }
    }

    override fun onReceive(ctx: Context, intent: Intent) {
        when (intent.action) {
            ACTION_WATER -> runCatching {
                Store.init(ctx.applicationContext)
                // Always this phone's own person: the partner's water comes from their own phone by sync.
                Store.addWater(com.raiyan.caltrack.Flavor.ME, 250)
                Store.flushNow()
                renderAll(ctx)
            }
            ACTION_SWITCH -> runCatching {
                Store.init(ctx.applicationContext)
                val other = Store.partnerOf(Store.settings.activePersonId)
                if (other != null) Store.setActivePerson(other.id)
                Store.flushNow()
                renderAll(ctx)
            }
            "com.raiyan.caltrack.WIDGET_REFRESH" -> runCatching { renderAll(ctx) }
            else -> super.onReceive(ctx, intent)
        }
    }

    companion object {
        const val ACTION_WATER = "com.raiyan.caltrack.widget.WATER"
        const val ACTION_SWITCH = "com.raiyan.caltrack.widget.SWITCH"

        fun renderAll(ctx: Context) {
            val mgr = AppWidgetManager.getInstance(ctx)
            val ids = mgr.getAppWidgetIds(ComponentName(ctx, TodayWidget::class.java))
            if (ids.isNotEmpty()) render(ctx, mgr, ids)
        }

        private fun self(ctx: Context, action: String, code: Int): PendingIntent =
            PendingIntent.getBroadcast(ctx, code, Intent(ctx, TodayWidget::class.java).setAction(action),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

        private fun open(ctx: Context, what: String, code: Int): PendingIntent =
            PendingIntent.getActivity(ctx, code, Intent(ctx, MainActivity::class.java).putExtra("open", what)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

        fun render(ctx: Context, mgr: AppWidgetManager, ids: IntArray) {
            val sp = ctx.getSharedPreferences("caltrack_widget", Context.MODE_PRIVATE)
            val nf = NumberFormat.getIntegerInstance()
            val id = com.raiyan.caltrack.Flavor.ME
            val pid = com.raiyan.caltrack.Flavor.PARTNER
            val today = java.time.LocalDate.now().toEpochDay()
            val fresh = sp.getLong("day", -1) == today
            val name = sp.getString("${id}_name", "You") ?: "You"
            val kcal = if (fresh) sp.getInt("${id}_kcal", 0) else 0
            val target = sp.getInt("${id}_target", 2000).coerceAtLeast(1)
            val moved = if (fresh) sp.getInt("${id}_workout_kcal", 0) else 0
            val water = if (fresh) sp.getInt("${id}_water", 0) else 0
            val waterGoal = sp.getInt("${id}_water_goal", 2000).coerceAtLeast(1)
            val left = target - kcal + moved
            val next = sp.getString("${id}_next", "") ?: ""
            val nextWhen = sp.getString("${id}_next_when", "") ?: ""
            val emoji = sp.getString("${id}_next_emoji", "") ?: ""
            val pName = sp.getString("${pid}_name", "") ?: ""
            val pK = if (fresh) sp.getInt("${pid}_kcal", 0) else 0
            val pW = if (fresh) sp.getInt("${pid}_water", 0) else 0
            val fastUntil = sp.getLong("${id}_fast_until", 0L)
            val fasting = fastUntil > System.currentTimeMillis()
            val fastLabel = if (!fasting) "" else runCatching {
                val z = java.time.Instant.ofEpochMilli(fastUntil).atZone(java.time.ZoneId.systemDefault())
                val h = z.hour; val m = z.minute
                val use24 = sp.getBoolean("use24h", false)
                val clock = if (use24) "%02d:%02d".format(h, m) else ((if (h % 12 == 0) 12 else h % 12).toString() + (if (m == 0) "" else ":%02d".format(m)) + if (h < 12) " AM" else " PM")
                "⏳ Fasting · ends $clock"
            }.getOrDefault("⏳ Fasting")
            val synced = ctx.getSharedPreferences("caltrack_sync", Context.MODE_PRIVATE).getLong("partnerAt", 0L) > 0

            for (wid in ids) {
                val v = RemoteViews(ctx.packageName, R.layout.widget_today)
                v.setTextViewText(R.id.w_name, "$name · today")
                v.setTextViewText(R.id.w_kcal, if (left >= 0) "${nf.format(left)} kcal left" else "${nf.format(-left)} kcal over")
                v.setProgressBar(R.id.w_kcal_bar, 1000, (kcal * 1000 / target).coerceIn(0, 1000), false)
                v.setTextViewText(R.id.w_water, "💧 ${nf.format(water)} / ${nf.format(waterGoal)} ml")
                v.setProgressBar(R.id.w_water_bar, 1000, (water * 1000 / waterGoal).coerceIn(0, 1000), false)
                v.setTextViewText(R.id.w_next, if (fasting) fastLabel else if (next.isBlank()) "Open CalTrack to start your day" else "$emoji $next" + if (nextWhen.isNotBlank()) " · $nextWhen" else "")
                v.setOnClickPendingIntent(R.id.w_add_water, self(ctx, ACTION_WATER, 1))
                v.setTextViewText(R.id.w_switch, "$pName ${nf.format(pK)} kcal · ${String.format(java.util.Locale.US, "%.1f", pW / 1000f)} L")
                v.setViewVisibility(R.id.w_switch, if (synced && pName.isNotBlank()) android.view.View.VISIBLE else android.view.View.GONE)
                v.setOnClickPendingIntent(R.id.w_log, open(ctx, "camera", 3))
                v.setOnClickPendingIntent(R.id.w_root, open(ctx, "home", 4))
                v.setOnClickPendingIntent(R.id.w_water, open(ctx, "water", 5))
                mgr.updateAppWidget(wid, v)
            }
        }
    }
}
