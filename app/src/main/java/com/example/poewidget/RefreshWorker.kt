package com.example.poewidget

import android.content.Context
import android.util.Log
import androidx.glance.appwidget.updateAll
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate

class RefreshWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {

    override suspend fun doWork(): Result {
        var ok = false
        withContext(Dispatchers.IO) {
            try {
                val ctx = applicationContext
                val today = LocalDate.now(KYIV)
                val tomorrow = today.plusDays(1)
                val now = System.currentTimeMillis()

                val res = PoeClient.fetchSchedules(QUEUE)
                val todayPage = res.todayPage
                val tomorrowPage = res.tomorrowPage
                val old = Cache.load(ctx)?.rolled(today)

                if (todayPage != null && todayPage.date == today) {
                    ok = true
                    val base = CachedData(
                        date = today,
                        slots = todayPage.slots,
                        siteUpdated = todayPage.siteUpdated ?: old?.siteUpdated,
                        fetchedAt = now,
                    )
                    val keepNext = old?.nextDate == tomorrow
                    val merged = when {
                        tomorrowPage != null && tomorrowPage.date == tomorrow ->
                            base.copy(nextDate = tomorrow, nextSlots = tomorrowPage.slots)
                        keepNext ->
                            base.copy(nextDate = tomorrow, nextSlots = old.nextSlots)
                        else ->
                            base.copy(nextDate = null, nextSlots = null)
                    }
                    Cache.save(ctx, merged)
                    OutageAlerts.onScheduleUpdated(ctx, old, merged)
                } else if (old?.date == today) {
                    if (tomorrowPage != null && tomorrowPage.date == tomorrow) {
                        ok = true
                        val merged = old.copy(
                            fetchedAt = now,
                            nextDate = tomorrow,
                            nextSlots = tomorrowPage.slots,
                        )
                        Cache.save(ctx, merged)
                        OutageAlerts.onScheduleUpdated(ctx, old, merged)
                    }
                }
            } catch (e: Exception) {
                Log.w("RefreshWorker", "Failed to refresh data", e)
            }
        }
        RefreshState.finish(applicationContext, ok)
        // Reschedule minute tick chain only when at least one widget is placed
        Ticker.scheduleNextIfHasWidgets(applicationContext)
        OutageWidget().updateAll(applicationContext)
        return if (!ok && runAttemptCount < 3) Result.retry() else Result.success()
    }
}
