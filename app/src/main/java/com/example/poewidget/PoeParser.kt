package com.example.poewidget

import org.jsoup.Jsoup
import org.jsoup.nodes.Element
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

    fun parse(html: String, queue: String = QUEUE): ParsedPage {
        val pages = parseAll(html, queue)
        return pages.firstOrNull() ?: ParsedPage(null, null, null)
    }

    fun parseAll(html: String, queue: String = QUEUE): List<ParsedPage> {
        val doc = Jsoup.parse(html)
        val docUpdated = UPDATED_RE.find(doc.text())?.groupValues?.get(1)
        val q = queue.trim()

        val detailElements = doc.select("div.gpvinfodetail")
        val boxElements = doc.select("div.gpv-box")

        val results = mutableListOf<ParsedPage>()

        if (detailElements.isNotEmpty()) {
            for (detailEl in detailElements) {
                val date = parseDate(detailEl.text())
                var blockUpdated = UPDATED_RE.find(detailEl.text())?.groupValues?.get(1)
                // Check if queue table is inside detailEl or its immediate container
                var slots = extractSlots(detailEl, q)
                if (slots == null) {
                    val parent = detailEl.parent()
                    if (parent != null && parent.select("div.gpvinfodetail").size == 1) {
                        slots = extractSlots(parent, q)
                        if (blockUpdated == null) {
                            blockUpdated = UPDATED_RE.find(parent.text())?.groupValues?.get(1)
                        }
                    }
                }
                if (slots == null) {
                    // Try next element siblings until another gpvinfodetail
                    var sib = detailEl.nextElementSibling()
                    while (sib != null && !sib.hasClass("gpvinfodetail")) {
                        if (blockUpdated == null) {
                            blockUpdated = UPDATED_RE.find(sib.text())?.groupValues?.get(1)
                        }
                        if (slots == null) slots = extractSlots(sib, q)
                        if (slots != null && blockUpdated != null) break
                        sib = sib.nextElementSibling()
                    }
                }
                if (date != null || slots != null) {
                    results.add(ParsedPage(date, blockUpdated ?: docUpdated, slots))
                }
            }
        } else if (boxElements.isNotEmpty()) {
            for (boxEl in boxElements) {
                val date = parseDate(boxEl.text())
                val blockUpdated = UPDATED_RE.find(boxEl.text())?.groupValues?.get(1) ?: docUpdated
                val slots = extractSlots(boxEl, q)
                if (date != null || slots != null) {
                    results.add(ParsedPage(date, blockUpdated, slots))
                }
            }
        }

        if (results.isEmpty()) {
            val head = doc.selectFirst("div.gpvinfodetail")?.text() ?: doc.text()
            val date = parseDate(head)
            val slots = extractSlots(doc, q)
            if (date != null || slots != null) {
                results.add(ParsedPage(date, docUpdated, slots))
            }
        }

        return results.distinctBy { it.date to it.slots }
    }

    private fun parseDate(text: String): LocalDate? = DATE_RE.find(text)?.let { m ->
        try {
            LocalDate.of(
                m.groupValues[3].toInt(),
                MONTHS.getValue(m.groupValues[2].lowercase()),
                m.groupValues[1].toInt(),
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun extractSlots(container: Element, queue: String): List<SlotState>? {
        val q = queue.trim()
        val label = container.select("td.gpv-q").firstOrNull { it.text().trim() == q }
        val row = label?.parent() ?: return null
        val cells = row.select("td.gpv-c")
        if (cells.size != 48) return null
        return cells.mapNotNull { td ->
            val title = td.attr("title")
            when {
                td.hasClass("gpv-s1") || title.contains("Увімкнено", ignoreCase = true) || title.contains("Вмк", ignoreCase = true) -> SlotState.ON
                td.hasClass("gpv-s2") || title.contains("Вимкнено", ignoreCase = true) || title.contains("Вимк", ignoreCase = true) -> SlotState.OFF
                td.hasClass("gpv-s3") || title.contains("перемикань", ignoreCase = true) || title.contains("Перемик", ignoreCase = true) -> SlotState.SWITCH
                else -> null
            }
        }.takeIf { it.size == 48 }
    }
}
