package com.acelohan.nomorelate.platform.alarm

import android.Manifest
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.net.Uri
import android.os.Build
import android.util.Log
import com.acelohan.nomorelate.MainActivity
import com.acelohan.nomorelate.R
import com.acelohan.nomorelate.data.CommuteRepository
import com.acelohan.nomorelate.domain.CommutePhase
import com.acelohan.nomorelate.domain.CommuteRules
import com.acelohan.nomorelate.domain.CommuteSession
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class AlarmAccess(val exact: Boolean, val notifications: Boolean) {
    val ready: Boolean get() = exact && notifications
}

class AlarmCoordinator(
    private val context: Context,
    private val repository: CommuteRepository,
    private val nowProvider: () -> Instant = { Instant.now() },
) {
    private val manager = context.getSystemService(AlarmManager::class.java)
    private val notifications = context.getSystemService(NotificationManager::class.java)
    private val registration = context.getSharedPreferences("commute_alarm_registration", Context.MODE_PRIVATE)
    private val lock = Mutex()

    fun access(): AlarmAccess {
        ensureChannels()
        val exact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || manager.canScheduleExactAlarms()
        val notificationsGranted = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        return AlarmAccess(
            exact,
            notificationsGranted && notifications.areNotificationsEnabled() &&
                notifications.getNotificationChannel(DEADLINE_CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE,
        )
    }

    /** Rebuild only future alarms. Reopening, rebooting and time changes never replay past alarms. */
    suspend fun reconcile() = lock.withLock {
        val session = repository.currentSession()
        val knownSessionId = registration.getString(KEY_SESSION, null)
        val access = access()
        val allowed = access.ready
        if (knownSessionId != null && (knownSessionId != session?.id || !allowed)) {
            cancel(knownSessionId)
            notifications.cancel(MILESTONE_NOTICE)
            registration.edit().remove(KEY_SESSION).apply()
        }
        if (session == null || !allowed || repository.settings.first().isMuted ||
            repository.reminderState(session.id)?.deadlineSilenced == true
        ) {
            context.stopService(Intent(context, DeadlineAlarmService::class.java))
        }
        if (session == null || !access.notifications) {
            notifications.cancel(LIVE_COUNTDOWN)
        } else {
            postLiveCountdown(session, nowProvider())
        }
        if (session == null || !allowed) return@withLock

        if (knownSessionId != session.id) registration.edit().putString(KEY_SESSION, session.id).apply()
        val now = Instant.now()
        val reminder = repository.reminderState(session.id)
        val milestones = listOf(
            CommutePhase.GET_READY to session.prepAt,
            CommutePhase.LEAVE to session.leaveAt,
            CommutePhase.DEADLINE to session.targetAt,
        )
        try {
            for ((phase, at) in milestones) {
                if (at == null || !at.isAfter(now)) continue
                if (reminder?.lastPhase?.let { it.ordinal >= phase.ordinal } == true ||
                    phase == CommutePhase.DEADLINE && reminder?.deadlineSilenced == true
                ) {
                    cancel(session.id, phase)
                    continue
                }
                val operation = checkNotNull(milestoneIntent(session.id, phase, PendingIntent.FLAG_UPDATE_CURRENT))
                manager.setAlarmClock(AlarmManager.AlarmClockInfo(at.toEpochMilli(), openApp()), operation)
            }
        } catch (error: SecurityException) {
            // The user can revoke special access between the check and the system call.
            cancel(session.id)
            registration.edit().remove(KEY_SESSION).apply()
            Log.w(TAG, "Exact alarm access changed while scheduling", error)
        }
    }

    /** Surface the current milestone immediately for a user-initiated Start. */
    suspend fun remindCurrent(sessionId: String) = lock.withLock {
        deliver(sessionId, expectedPhase = null)
    }

    internal suspend fun deliverScheduled(sessionId: String, expectedPhase: CommutePhase) = lock.withLock {
        deliver(sessionId, expectedPhase)
    }

    suspend fun stopDeadline(sessionId: String) {
        lock.withLock {
            if (repository.silenceDeadline(sessionId)) {
                context.stopService(Intent(context, DeadlineAlarmService::class.java))
            }
        }
    }

    internal fun deadlineNotice(sessionId: String): Notification {
        ensureChannels()
        val stop = PendingIntent.getBroadcast(
            context,
            0,
            pointer(MilestoneReceiver::class.java, ACTION_STOP, sessionId),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return baseNotice(DEADLINE_CHANNEL, R.string.p4_deadline_title, R.string.p4_deadline_detail)
            .setOngoing(true)
            .setDeleteIntent(stop)
            .addAction(
                Notification.Action.Builder(
                    null, context.getString(R.string.p4_stop_alarm), stop,
                ).build(),
            )
            .build()
    }

    private suspend fun deliver(sessionId: String, expectedPhase: CommutePhase?) {
        if (!access().ready) return
        val session = repository.currentSession()?.takeIf { it.id == sessionId } ?: return
        val current = CommuteRules.phase(session, Instant.now())
        if (current == CommutePhase.BEFORE_PREP ||
            expectedPhase != null && current.ordinal < expectedPhase.ordinal
        ) return
        val muted = repository.settings.first().isMuted
        if (!repository.claimReminder(sessionId, current)) return

        val now = System.currentTimeMillis()
        val due = when (current) {
            CommutePhase.GET_READY -> session.prepAt?.toEpochMilli() ?: now
            CommutePhase.LEAVE -> session.leaveAt.toEpochMilli()
            else -> session.targetAt.toEpochMilli()
        }
        Log.i(TAG, "Reminder ${current.name}: delivered ${now - due}ms after its milestone")
        try {
            when (current) {
                CommutePhase.GET_READY -> {
                    postMilestone(
                        if (muted) QUIET_CHANNEL else PREP_CHANNEL, R.string.p4_prep_title, R.string.p4_prep_detail,
                    )
                    postLiveCountdown(session, Instant.now())
                }
                CommutePhase.LEAVE -> {
                    postMilestone(
                        if (muted) QUIET_CHANNEL else LEAVE_CHANNEL, R.string.p4_leave_title, R.string.p4_leave_detail,
                    )
                    postLiveCountdown(session, Instant.now())
                }
                CommutePhase.DEADLINE -> {
                    notifications.cancel(LIVE_COUNTDOWN)
                    if (muted) {
                        postMilestone(QUIET_CHANNEL, R.string.p4_deadline_title, R.string.p4_deadline_detail)
                    } else {
                        notifications.cancel(MILESTONE_NOTICE)
                        context.startForegroundService(pointer(DeadlineAlarmService::class.java, ACTION_PLAY, sessionId))
                    }
                }
                CommutePhase.BEFORE_PREP -> Unit
            }
        } catch (error: SecurityException) {
            Log.w(TAG, "Background reminder permission changed before delivery", error)
        } catch (error: IllegalStateException) {
            Log.w(TAG, "Android did not allow starting deadline audio", error)
            postMilestone(QUIET_CHANNEL, R.string.p4_deadline_title, R.string.p4_deadline_detail)
        }
    }

    @android.annotation.SuppressLint("MissingPermission") // Checked before delivery; catch concurrent revocation.
    private fun postMilestone(channel: String, title: Int, detail: Int) {
        try {
            notifications.notify(MILESTONE_NOTICE, baseNotice(channel, title, detail).setAutoCancel(true).build())
        } catch (error: SecurityException) {
            Log.w(TAG, "Could not post reminder", error)
        }
    }

    /** Post or refresh the ongoing live countdown, or clear it past the deadline. */
    private fun postLiveCountdown(session: CommuteSession, now: Instant) {
        val target = CommuteRules.liveTarget(session, now)
        if (target == null || !target.second.isAfter(now)) {
            notifications.cancel(LIVE_COUNTDOWN)
            return
        }
        val (phase, at) = target
        val title = when (phase) {
            CommutePhase.GET_READY -> R.string.p4_prep_title
            CommutePhase.LEAVE -> R.string.p4_leave_title
            else -> R.string.p3_deadline
        }
        val arrive = PendingIntent.getBroadcast(
            context, 0,
            pointer(MilestoneReceiver::class.java, ACTION_ARRIVE, session.id),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val reset = PendingIntent.getBroadcast(
            context, 0,
            pointer(MilestoneReceiver::class.java, ACTION_RESET, session.id),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val time = at.atZone(session.zoneId).format(DateTimeFormatter.ofPattern("HH:mm", Locale.ENGLISH))
        try {
            notifications.notify(
                LIVE_COUNTDOWN,
                Notification.Builder(context, LIVE_CHANNEL)
                    .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
                    .setContentTitle(context.getString(title))
                    .setContentText(time)
                    .setContentIntent(openApp())
                    .setCategory(Notification.CATEGORY_STATUS)
                    .setVisibility(Notification.VISIBILITY_PUBLIC)
                    .setOngoing(true)
                    .setOnlyAlertOnce(true)
                    .setUsesChronometer(true)
                    .setChronometerCountDown(true)
                    .setWhen(at.toEpochMilli())
                    .setShowWhen(true)
                    .addAction(Notification.Action.Builder(null, context.getString(R.string.p3_arrive), arrive).build())
                    .addAction(Notification.Action.Builder(null, context.getString(R.string.p3_reset), reset).build())
                    .build(),
            )
        } catch (error: SecurityException) {
            Log.w(TAG, "Could not post live countdown", error)
        }
    }

    /** Record arrival from the live notification action. Stale ids are ignored. */
    suspend fun arriveNow(sessionId: String) {
        lock.withLock { repository.arrive(sessionId) }
        reconcile()
    }

    /** End the commute from the live notification action without saving a trip. */
    suspend fun resetNow(sessionId: String) {
        lock.withLock { repository.reset(sessionId) }
        reconcile()
    }

    private fun baseNotice(channel: String, title: Int, detail: Int) =
        Notification.Builder(context, channel)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle(context.getString(title))
            .setContentText(context.getString(detail))
            .setContentIntent(openApp())
            .setCategory(Notification.CATEGORY_ALARM)
            .setVisibility(Notification.VISIBILITY_PRIVATE)

    private fun openApp(): PendingIntent = PendingIntent.getActivity(
        context,
        0,
        Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun cancel(sessionId: String) {
        listOf(CommutePhase.GET_READY, CommutePhase.LEAVE, CommutePhase.DEADLINE).forEach { cancel(sessionId, it) }
    }

    private fun cancel(sessionId: String, phase: CommutePhase) {
        milestoneIntent(sessionId, phase, PendingIntent.FLAG_NO_CREATE)?.let {
            manager.cancel(it)
            it.cancel()
        }
    }

    private fun milestoneIntent(sessionId: String, phase: CommutePhase, flag: Int): PendingIntent? =
        PendingIntent.getBroadcast(
            context, 0, pointer(MilestoneReceiver::class.java, ACTION_MILESTONE, sessionId, phase),
            PendingIntent.FLAG_IMMUTABLE or flag,
        )

    private fun pointer(component: Class<*>, action: String, sessionId: String, phase: CommutePhase? = null) =
        Intent(context, component).setAction(action).setData(
            Uri.Builder().scheme(SCHEME).authority(context.packageName).appendPath(sessionId).apply {
                if (phase != null) appendPath(phase.name)
            }.build(),
        )

    private fun ensureChannels() {
        fun channel(
            id: String,
            name: Int,
            importance: Int,
            sound: String? = null,
            vibration: LongArray? = null,
        ) = NotificationChannel(id, context.getString(name), importance).apply {
                // Use a resource name so retained Android channels survive APK resource ID changes.
                val uri = sound?.let { Uri.parse("android.resource://${context.packageName}/raw/$it") }
                setSound(uri, alarmAudio)
                if (vibration != null) {
                    enableVibration(true)
                    vibrationPattern = vibration
                }
            }
        val wanted = listOf(
            channel(PREP_CHANNEL, R.string.p4_prep_channel, NotificationManager.IMPORTANCE_DEFAULT, "commute_prep", ReminderHaptics.PREP_PATTERN),
            channel(LEAVE_CHANNEL, R.string.p4_leave_channel, NotificationManager.IMPORTANCE_HIGH, "commute_leave", ReminderHaptics.LEAVE_PATTERN),
            channel(DEADLINE_CHANNEL, R.string.p4_deadline_channel, NotificationManager.IMPORTANCE_HIGH, vibration = ReminderHaptics.DEADLINE_PATTERN),
            channel(QUIET_CHANNEL, R.string.p4_quiet_channel, NotificationManager.IMPORTANCE_LOW),
            channel(LIVE_CHANNEL, R.string.p4_live_channel, NotificationManager.IMPORTANCE_LOW),
        )
        val upsert = wanted.filter { want ->
            val existing = notifications.getNotificationChannel(want.id)
            if (existing == null) return@filter true
            val sameVibration = want.shouldVibrate() == existing.shouldVibrate() &&
                (want.vibrationPattern ?: longArrayOf()).contentEquals(existing.vibrationPattern ?: longArrayOf())
            if (!sameVibration) {
                // Channels keep their creation settings; rebuild once so the pattern
                // above takes effect on upgraded installs too.
                notifications.deleteNotificationChannel(want.id)
                true
            } else {
                false
            }
        }
        if (upsert.isNotEmpty()) notifications.createNotificationChannels(upsert)
    }

    companion object {
        internal const val SCHEME = "commute-alarm"
        internal const val ACTION_MILESTONE = "com.acelohan.nomorelate.action.MILESTONE"
        internal const val ACTION_STOP = "com.acelohan.nomorelate.action.STOP_DEADLINE"
        internal const val ACTION_PLAY = "com.acelohan.nomorelate.action.PLAY_DEADLINE"
        internal const val ACTION_ARRIVE = "com.acelohan.nomorelate.action.ARRIVE"
        internal const val ACTION_RESET = "com.acelohan.nomorelate.action.RESET_SESSION"
        internal const val DEADLINE_NOTICE = 401
        internal const val LIVE_COUNTDOWN = 402
        internal val alarmAudio: AudioAttributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()

        private const val TAG = "CommuteAlarm"
        private const val KEY_SESSION = "registered_session"
        private const val MILESTONE_NOTICE = 400
        private const val PREP_CHANNEL = "commute_prep"
        private const val LEAVE_CHANNEL = "commute_leave"
        private const val DEADLINE_CHANNEL = "commute_deadline"
        private const val QUIET_CHANNEL = "commute_quiet"
        private const val LIVE_CHANNEL = "commute_live"
    }
}
