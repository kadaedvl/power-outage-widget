package com.example.poewidget

/**
 * Model representing brief widget info.
 * @param targetMin Minute offset from 00:00 today for countdown calculation (>= 1440 for tomorrow).
 */
data class Brief(
    val state: SlotState,
    val big: String,
    val label: String,
    val eta: String?,
    val targetMin: Int? = null,
)

object BriefLogic {

    fun eta(minutes: Int): String {
        val m = if (minutes < 0) 0 else minutes
        val h = m / 60
        val mm = m % 60
        return when {
            m == 0 -> "зараз"
            h == 0 -> "через $mm хв"
            mm == 0 -> "через $h год"
            else -> "через $h год $mm хв"
        }
    }

    /** slots: 48 slots for today, or 96 (today + tomorrow) to support midnight rollover. */
    fun of(slots: List<SlotState>, nowMinutes: Int): Brief {
        if (slots.isEmpty()) return Brief(SlotState.ON, "—", "немає даних", null)
        val idx = (nowMinutes / 30).coerceIn(0, slots.size - 1)
        val intervals = OutageLogic.group(slots)
        val curI = intervals.indexOfFirst { idx >= it.start && idx < it.end }
        if (curI < 0) return Brief(SlotState.ON, "—", "немає даних", null)
        val cur = intervals[curI]
        val rest = intervals.drop(curI + 1)
        fun minsTo(slot: Int) = slot * 30 - nowMinutes

        if (cur.state == SlotState.ON) {
            val next = rest.firstOrNull { it.state == SlotState.OFF }
            return when {
                next != null -> Brief(
                    SlotState.ON,
                    OutageLogic.clock(next.start),
                    if (next.start >= 48) "відключення завтра" else "відключення",
                    eta(minsTo(next.start)),
                    next.start * 30,
                )
                slots.size > 48 -> Brief(SlotState.ON, "Завтра", "відключень немає", null)
                else -> Brief(SlotState.ON, "до 24:00", "відключень немає", null)
            }
        }

        val sw = if (cur.state == SlotState.OFF) rest.firstOrNull { it.state == SlotState.SWITCH } else cur
        val on = rest.firstOrNull { it.state == SlotState.ON }
        return when {
            sw != null && minsTo(sw.start) > 0 -> Brief(
                cur.state,
                "${OutageLogic.clock(sw.start)}–${OutageLogic.endClock(sw.end)}",
                "увімкнення",
                eta(minsTo(sw.start)),
                sw.start * 30,
            )
            sw != null -> Brief(
                cur.state,
                OutageLogic.endClock(sw.end),
                "увімкнення не пізніше",
                "будь-якої хвилини",
                sw.end * 30,
            )
            on != null -> Brief(cur.state, OutageLogic.clock(on.start), "увімкнення", eta(minsTo(on.start)), on.start * 30)
            slots.size > 48 -> Brief(cur.state, "Завтра", "світла не буде", null)
            else -> Brief(cur.state, "до 24:00", "світла не буде", null)
        }
    }
}
