# PoeWidget — Power Outage Schedule Widget for Android

An Android home screen widget built with Jetpack Glance that displays current power outage schedules and countdowns for Poltava, Ukraine (Poltavaoblenergo), specifically configured for queue **5.1** and **Samsung Galaxy A50 (SM-A505FN/DS, Android 11, One UI 3.x)**.

The app directly fetches public schedule data from `https://www.poe.pl.ua` on the device without requiring a custom backend server.

---

## Features

- **Home Screen Widget**: Displays current power status, next scheduled outage or restoration time, and countdown.
- **24-Hour Visual Timeline**: Displays half-hour status slots for the day with current time indicator.
- **Minute-by-Minute Countdown**: Updates countdown timers locally without unnecessary network requests.
- **Midnight Rollover**: Seamlessly rolls over to the next day's schedule when available.
- **Background Refresh**: Periodically updates data via WorkManager and exact alarms.
- **Custom Notifications & Sounds**: 4 distinct notification channels with custom `.ogg` audio files and specific vibration patterns:
  1. **Soon Outage**: Alarm sound, 3 long vibrations.
  2. **Power Restoration**: Pleasant sound, 2 short vibrations.
  3. **Tomorrow Schedule Published**: Soft sound, 1 short vibration.
  4. **Schedule Changed**: Noticeable sound, short + long vibration.

---

## Technical Details & Requirements

- **Minimum Android Version**: Android 11 (API level 30)
- **Target Android Version**: Android 35 (Android 15)
- **Build System**: Gradle 8.7+ / AGP 8.7.3 / Kotlin 2.0.21
- **Key Libraries Used**:
  - [Jetpack Glance](https://developer.android.com/jetpack/compose/glance) (`androidx.glance:glance-appwidget`) — App Widget UI
  - [WorkManager](https://developer.android.com/topic/libraries/architecture/workmanager) (`androidx.work:work-runtime-ktx`) — Background periodic updates
  - [Kotlin Coroutines](https://github.com/Kotlin/kotlinx.coroutines) — Async execution
  - [OkHttp](https://square.github.io/okhttp/) (`com.squareup.okhttp3:okhttp`) — HTTP client
  - [Jsoup](https://jsoup.org/) (`org.jsoup:jsoup`) — HTML parsing

---

## Configuration & Network Requirements

### Ukrainian IP Address Requirement
The target website (`www.poe.pl.ua`) requires a Ukrainian IP address. Requests originating from non-Ukrainian IP addresses or VPN servers outside Ukraine may fail to connect or time out.

### Target Queue Number
The app is configured for queue **5.1**.

### Samsung One UI Battery Optimization Note
Samsung One UI aggressively terminates background processes and alarms. To ensure reliable widget updates and notification timers:
1. Exclude PoeWidget from battery saver / battery optimization restrictions.
2. Add PoeWidget to "Never sleeping apps" in Device Care → Battery → Background usage limits.

---

## Building the Project

1. Clone this repository.
2. Open the project in Android Studio or terminal.
3. Allow Gradle sync to complete.
4. Build the debug APK:
   ```bash
   ./gradlew assembleDebug
   ```
5. Build the release APK with resource shrinking:
   ```bash
   ./gradlew assembleRelease
   ```
6. Run unit tests:
   ```bash
   ./gradlew test
   ```

---

## Disclaimer

This is an unofficial, open-source application. It is not affiliated with, endorsed by, or sponsored by JSC "Poltavaoblenergo" (АТ "Полтаваобленерго"). All schedule data is retrieved from publicly available web pages on `poe.pl.ua`.

---

## License

This project is licensed under the MIT License — see the LICENSE file for details.
