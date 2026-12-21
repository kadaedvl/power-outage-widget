package com.example.poewidget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.ActionParameters
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.color.ColorProvider
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle

private typealias GColor = androidx.glance.unit.ColorProvider

class OutageWidget : GlanceAppWidget() {

    override val sizeMode = SizeMode.Responsive(setOf(MINI, SMALL, ROW, CARD, MID, TALL, XL))

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val model = Presenter.build(Cache.load(context), refresh = RefreshState.read(context))
        provideContent { WidgetContent(model) }
    }

    companion object {
        val MINI = DpSize(110.dp, 50.dp)    // 2×1
        val SMALL = DpSize(110.dp, 110.dp)  // 2×2
        val ROW = DpSize(250.dp, 50.dp)     // 4×1
        val CARD = DpSize(250.dp, 110.dp)   // 4×2 компактний
        val MID = DpSize(250.dp, 130.dp)    // + шкала доби і рядок «Далі»
        val TALL = DpSize(250.dp, 170.dp)   // + шкала з годинами і 2 наступні відключення
        val XL = DpSize(250.dp, 220.dp)     // + 3 наступні відключення
    }
}

private fun cp(day: Color, night: Color): GColor = ColorProvider(day, night)

private class Ink(c: ToneColors) {
    val bg: GColor = cp(c.bgDay, c.bgNight)
    val fg: GColor = cp(c.fgDay, c.fgNight)
    val sub: GColor = cp(c.subDay, c.subNight)
    val accent: GColor = cp(c.accentDay, c.accentNight)
    val chip: GColor = cp(c.chipDay, c.chipNight)
}

private fun isNight(ctx: Context): Boolean =
    (ctx.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES

/** Calculates font size based on text length, available width, and system font scale. */
private fun fitSp(
    text: String,
    maxWidthDp: Float,
    maxSp: Float,
    fontScale: Float = 1f,
    minSp: Float = 10f,
): Float {
    val scale = fontScale.coerceAtLeast(1f)
    return (maxWidthDp / (text.length.coerceAtLeast(1) * 0.58f * scale)).coerceIn(minSp, maxSp / scale)
}

@Composable
private fun WidgetContent(m: WidgetModel) {
    val c = Palette.of(m.tone)
    val ink = Ink(c)
    val context = LocalContext.current
    val size = LocalSize.current

    val base = GlanceModifier
        .fillMaxSize()
        .background(ink.bg)
        .cornerRadius(28.dp)
        .clickable(actionStartActivity(Intent(context, MainActivity::class.java)))
        .semantics { contentDescription = m.spoken }

    when {
        size.width < 200.dp && size.height < 90.dp -> MiniLayout(m, ink, base)
        size.width < 200.dp -> SmallLayout(m, ink, base)
        size.height < 90.dp -> RowLayout(m, ink, base)
        size.height >= 165.dp -> CardLayout(m, c, ink, base, mode = 2, rows = if (size.height >= 215.dp) 3 else 2)
        size.height >= 125.dp -> CardLayout(m, c, ink, base, mode = 1, rows = 0)
        else -> CardLayout(m, c, ink, base, mode = 0, rows = 0)
    }
}

@Composable
private fun Hero(text: String, ink: Ink, maxSp: Float, widthDp: Float, minSp: Float = 10f) {
    val fontScale = LocalContext.current.resources.configuration.fontScale
    Text(
        text,
        style = TextStyle(
            color = ink.fg,
            fontSize = fitSp(text, widthDp, maxSp, fontScale, minSp).sp,
            fontWeight = FontWeight.Bold,
        ),
        maxLines = 1,
    )
}

@Composable
private fun IconDot(m: WidgetModel, ink: Ink, sizeDp: Int) {
    Box(
        modifier = GlanceModifier.size(sizeDp.dp).background(ink.chip).cornerRadius((sizeDp / 2).dp),
        contentAlignment = Alignment.Center,
    ) {
        Image(
            provider = ImageProvider(Presenter.iconRes(m.tone)),
            contentDescription = null,
            modifier = GlanceModifier.size((sizeDp * 0.58f).dp),
            colorFilter = ColorFilter.tint(ink.accent),
        )
    }
}

@Composable
private fun StatusChip(m: WidgetModel, ink: Ink) {
    Row(
        modifier = GlanceModifier
            .background(ink.chip)
            .cornerRadius(16.dp)
            .padding(start = 7.dp, end = 11.dp, top = 5.dp, bottom = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Image(
            provider = ImageProvider(Presenter.iconRes(m.tone)),
            contentDescription = null,
            modifier = GlanceModifier.size(16.dp),
            colorFilter = ColorFilter.tint(ink.accent),
        )
        Spacer(GlanceModifier.width(5.dp))
        Text(
            m.headlineShort,
            style = TextStyle(color = ink.fg, fontSize = 13.sp, fontWeight = FontWeight.Bold),
            maxLines = 1,
        )
    }
}

@Composable
private fun RefreshIcon(m: WidgetModel, ink: Ink, sizeDp: Int) {
    val amber = cp(Color(0xFFFFD54F), Color(0xFFFFC107))
    val dark = cp(Color(0xFF3E2A00), Color(0xFF3E2A00))
    val bg = if (m.attention) amber else ink.chip
    val tint = if (m.attention) dark else ink.fg
    Box(
        modifier = GlanceModifier
            .size(48.dp)
            .clickable(actionRunCallback<RefreshAction>())
            .semantics { contentDescription = if (m.failed) "Не вдалося оновити. Повторити" else "Оновити дані" },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = GlanceModifier
                .size(sizeDp.dp)
                .background(bg)
                .cornerRadius((sizeDp / 2).dp),
            contentAlignment = Alignment.Center,
        ) {
            Image(
                provider = ImageProvider(R.drawable.pw_ic_refresh),
                contentDescription = null,
                modifier = GlanceModifier.size((sizeDp * 0.58f).dp),
                colorFilter = ColorFilter.tint(tint),
            )
        }
    }
}

// ── 2×1 ──
@Composable
private fun MiniLayout(m: WidgetModel, ink: Ink, base: GlanceModifier) {
    Row(
        modifier = base.padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconDot(m, ink, 24)
        Spacer(GlanceModifier.width(6.dp))
        Hero(m.heroShort, ink, maxSp = 20f, widthDp = 58f, minSp = 9f)
    }
}

// ── 2×2 ──
@Composable
private fun SmallLayout(m: WidgetModel, ink: Ink, base: GlanceModifier) {
    Box(modifier = base, contentAlignment = Alignment.TopEnd) {
        Column(modifier = GlanceModifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 10.dp)) {
            Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                IconDot(m, ink, 28)
            }
            Spacer(GlanceModifier.defaultWeight())
            Text(
                m.headlineShort,
                style = TextStyle(color = ink.fg, fontSize = 12.sp, fontWeight = FontWeight.Bold),
                maxLines = 1,
            )
            Hero(m.heroShort, ink, maxSp = 28f, widthDp = 86f, minSp = 10f)
            Text(
                m.shortCaption,
                style = TextStyle(color = ink.sub, fontSize = 11.sp, fontWeight = FontWeight.Medium),
                maxLines = 1,
            )
        }
        RefreshIcon(m, ink, sizeDp = 26)
    }
}

// ── 4×1 ──
@Composable
private fun RowLayout(m: WidgetModel, ink: Ink, base: GlanceModifier) {
    Row(
        modifier = base.padding(start = 12.dp, end = 2.dp, top = 1.dp, bottom = 1.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconDot(m, ink, 30)
        Spacer(GlanceModifier.width(8.dp))
        Column(modifier = GlanceModifier.defaultWeight()) {
            Text(
                m.headline,
                style = TextStyle(color = ink.fg, fontSize = 13.sp, fontWeight = FontWeight.Bold),
                maxLines = 1,
            )
            Text(
                if (m.failed) "Немає зв'язку" else m.shortCaption,
                style = TextStyle(color = ink.sub, fontSize = 11.sp, fontWeight = FontWeight.Medium),
                maxLines = 1,
            )
        }
        Hero(m.heroShort, ink, maxSp = 24f, widthDp = 90f)
        RefreshIcon(m, ink, sizeDp = 24)
    }
}

// ── 4×2 і більше. mode: 0 — компакт, 1 — + шкала й «Далі», 2 — + години й список ──
@Composable
private fun CardLayout(m: WidgetModel, c: ToneColors, ink: Ink, base: GlanceModifier, mode: Int, rows: Int) {
    val padV = if (mode == 0) 12.dp else 10.dp
    Box(modifier = base, contentAlignment = Alignment.TopEnd) {
        Column(modifier = GlanceModifier.fillMaxSize().padding(horizontal = 14.dp, vertical = padV)) {
            Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                StatusChip(m, ink)
                Spacer(GlanceModifier.width(6.dp))
                if (m.attention || m.refreshing || mode == 2) {
                    Text(
                        m.status,
                        style = TextStyle(
                            color = ink.sub,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Medium,
                            textAlign = TextAlign.End,
                        ),
                        maxLines = 1,
                        modifier = GlanceModifier.defaultWeight(),
                    )
                } else {
                    Spacer(GlanceModifier.defaultWeight())
                }
                Spacer(GlanceModifier.width(34.dp))
            }
            Spacer(GlanceModifier.defaultWeight())
            Text(
                m.captionLine,
                style = TextStyle(color = ink.sub, fontSize = 12.sp, fontWeight = FontWeight.Medium),
                maxLines = 1,
            )
            Hero(m.heroText, ink, maxSp = if (mode == 0) 38f else 30f, widthDp = 220f)

        if (mode >= 1) {
            Spacer(GlanceModifier.height(4.dp))
            DayBar(m, c, heightDp = if (mode == 1) 10 else 12)
        }
        if (mode == 2) {
            Spacer(GlanceModifier.height(2.dp))
            Row(modifier = GlanceModifier.fillMaxWidth()) {
                val hours = listOf("00", "06", "12", "18", "24")
                hours.forEachIndexed { idx, h ->
                    Text(
                        h,
                        style = TextStyle(color = ink.sub, fontSize = 9.sp),
                        modifier = if (idx == hours.lastIndex) GlanceModifier else GlanceModifier.defaultWeight(),
                    )
                }
            }
            Spacer(GlanceModifier.height(5.dp))
            if (m.upcoming.isEmpty()) {
                Text(
                    "Далі відключень немає",
                    style = TextStyle(color = ink.sub, fontSize = 12.sp, fontWeight = FontWeight.Medium),
                    maxLines = 1,
                )
            } else {
                m.upcoming.take(rows).forEach { u ->
                    Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            (if (u.tomorrow) "завтра " else "") + u.range,
                            style = TextStyle(color = ink.fg, fontSize = 12.sp, fontWeight = FontWeight.Bold),
                            maxLines = 1,
                        )
                        Spacer(GlanceModifier.defaultWeight())
                        Text(
                            u.duration,
                            style = TextStyle(color = ink.sub, fontSize = 11.sp),
                            maxLines = 1,
                        )
                    }
                    Spacer(GlanceModifier.height(2.dp))
                }
            }
        }
        if (mode == 1) {
            Spacer(GlanceModifier.height(3.dp))
            val shown = m.upcoming.take(2).map { (if (it.tomorrow) "завтра " else "") + it.range }
            var line = shown.joinToString("  ·  ")
            if (shown.size > 1 && line.length > 30) line = shown.first()
            Text(
                if (shown.isEmpty()) "Далі відключень немає" else "Далі: $line",
                style = TextStyle(color = ink.sub, fontSize = 11.sp, fontWeight = FontWeight.Medium),
                maxLines = 1,
            )
        }
        }
        RefreshIcon(m, ink, sizeDp = 28)
    }
}

/** Renders timeline bar as a bitmap image to ensure consistent launcher rendering across different launchers. */
@Composable
private fun DayBar(m: WidgetModel, c: ToneColors, heightDp: Int) {
    val slots = m.timeline ?: return
    val ctx = LocalContext.current
    val night = isNight(ctx)
    val bmp = dayBarBitmap(slots, m.nowMinutes, night, c.fg(night).toArgb())
    Image(
        provider = ImageProvider(bmp),
        contentDescription = null,
        modifier = GlanceModifier.fillMaxWidth().height(heightDp.dp),
        contentScale = ContentScale.FillBounds,
    )
}

private fun dayBarBitmap(slots: List<SlotState>, nowMinutes: Int, night: Boolean, markColor: Int): Bitmap {
    val w = 720
    val h = 42
    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    val p = Paint(Paint.ANTI_ALIAS_FLAG)
    val r = RectF()
    val gap = 2f
    val cell = (w - gap * (slots.size - 1)) / slots.size
    val nowSlot = (nowMinutes / 30).coerceIn(0, slots.size - 1)
    for (i in slots.indices) {
        val (dayC, nightC) = Palette.bar(slots[i])
        p.color = (if (night) nightC else dayC).toArgb()
        p.alpha = if (i < nowSlot) 90 else 255
        val x = i * (cell + gap)
        r.set(x, 9f, x + cell, 33f)
        canvas.drawRoundRect(r, 3f, 3f, p)
    }
    // Current time marker
    val mx = (w * (nowMinutes / 1440f)).coerceIn(3f, w - 3f)
    p.color = markColor
    p.alpha = 255
    r.set(mx - 3f, 0f, mx + 3f, h.toFloat())
    canvas.drawRoundRect(r, 3f, 3f, p)
    return bmp
}

class RefreshAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        RefreshState.begin(context)
        Scheduler.refreshNow(context)
        Ticker.scheduleNext(context)
        OutageWidget().updateAll(context)
    }
}

class OutageWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = OutageWidget()

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        Scheduler.ensurePeriodic(context)
        Scheduler.refreshNow(context)
        Ticker.scheduleNext(context)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        when (intent.action) {
            AppWidgetManager.ACTION_APPWIDGET_UPDATE -> {
                Ticker.scheduleNext(context)
                Scheduler.ensurePeriodic(context)
            }
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_DATE_CHANGED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            -> {
                Ticker.scheduleNextIfHasWidgets(context)
                Scheduler.ensurePeriodic(context)
                OutageAlerts.reschedule(context)
                context.sendBroadcast(Intent(context, TickReceiver::class.java))
            }
            AppWidgetManager.ACTION_APPWIDGET_DISABLED -> Ticker.cancel(context)
        }
    }
}
