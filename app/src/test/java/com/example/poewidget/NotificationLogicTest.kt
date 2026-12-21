package com.example.poewidget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZonedDateTime

class NotificationLogicTest {

    private fun s(vararg parts: Pair<SlotState, Int>): List<SlotState> =
        parts.flatMap { (st, n) -> List(n) { st } }

    private val q51 = s(
        SlotState.OFF to 1, SlotState.SWITCH to 1, SlotState.ON to 10,
        SlotState.OFF to 6, SlotState.SWITCH to 1, SlotState.ON to 5,
        SlotState.OFF to 7, SlotState.SWITCH to 1, SlotState.ON to 4,
        SlotState.OFF to 7, SlotState.SWITCH to 1, SlotState.ON to 4,
    )

    private val today = LocalDate.of(2026, 12, 14)
    private val tomorrow = today.plusDays(1)

    @Test
    fun nextAlertWarnsBeforeOutage() {
        val now = ZonedDateTime.of(2026, 12, 14, 11, 0, 0, 0, KYIV)
        val cached = CachedData(today, q51, null, now.toInstant().toEpochMilli())
        val alert = NotificationLogic.nextAlert(cached, AlertPrefs(offLeadMin = 15), now)
        assertNotNull(alert)
        assertEquals(AlertKind.OFF_WARN, alert!!.kind)
        assertEquals("Скоро відключення · через 15 хв", alert.title)
        assertTrue(alert.body.contains("12:00–15:30"))
        assertEquals(
            ZonedDateTime.of(2026, 12, 14, 11, 45, 0, 0, KYIV).toInstant().toEpochMilli(),
            alert.triggerAtMs,
        )
    }

    @Test
    fun nextAlertNotifiesAtStartOfSwitchWindowNotTwice() {
        val now = ZonedDateTime.of(2026, 12, 14, 13, 0, 0, 0, KYIV)
        val cached = CachedData(today, q51, null, now.toInstant().toEpochMilli())
        val alert = NotificationLogic.nextAlert(cached, AlertPrefs(), now)
        assertNotNull(alert)
        assertEquals(AlertKind.POWER_ON, alert!!.kind)
        assertEquals("Можливе увімкнення", alert.title)
        assertTrue(alert.body.contains("15:30"))
        assertTrue(alert.body.contains("16:00"))

        val afterSwitch = ZonedDateTime.of(2026, 12, 14, 15, 45, 0, 0, KYIV)
        val next = NotificationLogic.nextAlert(cached, AlertPrefs(), afterSwitch, setOf(alert.key))
        assertNotNull(next)
        // Next event is the 18:00 outage warning, NOT another power-on at 16:00
        assertEquals(AlertKind.OFF_WARN, next!!.kind)
        assertTrue(next.body.contains("18:00"))
    }

    @Test
    fun nextAlertHandlesMidnightRolloverOutage() {
        val allOn = List(48) { SlotState.ON }
        val tomorrowOff = List(48) { if (it in 0..3) SlotState.OFF else SlotState.ON }
        val now = ZonedDateTime.of(2026, 12, 14, 23, 30, 0, 0, KYIV)
        val cached = CachedData(today, allOn, null, now.toInstant().toEpochMilli(), tomorrow, tomorrowOff)
        val alert = NotificationLogic.nextAlert(cached, AlertPrefs(offLeadMin = 15), now)
        assertNotNull(alert)
        assertEquals(AlertKind.OFF_WARN, alert!!.kind)
        assertTrue(alert.body.contains("Завтра 00:00–02:00"))
        assertEquals(
            ZonedDateTime.of(2026, 12, 14, 23, 45, 0, 0, KYIV).toInstant().toEpochMilli(),
            alert.triggerAtMs,
        )
    }

    @Test
    fun nextAlertMidnightRestorationNotLostOnReschedule() {
        val allOff = List(48) { SlotState.OFF }
        val tomorrowOn = List(48) { if (it in 0..3) SlotState.ON else SlotState.OFF }
        val now = ZonedDateTime.of(2026, 12, 14, 23, 50, 0, 0, KYIV)
        val cached = CachedData(today, allOff, null, now.toInstant().toEpochMilli(), tomorrow, tomorrowOn)
        val alert = NotificationLogic.nextAlert(cached, AlertPrefs(), now)
        assertNotNull(alert)
        assertEquals(AlertKind.POWER_ON, alert!!.kind)
        assertTrue(alert.body.contains("00:00"))
        assertEquals(
            ZonedDateTime.of(2026, 12, 15, 0, 0, 0, 0, KYIV).toInstant().toEpochMilli(),
            alert.triggerAtMs,
        )
    }

    @Test
    fun nextAlertSkipsSentKeyAndRespectsDisabledPrefs() {
        val now = ZonedDateTime.of(2026, 12, 14, 11, 0, 0, 0, KYIV)
        val cached = CachedData(today, q51, null, now.toInstant().toEpochMilli())
        val first = NotificationLogic.nextAlert(cached, AlertPrefs(offLeadMin = 15), now)!!
        val afterSkip = NotificationLogic.nextAlert(cached, AlertPrefs(offLeadMin = 15), now, setOf(first.key))
        assertNotNull(afterSkip)
        assertEquals(AlertKind.POWER_ON, afterSkip!!.kind)

        assertNull(NotificationLogic.nextAlert(cached, AlertPrefs(offEnabled = false, onEnabled = false), now))
    }

    @Test
    fun detectsTomorrowPublishedOnlyOnce() {
        val tSlots = List(48) { if (it in 12..15) SlotState.OFF else SlotState.ON }
        val old = CachedData(today, q51, null, 1L)
        val new = CachedData(today, q51, null, 2L, tomorrow, tSlots)

        val first = NotificationLogic.detectChanges(old, new, AlertPrefs(), today, null, null, null)
        assertEquals(1, first.size)
        assertEquals(ScheduleChangeKind.TOMORROW_PUBLISHED, first[0].kind)
        assertTrue(first[0].openTomorrowTab)
        assertTrue(first[0].body.contains("06:00–08:00"))

        val second = NotificationLogic.detectChanges(old, new, AlertPrefs(), today, tomorrow, null, null)
        assertTrue(second.isEmpty())
    }

    @Test
    fun detectsTodayAndTomorrowScheduleChanges() {
        val oldT = List(48) { if (it in 12..15) SlotState.OFF else SlotState.ON }
        val newT = List(48) { if (it in 12..17) SlotState.OFF else SlotState.ON }
        val modifiedToday = q51.toMutableList().apply { this[20] = SlotState.OFF }

        val old = CachedData(today, q51, null, 1L, tomorrow, oldT)
        val new = CachedData(today, modifiedToday, null, 2L, tomorrow, newT)

        val changes = NotificationLogic.detectChanges(old, new, AlertPrefs(), today, tomorrow, null, null)
        assertEquals(2, changes.size)
        assertEquals(ScheduleChangeKind.TODAY_CHANGED, changes[0].kind)
        assertEquals(ScheduleChangeKind.TOMORROW_CHANGED, changes[1].kind)
        assertTrue(changes[1].body.contains("2 год"))
        assertTrue(changes[1].body.contains("3 год"))
        assertTrue(changes[1].body.contains("+1 год"))
    }

    @Test
    fun firstFetchWithoutOldTodayDoesNotReportTodayChanged() {
        val new = CachedData(today, q51, null, 2L)
        val changes = NotificationLogic.detectChanges(null, new, AlertPrefs(), today, null, null, null)
        assertTrue(changes.isEmpty())
    }

    @Test
    fun respectsDisabledTomorrowAndChangeToggles() {
        val oldT = List(48) { if (it in 12..15) SlotState.OFF else SlotState.ON }
        val newT = List(48) { if (it in 12..17) SlotState.OFF else SlotState.ON }
        val old = CachedData(today, q51, null, 1L)
        val newPub = CachedData(today, q51, null, 2L, tomorrow, oldT)
        assertTrue(
            NotificationLogic.detectChanges(old, newPub, AlertPrefs(tomorrowEnabled = false), today, null, null, null).isEmpty(),
        )
        val newChg = CachedData(today, q51, null, 2L, tomorrow, newT)
        assertTrue(
            NotificationLogic.detectChanges(newPub, newChg, AlertPrefs(changeEnabled = false), today, tomorrow, null, null).isEmpty(),
        )
    }
}
