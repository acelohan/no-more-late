# Commute Anti-Late — Android Product Specification

## Product goal

Help people who commute by motorcycle or car get ready, leave home, and arrive at work on time. The first release is an offline-first Android app. It opens Google Maps on demand and uses a travel estimate entered by the user.

## Screens

### Countdown

- The main screen fits in one viewport at the default text size. The header includes an alarm sound toggle.
- Show the daily on-time streak card (current streak, all-time best, streak tier, Monday–Sunday week status strip, and available freeze count/action), an arrival deadline picker (HH:mm), and **Reset**.
- The circular ring shows the fraction of time remaining. It is green above five minutes, amber from five minutes down to zero, and red at zero. Show the countdown as HH:mm:ss.
- Put **Start** and **I’m here!** inside the ring. Arrival can be confirmed even after the deadline.
- Show **Get ready** and **Leave home** times, a short status line, and a banner for the current alert or arrival result.

### Route

- Edit the starting point (Home), destination (Work), and vehicle (motorcycle or car).
- **Open Google Maps** opens directions with both locations and the selected mode (two-wheeler or driving). Motorcycle routing depends on regional availability.
- Let the user enter prep time (default: 15 minutes) and estimated travel time (default: 25 minutes).
- Provide **10-second test** and **Preview sound**. These tools neither save a trip nor replace an active commute.

### History

- Show total trips and the number of on-time trips.
- Show up to 20 recent trips, with date/time, elapsed time since Start, saved estimate, difference, and **On time** or **Late**.
- Keep all completed trips locally so statistics and the all-time record remain accurate beyond the 20 displayed.
- **Clear history** requires two-step confirmation and resets the totals and streaks.

## Rules

### Session and alert times

- targetTime: resolve the chosen time on the local calendar when the user presses **Start**. If it is at or before the current time, use the next day.
- leaveTime = targetTime minus the travel estimate.
- prepTime = leaveTime minus prep time.
- Save the resolved timestamps and a snapshot of the estimates at Start. New settings apply to the next session.
- At prepTime, show the prep banner and play a gentle one-shot reminder with a soft vibration. Skip this milestone when prep time is zero.
- At leaveTime, show the leave banner and play a more urgent one-shot reminder with a stronger vibration. If the session starts late or an alarm is delivered late, surface only the current phase.
- At targetTime, sound the alarm and vibrate repeatedly until the user chooses **Stop alarm**, **I’m here!**, **Reset**, or mutes the sound. Stopping audio alone leaves the session open.
- **Reset** ends the session without saving a trip. **I’m here!** ends it, cancels pending reminders, and saves one trip.
- Background reminders depend on Android permissions and sound settings. Explain any loss of background reminders in the app. After reboot, restore future alerts once the device has been unlocked.

### Arrival and streaks

- Actual duration is the time from **Start** to **I’m here!** in minutes and may include prep time.
- Difference = saved travel estimate minus actual duration. Above +0.5 minutes is under the estimate; below −0.5 is over it; otherwise the trip is close to the estimate.
- A trip is on time if the user confirms arrival at or before targetTime.
- Daily streaks evaluate calendar days (Monday–Sunday week view). Confirming arrival at or before the day's deadline marks the day **On time** (`PERFECT`); within 30 minutes after the deadline marks it **Grace**; beyond 30 minutes marks it **Missed**. Multiple check-ins on the same day keep the best status.
- Completing at least 5 non-missed days in the previous Monday–Sunday week awards 1 streak freeze on the first check-in of a later week. A freeze can convert a missed day (up to today) to **Frozen**, keeping the consecutive streak alive.
- The current daily streak counts consecutive non-missed days (`PERFECT`, `GRACE`, or `FROZEN`) backward; the best streak is the longest consecutive run across recorded days. Streak tiers progress across Spark (0+), Flame (3+), Bonfire (7+), and Inferno (14+). **Clear history** resets trips, daily streak records, and freeze counts.

## Data model

| Record | Fields |
| --- | --- |
| Settings | Origin, destination, travel mode, prep minutes, estimated travel minutes, arrival deadline, mute preference |
| Active session | Session ID, start time, target/prep/leave timestamps, time zone, settings snapshot, alert state |
| Completed trip | Session ID, arrival timestamp, elapsed minutes since Start, estimate in minutes, on-time status |
| Daily streak | Calendar date, status (`PERFECT`, `GRACE`, `FROZEN`, `MISSED`, `UPCOMING`), check-in time, deadline, time zone, plus freeze count and last award date |

## Android implementation

Use Kotlin, Jetpack Compose Material 3, ViewModel and StateFlow, Preferences DataStore for settings, and Room for the active session and trip history. Use AlarmManager for exact milestones and a media playback foreground service for the repeating deadline alarm. Derive the displayed time remaining from timestamps; use a monotonic clock to measure elapsed duration within the same device boot.

1. Initialize the Android project and three-tab shell.
2. Implement and test time rules, sessions, persistence, and streaks.
3. Build the three screens and Google Maps handoff.
4. Implement and verify background reminders, permissions, and restoration on physical devices.
5. Produce an installable APK and an AAB.

A future release may obtain traffic-aware estimates through a backend using Google Maps Routes API. Manual estimates remain the fallback.
