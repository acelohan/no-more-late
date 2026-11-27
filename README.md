# Commute Anti-Late

An Android app for getting ready, leaving home, and arriving at work on time. Set an arrival deadline and enter your prep and travel estimates to see when to get ready and when to leave. Open your route in Google Maps and track your on-time streak.

The Android app has three working tabs: **Countdown**, **Route**, and **History**. Start a commute from Countdown, use Route to save a manual estimate or open directions in Google Maps, and record the outcome with **I’m here!**. An unfinished commute is restored when the app reopens.

- [Product specification](product-spec.md)
- [Interactive UI reference](mockup.html) — open locally in a browser. The mockup loads Tailwind and fonts from external URLs and does not model Android background alarm behavior.

## Build and run

Use JDK 17 and install Android SDK Platform 36. Set `ANDROID_HOME` to the SDK directory or let Android Studio create a local `local.properties` file. The minimum supported Android version is Android 8.0 (API 26).

- **Windows:** run `.\gradlew.bat :app:assembleDebug`.
- **macOS/Linux:** run `sh ./gradlew :app:assembleDebug`.
- **Install on a running emulator:** use `:app:installDebug` with the same wrapper, then open **Commute Anti-Late**.

The debug APK is built at `app/build/outputs/apk/debug/app-debug.apk`.

The app uses Kotlin and Jetpack Compose Material 3, Preferences DataStore for settings, and Room for the current session and trip history. Motorcycle directions depend on Google Maps availability in the region.

Home and work addresses, settings, and trip history are stored on the device and excluded from Android backup and device transfer. When you tap **Open Google Maps**, the app passes the entered addresses and vehicle mode to Google Maps or the device's HTTPS handler.

## Background alerts

Open **Set up background alerts** on Countdown to enable notifications and, on Android 12 or later, allow the app under **Alarms & reminders**. If either setting is unavailable, reminders work while the app is open. System notification channel settings, alarm volume, and Do Not Disturb can affect audibility.

With access enabled, Android schedules individual prep, leave, and arrival-deadline alarms. **Stop alarm** on the deadline notification silences the alarm without ending the commute. **Reset** and **I’m here!** end the session and cancel pending alerts. After a reboot and first unlock, upcoming reminders are restored; missed alerts are not replayed. If you force-stop the app, reopen it before relying on reminders.

The 10-second test and sound preview stay in the app and do not create trips.

Run `:app:testDebugUnitTest` and `:app:lintDebug` with the Gradle wrapper. With an emulator or device connected, run `:app:connectedDebugAndroidTest` for the persistence and Maps intent tests.

For a lock-screen smoke test, grant both background alert permissions, set prep and travel to one minute each, and choose a deadline three to four minutes ahead. Start the commute and lock the device. Check that both one-shot reminders and the repeating deadline alarm arrive, then use **Stop alarm** on the notification. Reopen the app and confirm that the commute is still active. Repeat with a reboot before the first milestone and with each permission disabled to check restoration and the foreground-only fallback.
