package com.example.poewidget

import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit

data class FetchResult(
    val todayPage: ParsedPage?,
    val tomorrowPage: ParsedPage?,
)

object PoeClient {
    private const val DYNAMIC_URL = "https://www.poe.pl.ua/customs/dynamicgpv-info.php"
    private const val STATIC_URL = "https://www.poe.pl.ua/customs/newgpv-info.php"
    private const val UA =
        "Mozilla/5.0 (Linux; Android 14; Pixel 7) AppleWebKit/537.36 (KHTML, like Gecko) " +
            "Chrome/126.0.0.0 Mobile Safari/537.36"

    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .callTimeout(30, TimeUnit.SECONDS)
        .build()

    private fun Request.Builder.withHeaders(referer: String): Request.Builder =
        header("Accept", "application/json, text/javascript, */*; q=0.01")
            .header("Accept-Language", "uk,en;q=0.9")
            .header("Cache-Control", "no-cache")
            .header("X-Requested-With", "XMLHttpRequest")
            .header("Referer", referer)
            .header("User-Agent", UA)

    private fun getDynamic(): String? {
        val req = Request.Builder().url(DYNAMIC_URL).get()
            .withHeaders("https://www.poe.pl.ua/").build()
        return http.newCall(req).execute().use { if (it.isSuccessful) it.body?.string() else null }
    }

    private fun postStatic(day: LocalDate): String? {
        val d = day.format(DateTimeFormatter.ofPattern("dd-MM-yyyy"))
        val body = FormBody.Builder().add("seldate", "{\"date_in\":\"$d\"}").build()
        val req = Request.Builder().url(STATIC_URL).post(body)
            .withHeaders("https://www.poe.pl.ua/disconnection/power-outages/").build()
        return http.newCall(req).execute().use { if (it.isSuccessful) it.body?.string() else null }
    }

    /** Fetches schedules for both today and tomorrow (queue 5.1). */
    fun fetchSchedules(queue: String = QUEUE): FetchResult {
        val today = LocalDate.now(KYIV)
        val tomorrow = today.plusDays(1)

        var todayPage: ParsedPage? = null
        var tomorrowPage: ParsedPage? = null

        // Try dynamic GET request first
        val dynamicHtml: String? = try { getDynamic() } catch (_: Exception) { null }
        if (dynamicHtml != null) {
            val pages = PoeParser.parseAll(dynamicHtml, queue)
            todayPage = pages.firstOrNull { it.date == today && it.slots != null }
            tomorrowPage = pages.firstOrNull { it.date == tomorrow && it.slots != null }
        }

        // Fallback for today if not found in dynamic
        if (todayPage == null) {
            val staticTodayHtml: String? = try { postStatic(today) } catch (_: Exception) { null }
            if (staticTodayHtml != null) {
                val pages = PoeParser.parseAll(staticTodayHtml, queue)
                todayPage = pages.firstOrNull { it.date == today && it.slots != null }
                if (tomorrowPage == null) {
                    tomorrowPage = pages.firstOrNull { it.date == tomorrow && it.slots != null }
                }
            }
        }

        // Fetch tomorrow if not yet found
        if (tomorrowPage == null) {
            val staticTomorrowHtml: String? = try { postStatic(tomorrow) } catch (_: Exception) { null }
            if (staticTomorrowHtml != null) {
                val pages = PoeParser.parseAll(staticTomorrowHtml, queue)
                tomorrowPage = pages.firstOrNull { it.date == tomorrow && it.slots != null }
            }
        }

        return FetchResult(todayPage, tomorrowPage)
    }
}
