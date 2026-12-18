package com.example.poewidget

import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit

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

    fun fetch(queue: String): ParsedPage? {
        val today = LocalDate.now(KYIV)
        var best: ParsedPage? = null
        val attempts: List<() -> String?> = listOf({ getDynamic() }, { postStatic(today) })
        for (attempt in attempts) {
            val html: String? = try {
                attempt()
            } catch (e: IOException) {
                null
            }
            if (html == null) continue
            val page = PoeParser.parse(html, queue)
            if (page.date == null) continue
            if (page.date == today) return page
            if (best == null) best = page
        }
        return best
    }

    /** Fetches schedule for a specific date (e.g. tomorrow). Returns null if not yet published. */
    fun fetchFor(day: LocalDate, queue: String): ParsedPage? {
        val html: String? = try {
            postStatic(day)
        } catch (e: IOException) {
            null
        }
        if (html == null) return null
        val page = PoeParser.parse(html, queue)
        return if (page.date == day) page else null
    }
}
