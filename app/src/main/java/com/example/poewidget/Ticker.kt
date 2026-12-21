package com.example.poewidget

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.updateAll
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalTime

/**
 * Manages minute-by-minute widget tick updates using RTC alarms and system broadcasts.
 */
object Ticker {

    private fun pending(ctx: Context): PendingIntent = PendingIntent.getBroadcast(
        ctx,
        0,
        Intent(ctx, TickReceiver::class.java),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    /** Returns next minute boundary timestamp plus 500ms offset. */
    fun nextTickAt(nowMs: Long = System.currentTimeMillis()): Long = (nowMs / 60_000L + 1) * 60_000L + 500L

    fun hasWidgets(ctx: Context): Boolean = try {
        val mgr = AppWidgetManager.getInstance(ctx.applicationContext)
        mgr.getAppWidgetIds(ComponentName(ctx.applicationContext, OutageWidgetReceiver::class.java)).isNotEmpty()
    } catch (_: Exception) {
        false
    }

    fun scheduleNextIfHasWidgets(ctx: Context) {
        if (hasWidgets(ctx)) scheduleNext(ctx) else cancel(ctx)
    }

    fun scheduleNext(ctx: Context) {
        val app = ctx.applicationContext
        val am = app.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val at = nextTickAt()
        val pi = pending(app)
        try {
            am.setExactAndAllowWhileIdle(AlarmManager.RTC, at, pi)
        } catch (_: Exception) {
            try {
                am.setAndAllowWhileIdle(AlarmManager.RTC, at, pi)
            } catch (_: Exception) {
                am.set(AlarmManager.RTC, at, pi)
            }
        }
    }

    fun cancel(ctx: Context) {
        val am = ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        am.cancel(pending(ctx.applicationContext))
    }

    /** Single tick step: reschedules alarm, triggers soft refresh if stale, and updates widget. */
    suspend fun tick(app: Context) {
        val ids = GlanceAppWidgetManager(app).getGlanceIds(OutageWidget::class.java)
        if (ids.isEmpty()) {
            cancel(app)
            return
        }
        scheduleNext(app)
        refreshIfStale(app)
        OutageWidget().updateAll(app)
    }

    fun refreshIfStale(ctx: Context) {
        val now = System.currentTimeMillis()
        val today = LocalDate.now(KYIV)
        val c = Cache.load(ctx)?.rolled(today)
        val old = c == null || c.date != today || now - c.fetchedAt > Config.SOFT_REFRESH_AFTER_MS
        val evening = LocalTime.now(KYIV).hour >= 20
        val needTomorrow = c != null && evening && c.nextDate != today.plusDays(1) &&
            now - c.fetchedAt > 30 * 60_000L
        if (!old && !needTomorrow) return
        if (now - RefreshState.lastAttempt(ctx) < 5 * 60_000L) return
        RefreshState.markAttempt(ctx)
        Scheduler.refreshNow(ctx, replace = false)
    }
}

class TickReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext
        val result = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            try {
                Ticker.tick(app)
            } catch (e: Exception) {
                try {
                    Ticker.scheduleNext(app)
                } catch (_: Exception) {
                }
            } finally {
                result.finish()
            }
        }
    }
}
