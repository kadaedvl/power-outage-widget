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

                val page = PoeClient.fetch(QUEUE)
                val date = page?.date
                if (page != null && date != null) {
                    ok = true
                    val old = Cache.load(ctx)?.rolled(today)
                    val keepOld = date != today && old?.date == today
                    val base: CachedData? = if (keepOld) {
                        old?.copy(fetchedAt = now)
                    } else {
                        CachedData(date, page.slots, page.siteUpdated, now)
                    }
                    if (base != null) {
                        val nextPage = try {
                            PoeClient.fetchFor(tomorrow, QUEUE)
                        } catch (e: Exception) {
                            null
                        }
                        val keepNext = base.nextDate == tomorrow
                        val merged = when {
                            nextPage != null -> base.copy(nextDate = tomorrow, nextSlots = nextPage.slots)
                            keepNext -> base
                            else -> base.copy(nextDate = null, nextSlots = null)
                        }
                        Cache.save(ctx, merged)
                    }
                }
            } catch (e: Exception) {
                Log.w("RefreshWorker", "Failed to refresh data", e)
            }
        }
        RefreshState.finish(applicationContext, ok)
        // Reschedule minute tick chain on background refresh
        Ticker.scheduleNext(applicationContext)
        OutageWidget().updateAll(applicationContext)
        return if (!ok && runAttemptCount < 3) Result.retry() else Result.success()
    }
}
