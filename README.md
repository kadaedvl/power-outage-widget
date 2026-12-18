# PoeWidget — Power Outage Schedule Widget for Android

An Android home screen widget built with Jetpack Glance that displays current power outage schedules and countdowns for Poltava, Ukraine (Poltavaoblenergo).

The app directly fetches public schedule data from `https://www.poe.pl.ua` on the device without requiring a custom backend server.

---

## Features

- **Home Screen Widget**: Displays current power status, next scheduled outage or restoration time, and countdown.
- **24-Hour Visual Timeline**: Displays half-hour status slots for the day.
- **Minute-by-Minute Countdown**: Updates countdown timers locally without unnecessary network requests.
- **Midnight Rollover**: Seamlessly rolls over to the next day's schedule when available.
- **Background Refresh**: Periodically updates data via WorkManager.

---

## Screenshots

<!-- Add screenshots here -->
| Main Screen | Widget Preview |
| ----------- | -------------- |
| _Placeholder_ | _Placeholder_ |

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

### Changing Queue Number
By default, the app is set to queue **5.1**. To change the queue, update the `QUEUE` constant in `app/src/main/java/com/example/poewidget/OutageLogic.kt`:

```kotlin
const val QUEUE = "5.1" // Change to your queue number (e.g., "1.1", "2.2")
```

### Battery Optimization Note (Xiaomi / Huawei / Samsung)
Certain custom Android ROMs (such as MIUI/HyperOS, EMUI, or Samsung One UI) aggressively terminate background processes and alarms. To ensure reliable widget updates:
1. Exclude "Svitlo Poltava" (PoeWidget) from battery saver / battery optimization restrictions.
2. Allow background autostart / unrestricted background execution if prompted by OS settings.

---

## Building the Project

1. Clone this repository.
2. Open the project in Android Studio.
3. Allow Gradle sync to complete.
4. Build the debug APK using command line:
   ```bash
   ./gradlew assembleDebug
   ```
   Or run the `app` configuration directly from Android Studio onto a connected device or emulator.

*Note on Release Build*: The `release` build type in `app/build.gradle.kts` is configured to sign with the debug key for testing and local distribution.

---

## Disclaimer

This is an unofficial, open-source application. It is not affiliated with, endorsed by, or sponsored by JSC "Poltavaoblenergo" (АТ "Полтаваобленерго"). All schedule data is retrieved from publicly available web pages on `poe.pl.ua`.

---

## License

This project is licensed under the MIT License — see the [LICENSE](LICENSE) file for details.
