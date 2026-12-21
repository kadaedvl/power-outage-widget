package com.example.poewidget

import java.time.LocalDate
import java.time.ZonedDateTime

data class AlertPrefs(
    val offEnabled: Boolean = true,
    val offLeadMin: Int = 15,
    val onEnabled: Boolean = true,
    val tomorrowEnabled: Boolean = true,
    val changeEnabled: Boolean = true,
) {
    val anyEventEnabled: Boolean get() = offEnabled || onEnabled
}

enum class AlertKind { OFF_WARN, POWER_ON }

data class ScheduledAlert(
    val key: String,
    val triggerAtMs: Long,
    val eventAtMs: Long,
    val kind: AlertKind,
    val title: String,
    val body: String,
    val openTomorrowTab: Boolean = false,
)

enum class ScheduleChangeKind { TOMORROW_PUBLISHED, TODAY_CHANGED, TOMORROW_CHANGED }

data class ScheduleChange(
    val kind: ScheduleChangeKind,
    val dedupeKey: String,
    val title: String,
    val body: String,
    val openTomorrowTab: Boolean,
)

object NotificationLogic {

    /** Maximum lateness allowed before a missed event alarm is skipped instead of shown late. */
    const val MAX_LATENESS_MS = 10L * 60_000L

    fun scheduleSig(slots: List<SlotState>): String =
        slots.joinToString("") {
            when (it) {
                SlotState.ON -> "1"
                SlotState.OFF -> "0"
                SlotState.SWITCH -> "2"
            }
        }

    fun offMinutes(slots: List<SlotState>): Int =
        OutageLogic.group(slots).filter { it.state == SlotState.OFF }.sumOf { (it.end - it.start) * 30 }

    private fun intervalStartMs(today: LocalDate, slot: Int): Long =
        today.atStartOfDay().plusMinutes(slot * 30L).atZone(KYIV).toInstant().toEpochMilli()

    /**
     * Computes the single next upcoming outage/restoration notification across today + tomorrow.
     */
    fun nextAlert(
        c0: CachedData?,
        prefs: AlertPrefs,
        now: ZonedDateTime = ZonedDateTime.now(KYIV),
        sentKeys: Set<String> = emptySet(),
    ): ScheduledAlert? {
        if (!prefs.anyEventEnabled || c0 == null) return null
        val today = now.toLocalDate()
        val tomorrow = today.plusDays(1)
        val nowMs = now.toInstant().toEpochMilli()
        val c = c0.rolled(today)
        if (c.date != today) return null
        val todaySlots = c.slots ?: return null
        val tomorrowSlots = if (c.nextDate == tomorrow) c.nextSlots else null
        val all = if (tomorrowSlots != null) todaySlots + tomorrowSlots else todaySlots
        val intervals = OutageLogic.group(all)
        val leadMs = prefs.offLeadMin.coerceAtLeast(0) * 60_000L

        val candidates = mutableListOf<ScheduledAlert>()

        for (i in intervals.indices) {
            val prev = intervals.getOrNull(i - 1) ?: continue
            val iv = intervals[i]
            val startDate = if (iv.start >= 48) tomorrow else today
            val startClock = OutageLogic.clock(iv.start)
            val endClock = OutageLogic.endClock(iv.end)
            val eventMs = intervalStartMs(today, iv.start)

            // Outage alert: transition from ON or SWITCH into OFF
            if (prefs.offEnabled && iv.state == SlotState.OFF && prev.state != SlotState.OFF) {
                val triggerMs = eventMs - leadMs
                val key = "off:$startDate:${iv.start % 48}:${prefs.offLeadMin}"
                if (key !in sentKeys && eventMs > nowMs && triggerMs > nowMs - MAX_LATENESS_MS) {
                    val dur = OutageLogic.dur((iv.end - iv.start) * 30)
                    val title = if (prefs.offLeadMin > 0) {
                        "Скоро відключення · через ${prefs.offLeadMin} хв"
                    } else {
                        "За графіком відключення"
                    }
                    val body = if (iv.start >= 48) {
                        "Завтра $startClock–$endClock ($dur)"
                    } else {
                        "$startClock–$endClock ($dur)"
                    }
                    candidates += ScheduledAlert(
                        key = key,
                        triggerAtMs = triggerMs.coerceAtLeast(nowMs + 1_000L),
                        eventAtMs = eventMs,
                        kind = AlertKind.OFF_WARN,
                        title = title,
                        body = body,
                        openTomorrowTab = false,
                    )
                }
            }

            // Restoration alert: transition from OFF into SWITCH (or directly into ON if no SWITCH window)
            if (prefs.onEnabled && prev.state == SlotState.OFF && (iv.state == SlotState.SWITCH || iv.state == SlotState.ON)) {
                val key = "on:$startDate:${iv.start % 48}"
                if (key !in sentKeys && eventMs > nowMs - MAX_LATENESS_MS) {
                    val title = if (iv.state == SlotState.SWITCH) {
                        "Можливе увімкнення"
                    } else {
                        "За графіком світло є"
                    }
                    val body = if (iv.state == SlotState.SWITCH) {
                        "Світло мають увімкнути між $startClock та $endClock"
                    } else {
                        "Відновлення електропостачання з $startClock"
                    }
                    candidates += ScheduledAlert(
                        key = key,
                        triggerAtMs = eventMs.coerceAtLeast(nowMs + 1_000L),
                        eventAtMs = eventMs,
                        kind = AlertKind.POWER_ON,
                        title = title,
                        body = body,
                        openTomorrowTab = false,
                    )
                }
            }
        }

        return candidates.minByOrNull { it.triggerAtMs }
    }

    /**
     * Detects newly published tomorrow schedule and changes to today's or tomorrow's schedules.
     */
    fun detectChanges(
        old0: CachedData?,
        newData: CachedData,
        prefs: AlertPrefs,
        today: LocalDate,
        notifiedTomorrowDate: LocalDate?,
        lastTodaySig: String?,
        lastTomorrowSig: String?,
    ): List<ScheduleChange> {
        val tomorrow = today.plusDays(1)
        val old = old0?.rolled(today)
        val out = mutableListOf<ScheduleChange>()

        val newToday = newData.slots.takeIf { newData.date == today }
        val oldToday = old?.slots.takeIf { old?.date == today }
        val newTomorrow = newData.nextSlots.takeIf { newData.nextDate == tomorrow }
        val oldTomorrow = old?.nextSlots.takeIf { old?.date == today && old.nextDate == tomorrow }

        if (prefs.changeEnabled && newToday != null && oldToday != null && newToday != oldToday) {
            val sig = scheduleSig(newToday)
            if (sig != lastTodaySig) {
                out += ScheduleChange(
                    kind = ScheduleChangeKind.TODAY_CHANGED,
                    dedupeKey = sig,
                    title = "Змінився графік на сьогодні",
                    body = diffSummary(oldToday, newToday),
                    openTomorrowTab = false,
                )
            }
        }

        if (newTomorrow != null) {
            val sig = scheduleSig(newTomorrow)
            val dateText = formatShortDate(tomorrow)
            if (oldTomorrow == null) {
                if (prefs.tomorrowEnabled && notifiedTomorrowDate != tomorrow) {
                    val offMin = offMinutes(newTomorrow)
                    val summary = if (offMin > 0) {
                        val ranges = OutageLogic.group(newTomorrow)
                            .filter { it.state == SlotState.OFF }
                            .joinToString(", ") { "${OutageLogic.clock(it.start)}–${OutageLogic.endClock(it.end)}" }
                        "Без світла ${OutageLogic.dur(offMin)}: $ranges"
                    } else {
                        "Відключень за графіком немає"
                    }
                    out += ScheduleChange(
                        kind = ScheduleChangeKind.TOMORROW_PUBLISHED,
                        dedupeKey = sig,
                        title = "Доступний графік на завтра ($dateText)",
                        body = summary,
                        openTomorrowTab = true,
                    )
                }
            } else if (prefs.changeEnabled && newTomorrow != oldTomorrow && sig != lastTomorrowSig) {
                out += ScheduleChange(
                    kind = ScheduleChangeKind.TOMORROW_CHANGED,
                    dedupeKey = sig,
                    title = "Змінився графік на завтра ($dateText)",
                    body = diffSummary(oldTomorrow, newTomorrow),
                    openTomorrowTab = true,
                )
            }
        }

        return out
    }

    fun diffSummary(oldSlots: List<SlotState>, newSlots: List<SlotState>): String {
        val oldOff = offMinutes(oldSlots)
        val newOff = offMinutes(newSlots)
        val newRanges = OutageLogic.group(newSlots)
            .filter { it.state == SlotState.OFF }
            .map { "${OutageLogic.clock(it.start)}–${OutageLogic.endClock(it.end)}" }
        val delta = newOff - oldOff
        val deltaText = when {
            delta > 0 -> " (+${OutageLogic.dur(delta)})"
            delta < 0 -> " (−${OutageLogic.dur(-delta)})"
            else -> ""
        }
        return when {
            newRanges.isEmpty() -> "Відключення скасовано"
            oldOff == 0 -> "Нові відключення: ${newRanges.joinToString(", ")}"
            else -> "Було ${OutageLogic.dur(oldOff)} → стало ${OutageLogic.dur(newOff)}$deltaText · ${newRanges.joinToString(", ")}"
        }
    }

    private fun formatShortDate(date: LocalDate): String {
        val months = listOf(
            "січня", "лютого", "березня", "квітня", "травня", "червня",
            "липня", "серпня", "вересня", "жовтня", "листопада", "грудня",
        )
        return "${date.dayOfMonth} ${months[date.monthValue - 1]}"
    }
}
