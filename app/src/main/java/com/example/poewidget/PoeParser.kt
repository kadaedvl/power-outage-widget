package com.example.poewidget

import org.jsoup.Jsoup
import java.time.LocalDate

/** HTML parser for provider outage schedule response. */
object PoeParser {

    private val MONTHS = mapOf(
        "січня" to 1, "лютого" to 2, "березня" to 3, "квітня" to 4,
        "травня" to 5, "червня" to 6, "липня" to 7, "серпня" to 8,
        "вересня" to 9, "жовтня" to 10, "листопада" to 11, "грудня" to 12,
    )
    private val DATE_RE = Regex(
        "(\\d{1,2})\\s+(" + MONTHS.keys.joinToString("|") + ")\\s+(\\d{4})",
        RegexOption.IGNORE_CASE,
    )
    private val UPDATED_RE = Regex("Оновлено:\\s*(\\d{1,2}\\s+\\S+\\s+\\d{4}\\s+\\d{1,2}:\\d{2})")

    fun parse(html: String, queue: String): ParsedPage {
        val doc = Jsoup.parse(html)

        val head = doc.selectFirst("div.gpvinfodetail")?.text() ?: doc.text()
        val date = DATE_RE.find(head)?.let { m ->
            try {
                LocalDate.of(
                    m.groupValues[3].toInt(),
                    MONTHS.getValue(m.groupValues[2].lowercase()),
                    m.groupValues[1].toInt(),
                )
            } catch (e: Exception) {
                null
            }
        }
        val updated = UPDATED_RE.find(doc.text())?.groupValues?.get(1)

        // Queue row: <td class="gpv-q"> queue </td> followed by 48 slot cells (td.gpv-c)
        val q = queue.trim()
        val label = doc.select("td.gpv-q").firstOrNull { it.text().trim() == q }
        val slots = label?.parent()?.select("td.gpv-c")?.mapNotNull { td ->
            when {
                td.hasClass("gpv-s1") -> SlotState.ON
                td.hasClass("gpv-s2") -> SlotState.OFF
                td.hasClass("gpv-s3") -> SlotState.SWITCH
                else -> null
            }
        }?.takeIf { it.size == 48 }

        return ParsedPage(date, updated, slots)
    }
}
