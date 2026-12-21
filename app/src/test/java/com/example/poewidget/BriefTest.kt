package com.example.poewidget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BriefTest {

    private fun s(vararg parts: Pair<SlotState, Int>): List<SlotState> =
        parts.flatMap { (st, n) -> List(n) { st } }

    // Schedule sample for queue 5.1
    private val q51 = s(
        SlotState.OFF to 1, SlotState.SWITCH to 1, SlotState.ON to 10,
        SlotState.OFF to 6, SlotState.SWITCH to 1, SlotState.ON to 5,
        SlotState.OFF to 7, SlotState.SWITCH to 1, SlotState.ON to 4,
        SlotState.OFF to 7, SlotState.SWITCH to 1, SlotState.ON to 4,
    )

    @Test
    fun onAndOutageAt12() {
        val b = BriefLogic.of(q51, 11 * 60 + 16)
        assertEquals(SlotState.ON, b.state)
        assertEquals("12:00", b.big)
        assertEquals("відключення", b.label)
        assertEquals("через 44 хв", b.eta)
    }

    @Test
    fun countdownShrinksAsTimePasses() {
        assertEquals("через 44 хв", BriefLogic.of(q51, 11 * 60 + 16).eta)
        assertEquals("через 14 хв", BriefLogic.of(q51, 11 * 60 + 46).eta)
        assertEquals("через 1 хв", BriefLogic.of(q51, 11 * 60 + 59).eta)
    }

    @Test
    fun offShowsReturnWindow() {
        val b = BriefLogic.of(q51, 13 * 60)
        assertEquals(SlotState.OFF, b.state)
        assertEquals("15:30–16:00", b.big)
        assertEquals("увімкнення", b.label)
        assertEquals("через 2 год 30 хв", b.eta)
    }

    @Test
    fun switchWindowShowsLatestTime() {
        val b = BriefLogic.of(q51, 9 * 60 + 10)
        assertEquals(SlotState.SWITCH, b.state)
        assertEquals("09:30", b.big)
        assertEquals("будь-якої хвилини", b.eta)
    }

    @Test
    fun noMoreOutagesTonight() {
        val b = BriefLogic.of(q51, 23 * 60 + 50)
        assertEquals(SlotState.ON, b.state)
        assertEquals("до 24:00", b.big)
        assertNull(b.eta)
    }

    @Test
    fun etaFormatting() {
        assertEquals("зараз", BriefLogic.eta(0))
        assertEquals("через 5 хв", BriefLogic.eta(5))
        assertEquals("через 1 год", BriefLogic.eta(60))
        assertEquals("через 1 год 5 хв", BriefLogic.eta(65))
    }

    @Test
    fun allOffAcrossTwoDaysReportsTomorrow() {
        val allOff = List(96) { SlotState.OFF }
        val b = BriefLogic.of(allOff, 23 * 60)
        assertEquals(SlotState.OFF, b.state)
        assertEquals("Завтра", b.big)
        assertEquals("світла не буде", b.label)
        assertNull(b.eta)
    }

    @Test
    fun emptySlotsDoesNotCrash() {
        val b = BriefLogic.of(emptyList(), 12 * 60)
        assertEquals("—", b.big)
    }
}
