package com.example.poewidget

import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale

const val QUEUE = "5.1"

val KYIV: ZoneId = try {
    ZoneId.of("Europe/Kyiv")
} catch (e: Exception) {
    ZoneId.of("Europe/Kiev")
}

enum class SlotState { ON, OFF, SWITCH }

data class Interval(val start: Int, val end: Int, val state: SlotState)

data class ParsedPage(
    val date: LocalDate?,
    val siteUpdated: String?,
    val slots: List<SlotState>?,
)

data class StatusInfo(
    val state: SlotState,
    val headline: String,
    val detail: String,
    val note: String?,
)

object OutageLogic {

    fun group(slots: List<SlotState>): List<Interval> {
        val out = mutableListOf<Interval>()
        var start = 0
        for (i in 1..slots.size) {
            if (i == slots.size || slots[i] != slots[start]) {
                out += Interval(start, i, slots[start])
                start = i
            }
        }
        return out
    }

    fun hhmm(slot: Int): String {
        val m = slot * 30
        return "%02d:%02d".format(m / 60, m % 60)
    }

    /** Returns slot start time formatted as HH:mm (wraps around 24h for multi-day timeline). */
    fun clock(slot: Int): String {
        val m = (slot * 30) % 1440
        return String.format(Locale.ROOT, "%02d:%02d", m / 60, m % 60)
    }

    /** Returns interval end time formatted as HH:mm (midnight displayed as 24:00). */
    fun endClock(slot: Int): String = if (slot > 0 && slot % 48 == 0) "24:00" else clock(slot)

    fun dur(minutes: Int): String {
        val m = if (minutes < 0) 0 else minutes
        val h = m / 60
        val mm = m % 60
        return if (h > 0) "$h год $mm хв" else "$mm хв"
    }

    fun plural(n: Int, one: String, few: String, many: String): String {
        val a = n % 100
        val b = n % 10
        return when {
            a in 11..14 -> many
            b == 1 -> one
            b in 2..4 -> few
            else -> many
        }
    }

    /** Formats duration for accessibility screen readers (TalkBack). */
    fun spoken(minutes: Int): String {
        val m = if (minutes < 0) 0 else minutes
        val h = m / 60
        val mm = m % 60
        val parts = mutableListOf<String>()
        if (h > 0) parts += "$h ${plural(h, "година", "години", "годин")}"
        if (mm > 0 || h == 0) parts += "$mm ${plural(mm, "хвилина", "хвилини", "хвилин")}"
        return parts.joinToString(" ")
    }

    fun describe(slots: List<SlotState>, nowMinutes: Int): StatusInfo {
        val idx = (nowMinutes / 30).coerceIn(0, slots.size - 1)
        val intervals = group(slots)
        val curI = intervals.indexOfFirst { idx >= it.start && idx < it.end }
        val cur = intervals[curI]
        val rest = intervals.drop(curI + 1)
        fun minsTo(slot: Int) = slot * 30 - nowMinutes

        if (cur.state == SlotState.ON) {
            val next = rest.firstOrNull { it.state == SlotState.OFF }
            return if (next != null) {
                StatusInfo(
                    SlotState.ON,
                    "Світло є",
                    "Відключення о ${hhmm(next.start)} (через ${dur(minsTo(next.start))})",
                    "Відключення може початись упродовж 30 хв після цього часу",
                )
            } else {
                StatusInfo(SlotState.ON, "Світло є", "До кінця доби відключень немає", null)
            }
        }

        val headline = if (cur.state == SlotState.OFF) "Світла немає" else "Перемикання"
        val sw = if (cur.state == SlotState.OFF) rest.firstOrNull { it.state == SlotState.SWITCH } else cur
        val on = rest.firstOrNull { it.state == SlotState.ON }
        return when {
            sw != null -> StatusInfo(
                cur.state,
                headline,
                "Світло з'явиться між ${hhmm(sw.start)} та ${hhmm(sw.end)}",
                if (minsTo(sw.start) > 0) "через ${dur(minsTo(sw.start))}" else "будь-якої хвилини",
            )
            on != null -> StatusInfo(
                cur.state,
                headline,
                "Світло з'явиться о ${hhmm(on.start)}",
                "через ${dur(minsTo(on.start))}",
            )
            else -> StatusInfo(cur.state, headline, "До кінця доби світла не буде за графіком", null)
        }
    }
}
