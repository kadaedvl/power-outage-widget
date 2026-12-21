package com.example.poewidget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.ZonedDateTime

class CountdownTest {

    private fun s(vararg parts: Pair<SlotState, Int>): List<SlotState> =
        parts.flatMap { (st, n) -> List(n) { st } }

    private val q51 = s(
        SlotState.OFF to 1, SlotState.SWITCH to 1, SlotState.ON to 10,
        SlotState.OFF to 6, SlotState.SWITCH to 1, SlotState.ON to 5,
        SlotState.OFF to 7, SlotState.SWITCH to 1, SlotState.ON to 4,
        SlotState.OFF to 7, SlotState.SWITCH to 1, SlotState.ON to 4,
    )

    @Test
    fun countdownCrossesMidnight() {
        val b = BriefLogic.of(q51 + q51, 23 * 60 + 50)
        assertEquals(SlotState.ON, b.state)
        assertEquals("00:00", b.big)
        assertEquals("відключення завтра", b.label)
        assertEquals("через 10 хв", b.eta)
        assertEquals(1440, b.targetMin)
    }

    @Test
    fun targetMinutesForToday() {
        assertEquals(12 * 60, BriefLogic.of(q51, 11 * 60 + 16).targetMin)
        assertEquals(15 * 60 + 30, BriefLogic.of(q51, 13 * 60).targetMin)
        assertEquals(9 * 60 + 30, BriefLogic.of(q51, 9 * 60 + 10).targetMin)
        assertNull(BriefLogic.of(q51, 23 * 60 + 50).targetMin)
    }

    @Test
    fun presenterGivesAbsoluteTarget() {
        val now = ZonedDateTime.of(2026, 12, 14, 11, 16, 0, 0, KYIV)
        val ms = now.toInstant().toEpochMilli()
        val c = CachedData(LocalDate.of(2026, 12, 14), q51, null, ms)
        val m = Presenter.build(c, now = now, nowMs = ms)
        assertNotNull(m.targetMillis)
        assertEquals(ms + 44 * 60_000L, m.targetMillis)
        assertEquals("до відключення", m.caption)
        assertEquals("12:00", m.clock)
    }

    @Test
    fun cacheRollsOverAtMidnight() {
        val d = LocalDate.of(2026, 12, 14)
        val c = CachedData(d, q51, null, 1L, nextDate = d.plusDays(1), nextSlots = null)
        val r = c.rolled(d.plusDays(1))
        assertEquals(d.plusDays(1), r.date)
        assertNull(r.slots)
    }

    @Test
    fun pluralsForSpeech() {
        assertEquals("1 хвилина", OutageLogic.spoken(1))
        assertEquals("2 години 30 хвилин", OutageLogic.spoken(150))
        assertEquals("11 хвилин", OutageLogic.spoken(11))
    }

    @Test
    fun heroHasNoSecondsAndListsUpcoming() {
        val now = ZonedDateTime.of(2026, 12, 14, 11, 16, 0, 0, KYIV)
        val ms = now.toInstant().toEpochMilli()
        val m = Presenter.build(CachedData(LocalDate.of(2026, 12, 14), q51, null, ms), now = now, nowMs = ms)
        assertEquals("44 хв", m.heroText)
        assertEquals(listOf("12:00–15:30", "18:00–21:30"), m.upcoming.map { it.range })
        assertEquals("3 год 30 хв", m.upcoming[0].duration)
        val n = Presenter.build(CachedData(LocalDate.of(2026, 12, 14), q51, null, ms), now = now.withHour(13).withMinute(0), nowMs = ms)
        assertEquals("2г 30хв", n.heroShort)
    }

    @Test
    fun missingTodaySlotsReturnsNoDataInsteadOfAllOn() {
        val d = LocalDate.of(2026, 12, 14)
        val now = ZonedDateTime.of(2026, 12, 14, 12, 0, 0, 0, KYIV)
        val c = CachedData(d, slots = null, siteUpdated = null, fetchedAt = now.toInstant().toEpochMilli())
        val m = Presenter.build(c, now = now)
        assertEquals(Tone.NONE, m.tone)
        assertEquals("Немає даних", m.headline)
    }

    @Test
    fun spokenMatchesHeroMinuteWithNonZeroSeconds() {
        val now = ZonedDateTime.of(2026, 12, 14, 11, 16, 40, 0, KYIV)
        val ms = now.toInstant().toEpochMilli()
        val m = Presenter.build(CachedData(LocalDate.of(2026, 12, 14), q51, null, ms), now = now, nowMs = ms)
        assertEquals("44 хв", m.heroText)
        assertEquals(true, m.spoken.contains("44 хвилини"))
    }
}
