package com.example.poewidget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/**
 * Tests use synthetic HTML matching the structure of provider response.
 */
class OutageTest {

    private fun s(vararg parts: Pair<SlotState, Int>): List<SlotState> =
        parts.flatMap { (st, n) -> List(n) { st } }

    // Sample schedule for queue 5.1
    private val q51 = s(
        SlotState.OFF to 1, SlotState.SWITCH to 1, SlotState.ON to 10,
        SlotState.OFF to 6, SlotState.SWITCH to 1, SlotState.ON to 5,
        SlotState.OFF to 7, SlotState.SWITCH to 1, SlotState.ON to 4,
        SlotState.OFF to 7, SlotState.SWITCH to 1, SlotState.ON to 4,
    )

    private fun cls(st: SlotState) = when (st) {
        SlotState.ON -> "gpv-s1"
        SlotState.OFF -> "gpv-s2"
        SlotState.SWITCH -> "gpv-s3"
    }

    private fun row(q: String, slots: List<SlotState>) =
        "<tr><td class=\"gpv-q\" title=\"Черга\">$q</td>" +
            slots.joinToString("") { "<td class=\"gpv-c ${cls(it)} gpv-h\" title=\"x\"></td>" } + "</tr>"

    private val html =
        "<div class=\"gpvinfodetail\"> У зв'язку зі складною ситуацією <b>14 грудня 2026 року</b><br>" +
            "<style>.gpv-q{color:red}</style><table><thead><tr><th class=\"gpv-q\">Черга</th></tr></thead><tbody>" +
            row("4.2", List(48) { SlotState.ON }) + row("5.1", q51) + row("5.2", List(48) { SlotState.ON }) +
            "</tbody></table>" +
            "<table class=\"gpv-vtable\"><tr><th class=\"gpv-t\">00:00</th></tr></table>" +
            "<div>Оновлено: 14 грудня 2026 09:26</div></div>"

    @Test
    fun parsesDateUpdatedAndSlots() {
        val p = PoeParser.parse(html, "5.1")
        assertEquals(LocalDate.of(2026, 12, 14), p.date)
        assertEquals("14 грудня 2026 09:26", p.siteUpdated)
        assertNotNull(p.slots)
        assertEquals(48, p.slots!!.size)
        assertEquals(q51, p.slots)
    }

    @Test
    fun missingQueueGivesNullSlots() {
        assertNull(PoeParser.parse(html, "3.3").slots)
    }

    @Test
    fun groupsIntervals() {
        val iv = OutageLogic.group(q51).map { Triple(OutageLogic.hhmm(it.start), OutageLogic.hhmm(it.end), it.state) }
        assertEquals(Triple("00:00", "00:30", SlotState.OFF), iv[0])
        assertEquals(Triple("06:00", "09:00", SlotState.OFF), iv[3])
        assertEquals(Triple("12:00", "15:30", SlotState.OFF), iv[6])
        assertEquals(Triple("18:00", "21:30", SlotState.OFF), iv[9])
        assertEquals(Triple("22:00", "24:00", SlotState.ON), iv[11])
        assertEquals(12, iv.size)
    }

    @Test
    fun at1116PowerIsOnAndOutageAt12() {
        val st = OutageLogic.describe(q51, 11 * 60 + 16)
        assertEquals(SlotState.ON, st.state)
        assertTrue(st.detail.contains("12:00"))
        assertTrue(st.detail.contains("44 хв"))
    }

    @Test
    fun at1300PowerIsOffAndReturnsBetween1530And1600() {
        val st = OutageLogic.describe(q51, 13 * 60)
        assertEquals(SlotState.OFF, st.state)
        assertTrue(st.detail.contains("15:30"))
        assertTrue(st.detail.contains("16:00"))
        assertEquals("через 2 год 30 хв", st.note)
    }

    @Test
    fun at0910IsSwitchWindow() {
        val st = OutageLogic.describe(q51, 9 * 60 + 10)
        assertEquals(SlotState.SWITCH, st.state)
        assertTrue(st.detail.contains("09:00"))
        assertTrue(st.detail.contains("09:30"))
    }

    @Test
    fun at2350NoMoreOutages() {
        val st = OutageLogic.describe(q51, 23 * 60 + 50)
        assertEquals(SlotState.ON, st.state)
        assertEquals("До кінця доби відключень немає", st.detail)
    }

    @Test
    fun parsesMultipleSchedulesForTodayAndTomorrow() {
        val q51Tomorrow = List(48) { if (it in 12..20) SlotState.OFF else SlotState.ON }
        val multiHtml = """
            <div class="gpvinfodetail"> Графік на <b>14 грудня 2026 року</b>
              <table><tbody>${row("5.1", q51)}</tbody></table>
            </div>
            <div class="gpvinfodetail"> Графік на <b>15 грудня 2026 року</b>
              <table><tbody>${row("5.1", q51Tomorrow)}</tbody></table>
            </div>
        """.trimIndent()

        val pages = PoeParser.parseAll(multiHtml, "5.1")
        assertEquals(2, pages.size)
        assertEquals(LocalDate.of(2026, 12, 14), pages[0].date)
        assertEquals(q51, pages[0].slots)

        assertEquals(LocalDate.of(2026, 12, 15), pages[1].date)
        assertEquals(q51Tomorrow, pages[1].slots)
    }

    @Test
    fun ignoresOtherQueuesAndExtractsOnlyQueue51() {
        val otherQueueHtml = """
            <div class="gpvinfodetail"> <b>14 грудня 2026 року</b>
              <table><tbody>
                ${row("1.1", List(48) { SlotState.OFF })}
                ${row("5.1", q51)}
                ${row("6.2", List(48) { SlotState.OFF })}
              </tbody></table>
            </div>
        """.trimIndent()

        val pages = PoeParser.parseAll(otherQueueHtml, "5.1")
        assertEquals(1, pages.size)
        assertEquals(q51, pages[0].slots)
        assertNull(PoeParser.parse(otherQueueHtml, "5.2").slots)
    }

    @Test
    fun presenterBuildsTomorrowModel() {
        val todayDate = LocalDate.of(2026, 12, 14)
        val tomorrowDate = todayDate.plusDays(1)
        val tomorrowSlots = List(48) { if (it in 24..30) SlotState.OFF else SlotState.ON }
        val cached = CachedData(
            date = todayDate,
            slots = q51,
            siteUpdated = "14 грудня 2026 10:00",
            fetchedAt = System.currentTimeMillis(),
            nextDate = tomorrowDate,
            nextSlots = tomorrowSlots,
        )
        val now = java.time.ZonedDateTime.of(2026, 12, 14, 12, 0, 0, 0, KYIV)
        val model = Presenter.build(cached, now = now)

        assertTrue(model.tomorrowPublished)
        assertEquals(tomorrowDate, model.tomorrowDate)
        assertEquals(tomorrowSlots, model.tomorrowSlots)
        assertNotNull(model.tomorrowIntervals)
        assertEquals(210, model.tomorrowOffMinutes)
    }

    @Test
    fun parsesPerBlockUpdatedTimestamp() {
        val q51Tomorrow = List(48) { SlotState.ON }
        val multiHtml = """
            <div class="gpvinfodetail"> Графік на <b>14 грудня 2026 року</b>
              <div>Оновлено: 14 грудня 2026 09:00</div>
              <table><tbody>${row("5.1", q51)}</tbody></table>
            </div>
            <div class="gpvinfodetail"> Графік на <b>15 грудня 2026 року</b>
              <div>Оновлено: 14 грудня 2026 16:45</div>
              <table><tbody>${row("5.1", q51Tomorrow)}</tbody></table>
            </div>
        """.trimIndent()

        val pages = PoeParser.parseAll(multiHtml, "5.1")
        assertEquals(2, pages.size)
        assertEquals("14 грудня 2026 09:00", pages[0].siteUpdated)
        assertEquals("14 грудня 2026 16:45", pages[1].siteUpdated)
    }
}
