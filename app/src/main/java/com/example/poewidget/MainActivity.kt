package com.example.poewidget

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsetsController
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import androidx.compose.ui.graphics.toArgb

/**
 * Main activity displaying current status, schedule details, and background setup hints.
 */
class MainActivity : Activity() {
    private lateinit var content: LinearLayout
    private var night = false
    private var selectedTab = 0 // 0 = Сьогодні, 1 = Завтра
    private val ui = Handler(Looper.getMainLooper())

    private val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
    private val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

    private val renderLater = Runnable { render() }
    private val minuteTick = object : Runnable {
        override fun run() {
            render()
            ui.postDelayed(this, 60_000L - System.currentTimeMillis() % 60_000L + 300L)
        }
    }
    private val prefsListener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> scheduleRender() }

    private fun scheduleRender() {
        ui.removeCallbacks(renderLater)
        ui.postDelayed(renderLater, 150L)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        selectedTab = savedInstanceState?.getInt("selected_tab", 0)
            ?: intent?.getIntExtra(OutageAlerts.EXTRA_OPEN_TAB, 0)?.coerceIn(0, 1)
            ?: 0
        Scheduler.ensurePeriodic(this)
        Ticker.scheduleNextIfHasWidgets(this)
        OutageAlerts.reschedule(this)
        if (savedInstanceState == null) {
            RefreshState.begin(this)
            RefreshState.markAttempt(this)
            Scheduler.refreshNow(this)
        }

        night = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        @Suppress("DEPRECATION")
        window.statusBarColor = Ui.bg(night)
        @Suppress("DEPRECATION")
        window.navigationBarColor = Ui.bg(night)
        if (!night) {
            window.decorView.post {
                val light = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
                    WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
                window.insetsController?.setSystemBarsAppearance(light, light)
            }
        }
        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(16), dp(20), dp(40))
        }
        setContentView(
            ScrollView(this).apply {
                fitsSystemWindows = true
                isFillViewport = true
                setBackgroundColor(Ui.bg(night))
                addView(content)
            },
        )
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.hasExtra(OutageAlerts.EXTRA_OPEN_TAB)) {
            selectedTab = intent.getIntExtra(OutageAlerts.EXTRA_OPEN_TAB, 0).coerceIn(0, 1)
            render()
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt("selected_tab", selectedTab)
    }

    override fun onResume() {
        super.onResume()
        getSharedPreferences("poe_cache", MODE_PRIVATE).registerOnSharedPreferenceChangeListener(prefsListener)
        getSharedPreferences("poe_state", MODE_PRIVATE).registerOnSharedPreferenceChangeListener(prefsListener)
        Ticker.scheduleNextIfHasWidgets(this)
        Ticker.refreshIfStale(this)
        ui.removeCallbacks(minuteTick)
        ui.post(minuteTick)
    }

    override fun onPause() {
        super.onPause()
        getSharedPreferences("poe_cache", MODE_PRIVATE).unregisterOnSharedPreferenceChangeListener(prefsListener)
        getSharedPreferences("poe_state", MODE_PRIVATE).unregisterOnSharedPreferenceChangeListener(prefsListener)
        ui.removeCallbacks(minuteTick)
        ui.removeCallbacks(renderLater)
    }

    // ── допоміжні ──
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun rounded(color: Int, radiusDp: Int) = GradientDrawable().apply {
        cornerRadius = dp(radiusDp).toFloat()
        setColor(color)
    }

    private fun face(name: String) = Typeface.create(name, Typeface.NORMAL)

    private fun tv(text: String, sp: Float, color: Int, font: String = "sans-serif") = TextView(this).apply {
        this.text = text
        textSize = sp
        setTextColor(color)
        typeface = face(font)
    }

    private fun lp(w: Int, h: Int, topDp: Int = 0) =
        LinearLayout.LayoutParams(w, h).apply { topMargin = dp(topDp) }

    private fun rippleColor(fg: Int): ColorStateList {
        val alpha = 0x26
        val color = (fg and 0x00FFFFFF) or (alpha shl 24)
        return ColorStateList.valueOf(color)
    }

    private fun buttonA11y(selected: Boolean? = null) = object : View.AccessibilityDelegate() {
        override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfo) {
            super.onInitializeAccessibilityNodeInfo(host, info)
            info.className = Button::class.java.name
            if (selected != null) info.isSelected = selected
        }
    }

    private fun pill(
        label: String,
        bg: Int,
        fg: Int,
        selected: Boolean? = null,
        a11yLabel: String? = null,
        onClick: () -> Unit,
    ) = TextView(this).apply {
        text = label
        textSize = 15f
        gravity = Gravity.CENTER
        typeface = face("sans-serif-medium")
        setTextColor(fg)
        minHeight = dp(48)
        setPadding(dp(20), 0, dp(20), 0)
        val shape = rounded(bg, 24)
        background = RippleDrawable(rippleColor(fg), shape, shape)
        isFocusable = true
        isClickable = true
        if (selected != null) isSelected = selected
        if (a11yLabel != null) contentDescription = a11yLabel
        accessibilityDelegate = buttonA11y(selected)
        setOnClickListener { onClick() }
    }

    private fun textButton(label: String, color: Int, onClick: () -> Unit) = TextView(this).apply {
        text = label
        textSize = 14f
        gravity = Gravity.CENTER
        typeface = face("sans-serif-medium")
        setTextColor(color)
        minHeight = dp(48)
        setPadding(dp(12), 0, dp(12), 0)
        val mask = rounded(0xFFFFFFFF.toInt(), 24)
        background = RippleDrawable(rippleColor(color), null, mask)
        isFocusable = true
        isClickable = true
        accessibilityDelegate = buttonA11y()
        setOnClickListener { onClick() }
    }

    private fun formatDate(date: java.time.LocalDate): String {
        val months = listOf(
            "січня", "лютого", "березня", "квітня", "травня", "червня",
            "липня", "серпня", "вересня", "жовтня", "листопада", "грудня",
        )
        return "${date.dayOfMonth} ${months[date.monthValue - 1]}"
    }

    // ── стан фонової роботи ──
    private fun isIgnoringBatteryOptimizations(): Boolean {
        val pm = getSystemService(POWER_SERVICE) as PowerManager
        return pm.isIgnoringBatteryOptimizations(packageName)
    }

    private fun requestIgnoreBatteryOptimizations() {
        try {
            startActivity(
                Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                    data = Uri.parse("package:$packageName")
                },
            )
        } catch (_: Exception) {
            try {
                startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
            } catch (_: Exception) {
                openAppDetailsSettings()
            }
        }
    }

    /** Opens Samsung battery management settings if available, falling back to app details. */
    private fun openSamsungBattery() {
        val targets = listOf(
            ComponentName("com.samsung.android.lool", "com.samsung.android.sm.battery.ui.BatteryActivity"),
            ComponentName("com.samsung.android.lool", "com.samsung.android.sm.ui.battery.BatteryActivity"),
        )
        for (t in targets) {
            try {
                startActivity(Intent().setComponent(t))
                return
            } catch (_: Exception) {
            }
        }
        openAppDetailsSettings()
    }

    private fun openAppDetailsSettings() {
        try {
            startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                    data = Uri.parse("package:$packageName")
                },
            )
        } catch (_: Exception) {
        }
    }

    private fun pinWidget() {
        val mgr = AppWidgetManager.getInstance(this)
        if (mgr.isRequestPinAppWidgetSupported) {
            mgr.requestPinAppWidget(ComponentName(this, OutageWidgetReceiver::class.java), null, null)
        }
    }

    // ── малювання ──
    private fun render() {
        content.removeAllViews()
        val m = Presenter.build(Cache.load(this), refresh = RefreshState.read(this))
        val text = Ui.text(night)
        val sub = Ui.sub(night)
        val tc = Palette.of(m.tone)
        val fg = tc.fg(night).toArgb()
        val tsub = tc.sub(night).toArgb()
        val accent = tc.accent(night).toArgb()
        val chip = tc.chip(night).toArgb()

        // Заголовок
        content.addView(tv("Світло Полтава", 24f, text, "sans-serif-medium"), lp(MATCH, WRAP))
        content.addView(tv("Черга $QUEUE · Полтаваобленерго", 13f, sub), lp(MATCH, WRAP, 2))

        // ── Перемикач Вкладок: «Сьогодні» / «Завтра» ──
        val tabRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        val todayActive = selectedTab == 0
        val todayBg = if (todayActive) Ui.action(night) else Ui.card(night)
        val todayFg = if (todayActive) Ui.onAction(night) else Ui.text(night)

        val tomorrowActive = selectedTab == 1
        val tomorrowBg = if (tomorrowActive) Ui.action(night) else Ui.card(night)
        val tomorrowFg = if (tomorrowActive) Ui.onAction(night) else Ui.text(night)

        val tomorrowPillLabel = if (m.tomorrowPublished) "Завтра •" else "Завтра"
        val tomorrowA11y = if (m.tomorrowPublished) "Завтра, графік опубліковано" else "Завтра, ще не опубліковано"

        tabRow.addView(
            pill("Сьогодні", todayBg, todayFg, selected = todayActive, a11yLabel = "Сьогодні") {
                if (selectedTab != 0) {
                    selectedTab = 0
                    render()
                }
            },
            LinearLayout.LayoutParams(0, WRAP, 1f).apply { marginEnd = dp(6) },
        )
        tabRow.addView(
            pill(tomorrowPillLabel, tomorrowBg, tomorrowFg, selected = tomorrowActive, a11yLabel = tomorrowA11y) {
                if (selectedTab != 1) {
                    selectedTab = 1
                    render()
                }
            },
            LinearLayout.LayoutParams(0, WRAP, 1f).apply { marginStart = dp(6) },
        )
        content.addView(tabRow, lp(MATCH, WRAP, 16))

        if (selectedTab == 0) {
            renderToday(m, tc, fg, tsub, accent, chip, text, sub)
        } else {
            renderTomorrow(m, text, sub)
        }

        // ── Сповіщення ──
        renderNotificationsCard(text, sub)

        // ── Фонова робота (Samsung One UI 3.1: «присипання» застосунків) ──
        val batteryOk = isIgnoringBatteryOptimizations()
        val uiPrefs = getSharedPreferences("poe_ui", MODE_PRIVATE)
        val sleepDone = uiPrefs.getBoolean("sleep_hint_done", false)
        if (batteryOk && sleepDone) {
            content.addView(
                tv("✓ Фонова робота налаштована — відлік не зупиниться", 13f, Ui.ok(night)),
                lp(MATCH, WRAP, 24),
            )
        } else {
            val warn = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(18), dp(16), dp(18), dp(10))
                background = rounded(Ui.warnBg(night), 24)
            }
            val wt = Ui.warnText(night)
            warn.addView(tv("Щоб віджет не відставав на Samsung", 17f, wt, "sans-serif-medium"), lp(MATCH, WRAP))
            warn.addView(
                tv("One UI присипляє фонові застосунки, і відлік може зупинитися. Потрібно один раз налаштувати.", 14f, wt),
                lp(MATCH, WRAP, 6),
            )
            if (!batteryOk) {
                warn.addView(tv("1. Дозвольте роботу без обмежень батареї.", 14f, wt), lp(MATCH, WRAP, 10))
                warn.addView(pill("Дозволити", wt, Ui.warnBg(night)) { requestIgnoreBatteryOptimizations() }, lp(MATCH, WRAP, 10))
            }
            warn.addView(
                tv(
                    (if (batteryOk) "" else "2. ") +
                        "Додайте «Світло Полтава» у «Ніколи не присипати»: Догляд за пристроєм → Акумулятор → " +
                        "Обмеження у фоновому режимі.",
                    14f, wt,
                ),
                lp(MATCH, WRAP, 12),
            )
            warn.addView(pill("Відкрити налаштування Samsung", wt, Ui.warnBg(night)) { openSamsungBattery() }, lp(MATCH, WRAP, 10))
            warn.addView(
                textButton("Усе зроблено", wt) {
                    uiPrefs.edit().putBoolean("sleep_hint_done", true).apply()
                    render()
                },
                lp(MATCH, WRAP, 2),
            )
            content.addView(warn, lp(MATCH, WRAP, 24))
        }

        // ── Віджет ──
        content.addView(tv("Віджет на екрані", 18f, text, "sans-serif-medium"), lp(MATCH, WRAP, 28))
        content.addView(
            tv("Він сам рахує час до відключення чи увімкнення — навіть без інтернету.", 14f, sub),
            lp(MATCH, WRAP, 6),
        )
        val pinSupported = AppWidgetManager.getInstance(this).isRequestPinAppWidgetSupported
        if (pinSupported) {
            content.addView(pill("Додати віджет", Ui.action(night), Ui.onAction(night)) { pinWidget() }, lp(MATCH, WRAP, 14))
        } else {
            content.addView(
                tv("Утримуйте порожнє місце на головному екрані → «Віджети» → «Світло Полтава».", 14f, sub),
                lp(MATCH, WRAP, 8),
            )
        }
        content.addView(
            tv("Підказка: натисніть кнопку ⟳ на віджеті, щоб оновити дані негайно. Натискання на сам віджет відкриває застосунок.", 12f, sub),
            lp(MATCH, WRAP, 10),
        )
    }

    private fun openNotificationSettings() {
        try {
            startActivity(
                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                    putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
                },
            )
        } catch (_: Exception) {
            openAppDetailsSettings()
        }
    }

    private fun alertSwitchRow(
        label: String,
        checked: Boolean,
        textColor: Int,
        onToggle: (Boolean) -> Unit,
    ): View {
        val action = Ui.action(night)
        val offTrack = if (night) 0xFF3A3F47.toInt() else 0xFFC6CBD4.toInt()
        val offThumb = if (night) 0xFFAEB5C2.toInt() else 0xFFFFFFFF.toInt()
        val states = arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf())
        return Switch(this).apply {
            text = label
            textSize = 15f
            setTextColor(textColor)
            typeface = face("sans-serif")
            isChecked = checked
            minHeight = dp(48)
            setPadding(dp(4), dp(4), dp(4), dp(4))
            thumbTintList = ColorStateList(states, intArrayOf(action, offThumb))
            trackTintList = ColorStateList(states, intArrayOf((action and 0x00FFFFFF) or 0x66000000, offTrack))
            setOnCheckedChangeListener { _, isChecked -> onToggle(isChecked) }
        }
    }

    private fun renderNotificationsCard(text: Int, sub: Int) {
        val prefs = OutageAlerts.loadPrefs(this)
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(10), dp(18), dp(14))
            background = rounded(Ui.card(night), 24)
        }
        val head = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        val topRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        topRow.addView(tv("Сповіщення", 18f, text, "sans-serif-medium"), LinearLayout.LayoutParams(0, WRAP, 1f))
        topRow.addView(
            textButton("Налаштування", Ui.action(night)) {
                openNotificationSettings()
            },
            lp(WRAP, WRAP),
        )
        head.addView(topRow, lp(MATCH, WRAP))

        val testRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        val testLabels = listOf("1. Вимкн", "2. Увімк", "3. Завтра", "4. Зміна")
        testLabels.forEachIndexed { idx, label ->
            val type = idx + 1
            val btn = pill(
                label = label,
                bg = Ui.bg(night),
                fg = Ui.action(night),
                a11yLabel = "Тест сповіщення $label",
            ) {
                if (OutageAlerts.areNotificationsEnabled(this)) {
                    OutageAlerts.sendTest(this, type)
                } else {
                    openNotificationSettings()
                }
            }.apply {
                textSize = 12f
                minHeight = dp(38)
                setPadding(dp(6), 0, dp(6), 0)
            }
            testRow.addView(
                btn,
                LinearLayout.LayoutParams(0, WRAP, 1f).apply {
                    if (idx > 0) marginStart = dp(4)
                },
            )
        }
        head.addView(testRow, lp(MATCH, WRAP, 8))
        card.addView(head, lp(MATCH, WRAP))

        if (!OutageAlerts.areNotificationsEnabled(this)) {
            val wt = Ui.warnText(night)
            val warn = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(14), dp(12), dp(14), dp(12))
                background = rounded(Ui.warnBg(night), 16)
            }
            warn.addView(tv("Сповіщення вимкнені в налаштуваннях телефону.", 13f, wt), lp(MATCH, WRAP))
            warn.addView(
                pill("Увімкнути", wt, Ui.warnBg(night)) { openNotificationSettings() },
                lp(MATCH, WRAP, 8),
            )
            card.addView(warn, lp(MATCH, WRAP, 4))
        }

        card.addView(
            alertSwitchRow("Перед відключенням", prefs.offEnabled, text) {
                OutageAlerts.savePrefs(this, prefs.copy(offEnabled = it))
                render()
            },
            lp(MATCH, WRAP, 2),
        )
        if (prefs.offEnabled) {
            val leadRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(dp(4), 0, dp(4), dp(6))
            }
            val options = listOf(0 to "В момент", 10 to "10 хв", 15 to "15 хв", 30 to "30 хв")
            options.forEachIndexed { idx, (min, label) ->
                val active = prefs.offLeadMin == min
                val bg = if (active) Ui.action(night) else Ui.bg(night)
                val fg = if (active) Ui.onAction(night) else sub
                val chip = pill(
                    label = label,
                    bg = bg,
                    fg = fg,
                    selected = active,
                    a11yLabel = if (min == 0) "У момент відключення" else "За $label до відключення",
                ) {
                    if (!active) {
                        OutageAlerts.savePrefs(this, prefs.copy(offLeadMin = min))
                        render()
                    }
                }.apply {
                    textSize = 13f
                    minHeight = dp(48)
                    setPadding(dp(6), 0, dp(6), 0)
                }
                leadRow.addView(
                    chip,
                    LinearLayout.LayoutParams(0, WRAP, 1f).apply {
                        if (idx > 0) marginStart = dp(6)
                    },
                )
            }
            card.addView(leadRow, lp(MATCH, WRAP))
        }
        card.addView(
            alertSwitchRow("Коли світло мають увімкнути", prefs.onEnabled, text) {
                OutageAlerts.savePrefs(this, prefs.copy(onEnabled = it))
                render()
            },
            lp(MATCH, WRAP),
        )
        card.addView(
            alertSwitchRow("Коли з'явиться графік на завтра", prefs.tomorrowEnabled, text) {
                OutageAlerts.savePrefs(this, prefs.copy(tomorrowEnabled = it))
                render()
            },
            lp(MATCH, WRAP),
        )
        card.addView(
            alertSwitchRow("При зміні графіка", prefs.changeEnabled, text) {
                OutageAlerts.savePrefs(this, prefs.copy(changeEnabled = it))
                render()
            },
            lp(MATCH, WRAP),
        )

        content.addView(card, lp(MATCH, WRAP, 24))
    }

    private fun renderToday(
        m: WidgetModel,
        tc: ToneColors,
        fg: Int,
        tsub: Int,
        accent: Int,
        chip: Int,
        text: Int,
        sub: Int,
    ) {
        // ── Головна картка: статус → відлік → шкала доби ──
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(20), dp(22), dp(8))
            background = rounded(tc.bg(night).toArgb(), 28)
        }
        val head = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        head.addView(
            ImageView(this).apply {
                setImageResource(Presenter.iconRes(m.tone))
                setColorFilter(accent)
                setPadding(dp(10), dp(10), dp(10), dp(10))
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(chip)
                }
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            },
            lp(dp(44), dp(44)),
        )
        head.addView(
            tv(m.headline, 20f, fg, "sans-serif-medium"),
            LinearLayout.LayoutParams(0, WRAP, 1f).apply { marginStart = dp(12) },
        )
        card.addView(head, lp(MATCH, WRAP))

        card.addView(tv(m.heroText, 52f, fg, "sans-serif-light"), lp(MATCH, WRAP, 18))
        card.addView(tv(m.captionLine, 15f, tsub), lp(MATCH, WRAP, 2))

        m.timeline?.let { slots ->
            card.addView(DayBar(this, slots, m.nowMinutes, night, tsub, fg), lp(MATCH, WRAP, 20))
        }

        val foot = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        foot.addView(
            tv(m.status.ifEmpty { "Дані ще не завантажено" }, 12f, tsub),
            LinearLayout.LayoutParams(0, WRAP, 1f),
        )
        foot.addView(
            textButton(if (m.refreshing) "Оновлюю…" else if (m.failed) "Повторити" else "Оновити", accent) {
                if (!m.refreshing) {
                    RefreshState.begin(this)
                    Scheduler.refreshNow(this)
                    render()
                }
            },
            lp(WRAP, WRAP),
        )
        card.addView(foot, lp(MATCH, WRAP, 4))
        content.addView(card, lp(MATCH, WRAP, 16))

        // ── Графік: лише відключення ──
        m.intervals?.let { list ->
            val outages = list.filter { it.state != SlotState.ON }
            val offMinutes = list.filter { it.state == SlotState.OFF }.sumOf { (it.end - it.start) * 30 }
            val title = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.BOTTOM
            }
            title.addView(tv("Сьогодні", 18f, text, "sans-serif-medium"), LinearLayout.LayoutParams(0, WRAP, 1f))
            if (offMinutes > 0) {
                title.addView(tv("без світла ${OutageLogic.dur(offMinutes)}", 13f, sub), lp(WRAP, WRAP))
            }
            content.addView(title, lp(MATCH, WRAP, 24))

            val listCard = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(6), dp(6), dp(6), dp(6))
                background = rounded(Ui.card(night), 24)
            }
            if (outages.isEmpty()) {
                listCard.addView(
                    tv("Відключень за графіком немає", 15f, sub).apply { setPadding(dp(12), dp(14), dp(12), dp(14)) },
                    lp(MATCH, WRAP),
                )
            } else {
                outages.forEach { iv -> listCard.addView(outageRow(iv, m, tc, isToday = true), lp(MATCH, WRAP, 2)) }
            }
            content.addView(listCard, lp(MATCH, WRAP, 10))
        }
    }

    private fun renderTomorrow(
        m: WidgetModel,
        text: Int,
        sub: Int,
    ) {
        if (m.tomorrowPublished && m.tomorrowSlots != null && m.tomorrowDate != null) {
            val dateLabel = formatDate(m.tomorrowDate)
            val list = m.tomorrowIntervals ?: emptyList()
            val outages = list.filter { it.state != SlotState.ON }
            val offMinutes = m.tomorrowOffMinutes
            val tomorrowTone = when {
                offMinutes > 0 -> Tone.BAD
                outages.isNotEmpty() -> Tone.WARN
                else -> Tone.GOOD
            }
            val ttc = Palette.of(tomorrowTone)
            val tfg = ttc.fg(night).toArgb()
            val ttsub = ttc.sub(night).toArgb()
            val taccent = ttc.accent(night).toArgb()
            val tchip = ttc.chip(night).toArgb()

            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(22), dp(20), dp(22), dp(8))
                background = rounded(ttc.bg(night).toArgb(), 28)
            }

            val head = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            head.addView(
                ImageView(this).apply {
                    setImageResource(Presenter.iconRes(tomorrowTone))
                    setColorFilter(taccent)
                    setPadding(dp(10), dp(10), dp(10), dp(10))
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.OVAL
                        setColor(tchip)
                    }
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                },
                lp(dp(44), dp(44)),
            )
            head.addView(
                tv("Завтра · $dateLabel", 20f, tfg, "sans-serif-medium"),
                LinearLayout.LayoutParams(0, WRAP, 1f).apply { marginStart = dp(12) },
            )
            card.addView(head, lp(MATCH, WRAP))

            val summaryText = if (offMinutes > 0) "без світла ${OutageLogic.dur(offMinutes)}" else "Відключень немає"
            card.addView(tv(summaryText, 32f, tfg, "sans-serif-light"), lp(MATCH, WRAP, 16))

            // DayBar for tomorrow WITHOUT current time marker line (nowMinutes = -1)
            card.addView(DayBar(this, m.tomorrowSlots, -1, night, ttsub, tfg), lp(MATCH, WRAP, 16))

            val foot = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            foot.addView(
                tv(m.status.ifEmpty { "Опубліковано" }, 12f, ttsub),
                LinearLayout.LayoutParams(0, WRAP, 1f),
            )
            foot.addView(
                textButton(if (m.refreshing) "Оновлюю…" else if (m.failed) "Повторити" else "Оновити", taccent) {
                    if (!m.refreshing) {
                        RefreshState.begin(this)
                        Scheduler.refreshNow(this)
                        render()
                    }
                },
                lp(WRAP, WRAP),
            )
            card.addView(foot, lp(MATCH, WRAP, 4))
            content.addView(card, lp(MATCH, WRAP, 16))

            // ── Список відключень на завтра ──
            val title = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.BOTTOM
            }
            title.addView(tv("Графік на $dateLabel", 18f, text, "sans-serif-medium"), LinearLayout.LayoutParams(0, WRAP, 1f))
            if (offMinutes > 0) {
                title.addView(tv("без світла ${OutageLogic.dur(offMinutes)}", 13f, sub), lp(WRAP, WRAP))
            }
            content.addView(title, lp(MATCH, WRAP, 24))

            val listCard = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(6), dp(6), dp(6), dp(6))
                background = rounded(Ui.card(night), 24)
            }
            if (outages.isEmpty()) {
                listCard.addView(
                    tv("Відключень за графіком немає", 15f, sub).apply { setPadding(dp(12), dp(14), dp(12), dp(14)) },
                    lp(MATCH, WRAP),
                )
            } else {
                outages.forEach { iv -> listCard.addView(outageRow(iv, m, ttc, isToday = false), lp(MATCH, WRAP, 2)) }
            }
            content.addView(listCard, lp(MATCH, WRAP, 10))

        } else {
            // «Завтра не опубліковано»
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(22), dp(20), dp(22), dp(16))
                background = rounded(Ui.card(night), 28)
            }
            card.addView(tv("Завтра", 14f, sub, "sans-serif-medium"), lp(MATCH, WRAP))
            card.addView(tv("На завтра ще не опубліковано", 20f, text, "sans-serif-medium"), lp(MATCH, WRAP, 6))
            card.addView(
                tv("Інформація про графік на завтра зазвичай з'являється на сайті Полтаваобленерго у другій половині дня.", 14f, sub),
                lp(MATCH, WRAP, 8),
            )
            val foot = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            foot.addView(
                tv(m.status.ifEmpty { "Очікуємо публікації" }, 12f, sub),
                LinearLayout.LayoutParams(0, WRAP, 1f),
            )
            foot.addView(
                textButton(if (m.refreshing) "Оновлюю…" else if (m.failed) "Повторити" else "Оновити", Ui.action(night)) {
                    if (!m.refreshing) {
                        RefreshState.begin(this)
                        Scheduler.refreshNow(this)
                        render()
                    }
                },
                lp(WRAP, WRAP),
            )
            card.addView(foot, lp(MATCH, WRAP, 12))
            content.addView(card, lp(MATCH, WRAP, 16))
        }
    }

    private fun outageRow(iv: Interval, m: WidgetModel, tc: ToneColors, isToday: Boolean = true): View {
        val isNow = isToday && m.nowSlot >= iv.start && m.nowSlot < iv.end
        val isPast = isToday && iv.end <= m.nowSlot
        val (dayC, nightC) = Palette.bar(iv.state)
        val barColor = (if (night) nightC else dayC).toArgb()
        val titleColor = if (isPast) (if (night) 0xFF9BA1AD.toInt() else 0xFF5B616D.toInt()) else Ui.text(night)
        val subColor = if (isPast) (if (night) 0xFF8D94A1.toInt() else 0xFF68707C.toInt()) else Ui.sub(night)
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(10), dp(14), dp(10))
            if (isNow) background = rounded(tc.chip(night).toArgb(), 18)
        }
        row.addView(
            View(this).apply {
                background = rounded(barColor, 2)
                if (isPast) alpha = 0.45f
            },
            LinearLayout.LayoutParams(dp(4), dp(36)),
        )
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(
            tv("${OutageLogic.clock(iv.start)} – ${OutageLogic.endClock(iv.end)}", 17f, titleColor, "sans-serif-medium"),
            lp(WRAP, WRAP),
        )
        col.addView(
            tv(Presenter.slotLabel(iv.state) + if (isNow) " · зараз" else "", 12f, subColor),
            lp(WRAP, WRAP),
        )
        row.addView(col, LinearLayout.LayoutParams(0, WRAP, 1f).apply { marginStart = dp(12) })
        row.addView(tv(OutageLogic.dur((iv.end - iv.start) * 30), 14f, subColor), lp(WRAP, WRAP))
        return row
    }
}

/** 24-hour timeline bar with 48 half-hour slots and optional current minute marker. */
private class DayBar(
    context: Context,
    private val slots: List<SlotState>,
    private val nowMinutes: Int, // if < 0, don't draw marker and don't dim past slots
    private val night: Boolean,
    private val labelColor: Int,
    private val markColor: Int,
) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
    private val d = context.resources.displayMetrics.density

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), (42 * d).toInt())
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val gap = 1.2f * d
        val barTop = 6f * d
        val barH = 12f * d
        val cell = (w - gap * (slots.size - 1)) / slots.size
        val nowSlot = if (nowMinutes >= 0) (nowMinutes / 30).coerceIn(0, slots.size - 1) else -1
        for (i in slots.indices) {
            val (dayC, nightC) = Palette.bar(slots[i])
            paint.color = (if (night) nightC else dayC).toArgb()
            paint.alpha = if (nowMinutes >= 0 && i < nowSlot) 90 else 255
            val x = i * (cell + gap)
            rect.set(x, barTop, x + cell, barTop + barH)
            canvas.drawRoundRect(rect, 1.5f * d, 1.5f * d, paint)
        }
        if (nowMinutes >= 0) {
            val mx = w * (nowMinutes / 1440f)
            paint.color = markColor
            paint.alpha = 255
            rect.set(mx - 1.5f * d, 0f, mx + 1.5f * d, barTop + barH + 4f * d)
            canvas.drawRoundRect(rect, 1.5f * d, 1.5f * d, paint)
        }

        paint.color = labelColor
        paint.alpha = 255
        paint.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        paint.textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 10f, resources.displayMetrics)
        val y = barTop + barH + 6f * d + paint.textSize
        listOf("00", "06", "12", "18", "24").forEachIndexed { i, label ->
            val tw = paint.measureText(label)
            val x = when (i) {
                0 -> 0f
                4 -> w - tw
                else -> w * i / 4f - tw / 2f
            }
            canvas.drawText(label, x, y, paint)
        }
    }
}
