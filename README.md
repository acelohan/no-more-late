# Commute Anti-Late

An Android app for getting ready, leaving home, and arriving at work on time. Set an arrival deadline and enter your prep and travel estimates to see when to get ready and when to leave. Open your route in Google Maps and track your on-time streak.

The Android app has an English navigation shell with three tabs: **Countdown**, **Route**, and **History**. The commute rules and local storage are implemented; the tabs still show placeholders for the interactive features described in the product specification.

- [Product specification](product-spec.md)
- [Interactive UI reference](mockup.html) — open locally in a browser. The mockup loads Tailwind and fonts from external URLs and does not model Android background alarm behavior.

## Build and run

Use JDK 17 and install Android SDK Platform 36. Set `ANDROID_HOME` to the SDK directory or let Android Studio create a local `local.properties` file. The minimum supported Android version is Android 8.0 (API 26).

- **Windows:** run `.\gradlew.bat :app:assembleDebug`.
- **macOS/Linux:** run `sh ./gradlew :app:assembleDebug`.
- **Install on a running emulator:** use `:app:installDebug` with the same wrapper, then open **Commute Anti-Late**.

The debug APK is built at `app/build/outputs/apk/debug/app-debug.apk`.

The app uses Kotlin and Jetpack Compose Material 3, Preferences DataStore for settings, and Room for the current session and trip history. Background alarms will be added separately.

Run `:app:testDebugUnitTest` with the Gradle wrapper to verify the commute rules. With an emulator or device connected, run `:app:connectedDebugAndroidTest` to verify persistence and history behavior.
