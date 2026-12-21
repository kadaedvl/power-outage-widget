package com.example.poewidget

import androidx.compose.ui.graphics.Color
import java.time.Instant
import java.time.LocalDate
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

enum class Tone { GOOD, BAD, WARN, NONE }

object Config {
    const val STALE_AFTER_MS = 3L * 60 * 60 * 1000
    const val SOFT_REFRESH_AFTER_MS = 20L * 60 * 1000
}

data class ToneColors(
    val bgDay: Color, val bgNight: Color,
    val fgDay: Color, val fgNight: Color,
    val subDay: Color, val subNight: Color,
    val accentDay: Color, val accentNight: Color,
    val chipDay: Color, val chipNight: Color,
) {
    fun bg(n: Boolean) = if (n) bgNight else bgDay
    fun fg(n: Boolean) = if (n) fgNight else fgDay
    fun sub(n: Boolean) = if (n) subNight else subDay
    fun accent(n: Boolean) = if (n) accentNight else accentDay
    fun chip(n: Boolean) = if (n) chipNight else chipDay
}

object Palette {
    fun of(t: Tone): ToneColors = when (t) {
        Tone.GOOD -> ToneColors(
            bgDay = Color(0xFFE7F5EA), bgNight = Color(0xFF0F2418),
            fgDay = Color(0xFF0D3B1F), fgNight = Color(0xFFD6F5DF),
            subDay = Color(0xFF3B6B4A), subNight = Color(0xFF9CC9AB),
            accentDay = Color(0xFF146C2E), accentNight = Color(0xFF5BD683),
            chipDay = Color(0xFFCFEAD6), chipNight = Color(0xFF1B4029),
        )
        Tone.BAD -> ToneColors(
            bgDay = Color(0xFFFCEAEA), bgNight = Color(0xFF2B1414),
            fgDay = Color(0xFF5C0F0F), fgNight = Color(0xFFFFDAD6),
            subDay = Color(0xFF8A3B3B), subNight = Color(0xFFE0A6A0),
            accentDay = Color(0xFFC62828), accentNight = Color(0xFFFF6B63),
            chipDay = Color(0xFFF7CFCF), chipNight = Color(0xFF4A1E1E),
        )
        Tone.WARN -> ToneColors(
            bgDay = Color(0xFFFFF4DD), bgNight = Color(0xFF2A2008),
            fgDay = Color(0xFF4A3200), fgNight = Color(0xFFFFE7A8),
            subDay = Color(0xFF7A5A12), subNight = Color(0xFFD9BE7A),
            accentDay = Color(0xFF8A5300), accentNight = Color(0xFFFFB830),
            chipDay = Color(0xFFFCE5AF), chipNight = Color(0xFF453508),
        )
        Tone.NONE -> ToneColors(
            bgDay = Color(0xFFF0F2F5), bgNight = Color(0xFF1C1E22),
            fgDay = Color(0xFF2B2F36), fgNight = Color(0xFFE4E6EB),
            subDay = Color(0xFF596070), subNight = Color(0xFFA5ABB8),
            accentDay = Color(0xFF6B7385), accentNight = Color(0xFF9AA2B3),
            chipDay = Color(0xFFE0E3E9), chipNight = Color(0xFF2E3138),
        )
    }

    fun bar(s: SlotState): Pair<Color, Color> = when (s) {
        SlotState.ON -> Color(0xFF1E8E3E) to Color(0xFF5BD683)
        SlotState.OFF -> Color(0xFFD93025) to Color(0xFFFF6B63)
        SlotState.SWITCH -> Color(0xFFF29900) to Color(0xFFFFB830)
    }
}

/** Neutral screen theme colors independent of outage tone. */
object Ui {
    fun bg(n: Boolean): Int = if (n) 0xFF0E1013.toInt() else 0xFFF4F5F7.toInt()
    fun card(n: Boolean): Int = if (n) 0xFF181B20.toInt() else 0xFFFFFFFF.toInt()
    fun text(n: Boolean): Int = if (n) 0xFFE9EAEE.toInt() else 0xFF15171A.toInt()
    fun sub(n: Boolean): Int = if (n) 0xFF9BA1AD.toInt() else 0xFF5B616D.toInt()
    fun action(n: Boolean): Int = if (n) 0xFF8AB4F8.toInt() else 0xFF1A5FD0.toInt()
    fun onAction(n: Boolean): Int = if (n) 0xFF0B1B33.toInt() else 0xFFFFFFFF.toInt()
    fun warnBg(n: Boolean): Int = if (n) 0xFF2A2008.toInt() else 0xFFFFF4DD.toInt()
    fun warnText(n: Boolean): Int = if (n) 0xFFFFE7A8.toInt() else 0xFF4A3200.toInt()
    fun ok(n: Boolean): Int = if (n) 0xFF5BD683.toInt() else 0xFF146C2E.toInt()
}

data class Upcoming(val range: String, val duration: String, val tomorrow: Boolean)

data class WidgetModel(
    val tone: Tone,
    val headline: String,
    val headlineShort: String,
    val caption: String,
    val shortCaption: String,
    val clock: String,
    val dayNote: String,
    val heroText: String,
    /** Short hero text representation for compact widgets. */
    val heroShort: String,
    /** Upcoming outage intervals after current time. */
    val upcoming: List<Upcoming>,
    /** Target timestamp (epoch ms) for countdown, or null if no active countdown. */
    val targetMillis: Long?,
    val timeline: List<SlotState>?,
    val intervals: List<Interval>?,
    val nowSlot: Int,
    val nowMinutes: Int,
    val status: String,
    val updatedClock: String?,
    val stale: Boolean,
    val refreshing: Boolean,
    val failed: Boolean,
    val spoken: String,

    val tomorrowDate: LocalDate? = null,
    val tomorrowSlots: List<SlotState>? = null,
    val tomorrowIntervals: List<Interval>? = null,
) {
    val attention: Boolean get() = failed || stale
    val tomorrowPublished: Boolean get() = tomorrowSlots != null
    val tomorrowOffMinutes: Int get() = tomorrowIntervals?.filter { it.state == SlotState.OFF }?.sumOf { (it.end - it.start) * 30 } ?: 0

    val captionLine: String
        get() {
            val parts = listOf(caption, clock, dayNote).filter { it.isNotEmpty() }
            return parts.joinToString(" · ")
        }
}

object Presenter {

    fun iconRes(t: Tone): Int = when (t) {
        Tone.GOOD -> R.drawable.pw_ic_bolt
        Tone.BAD -> R.drawable.pw_ic_power
        Tone.WARN -> R.drawable.pw_ic_clock
        Tone.NONE -> R.drawable.pw_ic_help
    }

    fun slotLabel(s: SlotState): String = when (s) {
        SlotState.ON -> "Є світло"
        SlotState.OFF -> "Світла немає"
        SlotState.SWITCH -> "Можливе вмикання"
    }

    /** Formats duration without seconds (e.g., "2 год 30 хв" or short "2г 30хв"). */
    private fun heroOf(mins: Int, short: Boolean): String {
        val h = mins / 60
        val m = mins % 60
        return when {
            h == 0 -> "$m хв"
            m == 0 -> "$h год"
            short -> "${h}г ${m}хв"
            else -> "$h год $m хв"
        }
    }

    private fun clockOf(ms: Long): String =
        Instant.ofEpochMilli(ms).atZone(KYIV).format(DateTimeFormatter.ofPattern("HH:mm"))

    fun build(
        c0: CachedData?,
        now: ZonedDateTime = ZonedDateTime.now(KYIV),
        refresh: RefreshInfo = RefreshInfo(),
        nowMs: Long = now.toInstant().toEpochMilli(),
    ): WidgetModel {
        val today = now.toLocalDate()
        val tomorrowDate = today.plusDays(1)
        val minutes = now.hour * 60 + now.minute
        val nowSlot = (minutes / 30).coerceIn(0, 47)
        val c = c0?.rolled(today)
        val fetched = c?.fetchedAt?.takeIf { it > 0L }?.let { clockOf(it) }
        val stale = c != null && c.fetchedAt > 0L && nowMs - c.fetchedAt > Config.STALE_AFTER_MS
        val failed = refresh.failed && !refresh.refreshing
        val status = when {
            refresh.refreshing -> "Оновлюю…"
            refresh.failed -> "Немає зв'язку" + (fetched?.let { " · дані з $it" } ?: "")
            stale && fetched != null -> "Дані з $fetched"
            fetched != null -> "Оновлено $fetched"
            else -> ""
        }

        val actualTomorrowSlots = if (c?.nextDate == tomorrowDate) c.nextSlots else null
        val tomorrowIntervals = actualTomorrowSlots?.let { OutageLogic.group(it) }

        fun empty(caption: String, short: String): WidgetModel = WidgetModel(
            tone = Tone.NONE, headline = "Немає даних", headlineShort = "Немає даних",
            caption = caption, shortCaption = short, clock = "", dayNote = "", heroText = "—", heroShort = "—", upcoming = emptyList(),
            targetMillis = null, timeline = null, intervals = null,
            nowSlot = nowSlot, nowMinutes = minutes, status = status, updatedClock = fetched,
            stale = stale, refreshing = refresh.refreshing, failed = failed,
            spoken = "Немає даних. $caption",
            tomorrowDate = if (actualTomorrowSlots != null) tomorrowDate else null,
            tomorrowSlots = actualTomorrowSlots,
            tomorrowIntervals = tomorrowIntervals,
        )

        if (c == null) return empty("Натисніть «Оновити»", "оновіть")
        if (c.date != today) return empty("Немає графіка на сьогодні", "немає графіка")

        val todaySlots = c.slots
        val tomorrowSlots = if (c.nextDate == tomorrowDate) c.nextSlots else null

        if (todaySlots == null) {
            return empty("Немає графіка на сьогодні", "немає графіка")
        }

        val all = if (tomorrowSlots != null) todaySlots + tomorrowSlots else todaySlots
        val b = BriefLogic.of(all, minutes)

        val tone = when (b.state) {
            SlotState.ON -> Tone.GOOD
            SlotState.OFF -> Tone.BAD
            SlotState.SWITCH -> Tone.WARN
        }
        val headline = when (b.state) {
            SlotState.ON -> "Світло є"
            SlotState.OFF -> "Світла немає"
            SlotState.SWITCH -> "Скоро світло"
        }
        val headlineShort = if (b.state == SlotState.OFF) "Без світла" else headline

        val (caption, clock) = when {
            b.label.startsWith("відключення") -> "до відключення" to b.big
            b.label == "увімкнення" -> "до увімкнення" to b.big
            b.label == "увімкнення не пізніше" -> "увімкнення не пізніше" to b.big
            else -> b.label.replaceFirstChar { it.uppercase() } to ""
        }
        val shortCaption = if (clock.isNotEmpty()) "до $clock" else caption
        val tomorrow = b.targetMin != null && b.targetMin >= 1440 && !clock.endsWith("24:00")

        val targetMs = b.targetMin
            ?.let { today.atStartOfDay().plusMinutes(it.toLong()).atZone(KYIV).toInstant().toEpochMilli() }
            ?.takeIf { it > nowMs }

        val mins = b.targetMin?.let { it - minutes }
        val heroText = when {
            mins != null && mins > 0 -> heroOf(mins, short = false)
            mins != null -> "Зараз"
            else -> b.big
        }
        val heroShort = when {
            mins != null && mins > 0 -> heroOf(mins, short = true)
            mins != null -> "Зараз"
            else -> b.big
        }

        val idx = (minutes / 30).coerceIn(0, all.size - 1)
        val upcoming = OutageLogic.group(all)
            .filter { it.state == SlotState.OFF && it.start > idx }
            .take(3)
            .map {
                Upcoming(
                    range = "${OutageLogic.clock(it.start)}–${OutageLogic.endClock(it.end)}",
                    duration = OutageLogic.dur((it.end - it.start) * 30),
                    tomorrow = it.start >= 48,
                )
            }

        val spoken = buildString {
            append(headline).append(". ")
            if (mins != null) {
                append(caption.replaceFirstChar { it.uppercase() }).append(' ')
                if (mins > 0) append(OutageLogic.spoken(mins)) else append("зараз")
                if (clock.isNotEmpty()) append(", ").append(clock)
                if (tomorrow) append(" завтра")
                append('.')
            } else {
                append(caption.replaceFirstChar { it.uppercase() })
                if (clock.isNotEmpty()) append(' ').append(clock)
                append('.')
            }
        }

        return WidgetModel(
            tone = tone, headline = headline, headlineShort = headlineShort,
            caption = caption, shortCaption = shortCaption, clock = clock,
            dayNote = if (tomorrow) "завтра" else "",
            heroText = heroText, heroShort = heroShort, upcoming = upcoming, targetMillis = targetMs,
            timeline = todaySlots, intervals = OutageLogic.group(todaySlots),
            nowSlot = nowSlot, nowMinutes = minutes, status = status, updatedClock = fetched,
            stale = stale, refreshing = refresh.refreshing, failed = failed,
            spoken = spoken,
            tomorrowDate = if (tomorrowSlots != null) tomorrowDate else null,
            tomorrowSlots = tomorrowSlots,
            tomorrowIntervals = tomorrowIntervals,
        )
    }
}
