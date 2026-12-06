# Commute Anti-Late

An Android app for getting ready, leaving home, and arriving at work on time. Set an arrival deadline and enter your prep and travel estimates to see when to get ready and when to leave. Open your route in Google Maps and track your on-time streak.

The Android app has three working tabs: **Countdown**, **Route**, and **History**. Start a commute from Countdown, use Route to save a manual estimate or open directions in Google Maps, and record the outcome with **I’m here!**. An unfinished commute is restored when the app reopens.

- [Product specification](product-spec.md)
- [Interactive UI reference](mockup.html) — open locally in a browser. The mockup loads Tailwind and fonts from external URLs and does not model Android background alarm behavior.

## Build and run

Use JDK 17 and install Android SDK Platform 36 with Build Tools 36.0.0. Set `ANDROID_HOME` to the SDK directory or let Android Studio create a local `local.properties` file. The minimum supported Android version is Android 8.0 (API 26). Commands below use the macOS/Linux wrapper; on Windows use `.\gradlew.bat`.

| Task | Command |
| --- | --- |
| Debug APK | `sh ./gradlew :app:assembleDebug` |
| Release AAB | `sh ./gradlew :app:bundleRelease` |
| Unit tests | `sh ./gradlew :app:testDebugUnitTest` |
| Android Lint | `sh ./gradlew :app:lintDebug` |
| Instrumented tests | `sh ./gradlew :app:connectedDebugAndroidTest` |
| Install debug build | `sh ./gradlew :app:installDebug` |

Build artifacts:

| Artifact | Path | Signing |
| --- | --- | --- |
| Debug APK | `app/build/outputs/apk/debug/app-debug.apk` | Signed with the local Android debug key |
| Release AAB | `app/build/outputs/bundle/release/app-release.aab` | **Unsigned** — no release signing configuration is committed |

### Signing status

The debug APK is signed automatically by the Android Gradle Plugin with `~/.android/debug.keystore`. That key is for local testing only; it must not be used for a Play upload.

The release AAB is intentionally unsigned because this repository has no `signingConfigs` entry. Before distributing it, configure a release or upload key outside the repository (for example through `local.properties` or environment variables) and keep the keystore, passwords, and `*.jks`/`*.keystore` files out of Git. APKs, AABs, and `dist/` are ignored as well.

Verify the artifacts locally:

```sh
# Debug APK: signature schemes and signer certificate
$ANDROID_HOME/build-tools/36.0.0/apksigner verify --verbose --print-certs \
  app/build/outputs/apk/debug/app-debug.apk

# Release AAB: expected to report "jar is unsigned"
jarsigner -verify app/build/outputs/bundle/release/app-release.aab

# Release AAB: structure and manifest validation
java -jar bundletool.jar validate --bundle=app/build/outputs/bundle/release/app-release.aab
java -jar bundletool.jar dump manifest --bundle=app/build/outputs/bundle/release/app-release.aab
```

Install the debug APK on a running emulator or device:

```sh
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell am start -n com.acelohan.nomorelate/.MainActivity
```

An unsigned AAB cannot be installed directly; use Google Play internal testing or sign a generated APK set with a release key.

The app uses Kotlin and Jetpack Compose Material 3, Preferences DataStore for settings, and Room for the current session and trip history. Motorcycle directions depend on Google Maps availability in the region.

Home and work addresses, settings, and trip history are stored on the device and excluded from Android backup and device transfer. When you tap **Open Google Maps**, the app passes the entered addresses and vehicle mode to Google Maps or the device's HTTPS handler.

## Background alerts

Open **Set up background alerts** on Countdown to enable notifications and, on Android 12 or later, allow the app under **Alarms & reminders**. If either setting is unavailable, reminders work while the app is open. System notification channel settings, alarm volume, and Do Not Disturb can affect audibility.

With access enabled, Android schedules individual prep, leave, and arrival-deadline alarms with vibration. **Stop alarm** on the deadline notification silences the alarm without ending the commute. **Reset** and **I’m here!** end the session and cancel pending alerts. After a reboot and first unlock, upcoming reminders are restored; missed alerts are not replayed. If you force-stop the app, reopen it before relying on reminders.

The 10-second test and sound preview stay in the app and do not create trips.

## Verification

Automated checks:

- `:app:testDebugUnitTest` — `CommuteRulesTest` (10 tests), `StreakRulesTest` (6 tests: daily streak, grace window, freeze), and `ReminderHapticsTest` (3 tests) — 19/19 passing.
- Instrumented tests (`CommuteApi36` API 36 emulator) — 15/15 passing (`CommuteRepositoryTest` 5 tests including Room 1→3 migration, `StreakRepositoryTest` 2 tests, `LiveCountdownTest` 4 tests, `ReminderHapticsChannelTest` 1 test, and `GoogleMapsHandoffTest` 3 tests).
- `:app:lintDebug` — 0 errors; remaining warnings are `InlinedApi`, `UnusedAttribute` (`localeConfig`), `PluralsCandidate`, `DataExtractionRules`, and `UseKtx` suggestions.

Manual smoke test on an API 36 emulator (route saving, start, arrival, history, persistence):

1. Open **Route**, enter a starting point and destination, set prep and travel minutes, and tap **Save route**.
2. Return to **Countdown** and confirm the get-ready and leave times reflect the new estimates.
3. Tap **Start**, then **I’m here!**. Confirm the on-time streak increments.
4. Open **History** and confirm the trip appears with its outcome and estimate comparison.
5. Force-stop and reopen the app. Confirm the saved route and History survive.

### Background alert verification

Verified on the API 36 emulator with the screen off: the get-ready and leave reminders arrived at their exact times, the deadline notification started the repeating alarm foreground service, and **Stop alarm** stopped the service and cleared the notification while the commute stayed active.

Re-verified on the API 36 emulator with build-tools 36.0.0: `apksigner verify` confirms the debug APK is v2-signed with the local Android debug key, and the unsigned release AAB passes `bundletool.jar validate`. With notifications granted through the in-app setup flow and exact alarms allowed, a screen-off run delivered the deadline milestone 16 ms after its target: logcat shows `Reminder DEADLINE: delivered 16ms after its milestone` followed by `Deadline audio started`, the `DeadlineAlarmService` runs as a foreground service (id 401, `commute_deadline` channel), and AudioFlinger holds an active `com.acelohan.nomorelate` mixer track rendering frames. Tapping **Stop alarm** stops the service and leaves zero active audio tracks while the commute stays open. A headless emulator still has no audio output, so loudness can only be judged by ear on hardware.

A physical-device pass on a vivo V2338A (Android 16, wireless adb) exposed an OEM restriction. With notifications granted, exact alarms allowed, and the device forced into deep idle, all three `setAlarmClock` alarms fired on time (`device_idle_wake_from_idle` at each milestone), but the system deferred the app's manifest broadcasts while the process was cached-frozen (`Pending broadcast ... mBroadcastConsumerDeferApply`). Nothing was posted until the app unfroze; one run delivered 84 s after the deadline. Audible playback and the notification **Stop alarm** action were therefore not confirmed on hardware.

On the stock API 36 emulator, `force-idle deep` stayed at `INACTIVE` while the three alarms were pending and entered `IDLE` immediately after **Reset** removed them (`min_time_to_alarm` is 1 hour there). That is the intended alarm-clock exemption, but it means deep Doze cannot be held during a live countdown.

Two checks remain pending:

- **Audible playback by ear.** The full pipeline is proven on the emulator (foreground service, AudioFlinger track rendering frames, notification posted, **Stop alarm** stops audio but keeps the commute). What remains is listening to the actual loudness on hardware.
- **Deep-Doze notification delivery on hardware.** The emulator delivered all three reminders with the screen off. The vivo above proves the alarms fire from deep idle but defers delivery while the app is frozen; retest after exempting the app from the OEM's background/freeze management.

Reproduce on a physical device:

1. Enable notifications and **Alarms & reminders**, set prep and travel to 1 minute, and choose a deadline three to four minutes ahead.
2. Start the commute, lock the screen, and confirm audible and vibrating get-ready and leave reminders plus the repeating deadline alarm. Tap **Stop alarm** and confirm the commute is still active.
3. With the screen off, run `adb shell dumpsys battery unplug` and `adb shell dumpsys deviceidle force-idle deep`, then check `adb shell dumpsys deviceidle get deep`. If Android stays out of IDLE because of a pending alarm clock, record that state and verify the alarms still arrive.
4. Reboot before the first milestone and confirm the reminders are restored; repeat with each permission disabled to check the foreground-only fallback.

