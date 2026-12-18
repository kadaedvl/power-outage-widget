package com.example.poewidget

import android.content.Context
import java.time.LocalDate

/**
 * Cached outage data. Stores today's schedule (date/slots) and optional next day schedule (nextDate/nextSlots)
 * for seamless midnight countdown rollover.
 */
data class CachedData(
    val date: LocalDate,
    val slots: List<SlotState>?,
    val siteUpdated: String?,
    val fetchedAt: Long,
    val nextDate: LocalDate? = null,
    val nextSlots: List<SlotState>? = null,
) {
    /** Rolls over cached schedule if date has advanced to nextDate without requiring a network request. */
    fun rolled(today: LocalDate): CachedData =
        if (date != today && nextDate == today) {
            CachedData(today, nextSlots, siteUpdated, fetchedAt, null, null)
        } else {
            this
        }
}

object Cache {
    private const val PREFS = "poe_cache"

    private fun enc(s: SlotState): Char = when (s) {
        SlotState.ON -> '1'
        SlotState.OFF -> '0'
        SlotState.SWITCH -> '2'
    }

    private fun dec(c: Char): SlotState = when (c) {
        '1' -> SlotState.ON
        '0' -> SlotState.OFF
        else -> SlotState.SWITCH
    }

    private fun pack(l: List<SlotState>?): String = l?.map { enc(it) }?.joinToString("") ?: ""

    private fun unpack(s: String?): List<SlotState>? =
        if (s != null && s.length == 48) s.map { dec(it) } else null

    fun save(ctx: Context, d: CachedData) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("date", d.date.toString())
            .putString("slots", pack(d.slots))
            .putString("site", d.siteUpdated ?: "")
            .putLong("fetched", d.fetchedAt)
            .putString("next_date", d.nextDate?.toString() ?: "")
            .putString("next_slots", pack(d.nextSlots))
            .apply()
    }

    fun load(ctx: Context): CachedData? {
        val p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val date = try {
            LocalDate.parse(p.getString("date", null) ?: return null)
        } catch (e: Exception) {
            return null
        }
        val nextDate = try {
            p.getString("next_date", "")?.ifEmpty { null }?.let { LocalDate.parse(it) }
        } catch (e: Exception) {
            null
        }
        val site = p.getString("site", "")?.ifEmpty { null }
        return CachedData(
            date = date,
            slots = unpack(p.getString("slots", "")),
            siteUpdated = site,
            fetchedAt = p.getLong("fetched", 0L),
            nextDate = nextDate,
            nextSlots = unpack(p.getString("next_slots", "")),
        )
    }
}
