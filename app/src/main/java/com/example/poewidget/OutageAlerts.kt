package com.example.poewidget

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import java.time.LocalDate
import java.time.ZonedDateTime

object OutageAlerts {
    const val CHANNEL_OFF_WARN = "poe_outage_soon_v2"
    const val CHANNEL_POWER_ON = "poe_power_on_v2"
    const val CHANNEL_TOMORROW_PUB = "poe_tomorrow_v2"
    const val CHANNEL_SCHEDULE_CHANGED = "poe_changed_v2"
    const val EXTRA_OPEN_TAB = "open_tab"

    private const val PREFS = "poe_alerts"
    private const val EXTRA_KEY = "alert_key"
    private const val EXTRA_EVENT_MS = "event_ms"
    private const val EXTRA_TITLE = "alert_title"
    private const val EXTRA_BODY = "alert_body"
    private const val EXTRA_KIND = "alert_kind"
    private const val EXTRA_OPEN_TOMORROW = "open_tomorrow"

    const val NOTIF_ID_OFF_WARN = 1001
    const val NOTIF_ID_POWER_ON = 1002
    const val NOTIF_ID_TOMORROW_PUB = 1003
    const val NOTIF_ID_TODAY_CHG = 1004
    const val NOTIF_ID_TOMORROW_CHG = 1005

    const val NOTIF_ID_TEST_OFF_WARN = 1091
    const val NOTIF_ID_TEST_POWER_ON = 1092
    const val NOTIF_ID_TEST_TOMORROW = 1093
    const val NOTIF_ID_TEST_CHANGED = 1094

    private fun p(ctx: Context) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun loadPrefs(ctx: Context): AlertPrefs {
        val sp = p(ctx)
        return AlertPrefs(
            offEnabled = sp.getBoolean("off_enabled", true),
            offLeadMin = sp.getInt("off_lead_min", 15),
            onEnabled = sp.getBoolean("on_enabled", true),
            tomorrowEnabled = sp.getBoolean("tomorrow_enabled", true),
            changeEnabled = sp.getBoolean("change_enabled", true),
        )
    }

    fun savePrefs(ctx: Context, prefs: AlertPrefs) {
        p(ctx).edit()
            .putBoolean("off_enabled", prefs.offEnabled)
            .putInt("off_lead_min", prefs.offLeadMin)
            .putBoolean("on_enabled", prefs.onEnabled)
            .putBoolean("tomorrow_enabled", prefs.tomorrowEnabled)
            .putBoolean("change_enabled", prefs.changeEnabled)
            .apply()
        reschedule(ctx)
    }

    fun ensureChannels(ctx: Context) {
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        // Delete all old channels (including v1 and legacy)
        listOf(
            "outage_warning", "outage_restoration", "schedule_tomorrow", "schedule_changed",
            "outage_events", "schedule_updates",
            "poe_outage_soon_v1", "poe_power_on_v1", "poe_tomorrow_v1", "poe_changed_v1"
        ).forEach { id ->
            try { nm.deleteNotificationChannel(id) } catch (_: Exception) {}
        }

        fun rawUri(resId: Int): Uri =
            Uri.parse("${ContentResolver.SCHEME_ANDROID_RESOURCE}://${ctx.packageName}/$resId")

        val soundOffWarn = rawUri(R.raw.outage_soon)
        val soundPowerOn = rawUri(R.raw.power_on)
        val soundTomorrow = rawUri(R.raw.tomorrow_schedule)
        val soundChanged = rawUri(R.raw.schedule_changed)

        val audioAttributes = AudioAttributes.Builder()
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .setUsage(AudioAttributes.USAGE_NOTIFICATION)
            .build()

        nm.createNotificationChannel(
            NotificationChannel(
                CHANNEL_OFF_WARN,
                "Скоро відключення",
                NotificationManager.IMPORTANCE_HIGH,
            ).apply {
                description = "Сповіщення за деякий час до відключення світла"
                setSound(soundOffWarn, audioAttributes)
                enableVibration(true)
                vibrationPattern = longArrayOf(0L, 500L, 200L, 500L, 200L, 500L)
            },
        )

        nm.createNotificationChannel(
            NotificationChannel(
                CHANNEL_POWER_ON,
                "Увімкнення світла",
                NotificationManager.IMPORTANCE_HIGH,
            ).apply {
                description = "Сповіщення про відновлення електропостачання"
                setSound(soundPowerOn, audioAttributes)
                enableVibration(true)
                vibrationPattern = longArrayOf(0L, 200L, 100L, 200L)
            },
        )

        nm.createNotificationChannel(
            NotificationChannel(
                CHANNEL_TOMORROW_PUB,
                "Графік на завтра",
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply {
                description = "Сповіщення про публікацію графіка на наступний день"
                setSound(soundTomorrow, audioAttributes)
                enableVibration(true)
                vibrationPattern = longArrayOf(0L, 250L)
            },
        )

        nm.createNotificationChannel(
            NotificationChannel(
                CHANNEL_SCHEDULE_CHANGED,
                "Графік змінено",
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply {
                description = "Сповіщення про будь-які зміни в розкладі на сьогодні чи завтра"
                setSound(soundChanged, audioAttributes)
                enableVibration(true)
                vibrationPattern = longArrayOf(0L, 200L, 150L, 500L)
            },
        )
    }

    fun areNotificationsEnabled(ctx: Context): Boolean =
        NotificationManagerCompat.from(ctx).areNotificationsEnabled()

    private fun sentKeys(ctx: Context): Set<String> =
        p(ctx).getString("sent_keys", "")
            ?.split('|')
            ?.filter { it.isNotEmpty() }
            ?.toSet()
            ?: emptySet()

    private fun markSent(ctx: Context, key: String) {
        val next = (sentKeys(ctx) + key).toList().takeLast(20)
        p(ctx).edit().putString("sent_keys", next.joinToString("|")).apply()
    }

    private fun alarmPending(ctx: Context, alert: ScheduledAlert?): PendingIntent {
        val intent = Intent(ctx, AlertReceiver::class.java).apply {
            if (alert != null) {
                putExtra(EXTRA_KEY, alert.key)
                putExtra(EXTRA_EVENT_MS, alert.eventAtMs)
                putExtra(EXTRA_TITLE, alert.title)
                putExtra(EXTRA_BODY, alert.body)
                putExtra(EXTRA_KIND, alert.kind.name)
                putExtra(EXTRA_OPEN_TOMORROW, alert.openTomorrowTab)
            }
        }
        return PendingIntent.getBroadcast(
            ctx,
            101,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    fun cancelAlarm(ctx: Context) {
        val app = ctx.applicationContext
        val am = app.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        am.cancel(alarmPending(app, null))
    }

    /** Schedules a single exact wake-up alarm for the next upcoming outage or restoration alert. */
    fun reschedule(ctx: Context) {
        val app = ctx.applicationContext
        ensureChannels(app)
        val prefs = loadPrefs(app)
        val alert = NotificationLogic.nextAlert(
            c0 = Cache.load(app),
            prefs = prefs,
            now = ZonedDateTime.now(KYIV),
            sentKeys = sentKeys(app),
        )
        if (alert == null) {
            cancelAlarm(app)
            return
        }
        val am = app.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pi = alarmPending(app, alert)
        try {
            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, alert.triggerAtMs, pi)
        } catch (_: Exception) {
            try {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, alert.triggerAtMs, pi)
            } catch (_: Exception) {
                am.set(AlarmManager.RTC_WAKEUP, alert.triggerAtMs, pi)
            }
        }
    }

    /** Called by RefreshWorker right after a successful schedule save. */
    fun onScheduleUpdated(ctx: Context, old: CachedData?, merged: CachedData) {
        val app = ctx.applicationContext
        ensureChannels(app)
        val prefs = loadPrefs(app)
        val today = LocalDate.now(KYIV)
        val sp = p(app)
        val notifiedTomorrowDate = sp.getString("tomorrow_pub_date", "")
            ?.ifEmpty { null }
            ?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        val todayStr = today.toString()
        val tomorrowDate = today.plusDays(1)
        val tomorrowStr = tomorrowDate.toString()
        val lastTodaySig = sp.getString("today_sig", null).takeIf { sp.getString("today_sig_date", null) == todayStr }
        val lastTomorrowSig = sp.getString("tomorrow_sig", null).takeIf { sp.getString("tomorrow_sig_date", null) == tomorrowStr }

        val changes = NotificationLogic.detectChanges(
            old0 = old,
            newData = merged,
            prefs = prefs,
            today = today,
            notifiedTomorrowDate = notifiedTomorrowDate,
            lastTodaySig = lastTodaySig,
            lastTomorrowSig = lastTomorrowSig,
        )

        val edit = sp.edit()
        if (merged.date == today && merged.slots != null) {
            edit.putString("today_sig_date", todayStr)
            edit.putString("today_sig", NotificationLogic.scheduleSig(merged.slots))
        }
        if (merged.nextDate == tomorrowDate && merged.nextSlots != null) {
            edit.putString("tomorrow_sig_date", tomorrowStr)
            edit.putString("tomorrow_sig", NotificationLogic.scheduleSig(merged.nextSlots))
        }

        for (ch in changes) {
            val (channelId, id) = when (ch.kind) {
                ScheduleChangeKind.TOMORROW_PUBLISHED -> {
                    edit.putString("tomorrow_pub_date", tomorrowDate.toString())
                    CHANNEL_TOMORROW_PUB to NOTIF_ID_TOMORROW_PUB
                }
                ScheduleChangeKind.TODAY_CHANGED -> CHANNEL_SCHEDULE_CHANGED to NOTIF_ID_TODAY_CHG
                ScheduleChangeKind.TOMORROW_CHANGED -> CHANNEL_SCHEDULE_CHANGED to NOTIF_ID_TOMORROW_CHG
            }
            post(
                ctx = app,
                channelId = channelId,
                notificationId = id,
                title = ch.title,
                body = ch.body,
                openTomorrowTab = ch.openTomorrowTab,
            )
        }
        edit.apply()
        reschedule(app)
    }

    fun sendTest(ctx: Context, type: Int = 1) {
        val app = ctx.applicationContext
        ensureChannels(app)
        when (type) {
            1 -> post(
                ctx = app,
                channelId = CHANNEL_OFF_WARN,
                notificationId = NOTIF_ID_TEST_OFF_WARN,
                title = "Тест: Скоро відключення",
                body = "Відключення черги 5.1 через 15 хв (12:00–15:30)",
                openTomorrowTab = false,
            )
            2 -> post(
                ctx = app,
                channelId = CHANNEL_POWER_ON,
                notificationId = NOTIF_ID_TEST_POWER_ON,
                title = "Тест: Увімкнення світла",
                body = "Світло відновлено за графіком о 16:00",
                openTomorrowTab = false,
            )
            3 -> post(
                ctx = app,
                channelId = CHANNEL_TOMORROW_PUB,
                notificationId = NOTIF_ID_TEST_TOMORROW,
                title = "Тест: Графік на завтра",
                body = "Доступний графік на завтра: без світла 3 год",
                openTomorrowTab = true,
            )
            4 -> post(
                ctx = app,
                channelId = CHANNEL_SCHEDULE_CHANGED,
                notificationId = NOTIF_ID_TEST_CHANGED,
                title = "Тест: Графік змінено",
                body = "Змінився графік на сьогодні: Було 2 год → стало 3 год (+1 год)",
                openTomorrowTab = false,
            )
        }
    }

    internal fun post(
        ctx: Context,
        channelId: String,
        notificationId: Int,
        title: String,
        body: String,
        openTomorrowTab: Boolean,
    ) {
        if (!areNotificationsEnabled(ctx)) return
        val tapIntent = Intent(ctx, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_OPEN_TAB, if (openTomorrowTab) 1 else 0)
        }
        val pi = PendingIntent.getActivity(
            ctx,
            notificationId,
            tapIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val priority = if (channelId == CHANNEL_OFF_WARN || channelId == CHANNEL_POWER_ON) {
            NotificationCompat.PRIORITY_HIGH
        } else {
            NotificationCompat.PRIORITY_DEFAULT
        }
        val notification = NotificationCompat.Builder(ctx, channelId)
            .setSmallIcon(R.drawable.pw_ic_bolt)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(priority)
            .setAutoCancel(true)
            .setContentIntent(pi)
            .build()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(ctx, android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        try {
            NotificationManagerCompat.from(ctx).notify(notificationId, notification)
        } catch (e: SecurityException) {
            Log.w("OutageAlerts", "Notification permission denied", e)
        }
    }

    internal fun handleAlarm(ctx: Context, intent: Intent) {
        val key = intent.getStringExtra(EXTRA_KEY) ?: return
        val eventMs = intent.getLongExtra(EXTRA_EVENT_MS, 0L)
        val title = intent.getStringExtra(EXTRA_TITLE) ?: return
        val body = intent.getStringExtra(EXTRA_BODY) ?: return
        val kindStr = intent.getStringExtra(EXTRA_KIND) ?: AlertKind.OFF_WARN.name
        val kind = runCatching { AlertKind.valueOf(kindStr) }.getOrDefault(AlertKind.OFF_WARN)
        val openTomorrow = intent.getBooleanExtra(EXTRA_OPEN_TOMORROW, false)
        val nowMs = System.currentTimeMillis()
        val stale = eventMs > 0L && nowMs - eventMs > NotificationLogic.MAX_LATENESS_MS
        if (!stale && key !in sentKeys(ctx)) {
            markSent(ctx, key)
            val channelId = if (kind == AlertKind.OFF_WARN) CHANNEL_OFF_WARN else CHANNEL_POWER_ON
            val notifId = if (kind == AlertKind.OFF_WARN) NOTIF_ID_OFF_WARN else NOTIF_ID_POWER_ON
            post(ctx, channelId, notifId, title, body, openTomorrow)
        }
        reschedule(ctx)
    }
}

class AlertReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        OutageAlerts.handleAlarm(context.applicationContext, intent)
    }
}
