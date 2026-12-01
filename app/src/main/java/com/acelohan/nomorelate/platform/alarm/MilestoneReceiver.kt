package com.acelohan.nomorelate.platform.alarm

import android.app.AlarmManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.acelohan.nomorelate.CommuteApplication
import com.acelohan.nomorelate.domain.CommutePhase
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout

class MilestoneReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val coordinator = (context.applicationContext as CommuteApplication).alarms
        when (intent.action) {
            AlarmCoordinator.ACTION_MILESTONE -> {
                val session = intent.alarmSession(context, 2) ?: return
                val phaseName = intent.data?.pathSegments?.getOrNull(1)
                val phase = CommutePhase.entries.firstOrNull {
                    it != CommutePhase.BEFORE_PREP && it.name == phaseName
                } ?: return
                runAsync { coordinator.deliverScheduled(session, phase) }
            }
            AlarmCoordinator.ACTION_STOP -> {
                val session = intent.alarmSession(context, 1) ?: return
                runAsync { coordinator.stopDeadline(session) }
            }
            AlarmCoordinator.ACTION_ARRIVE -> {
                val session = intent.alarmSession(context, 1) ?: return
                runAsync { coordinator.arriveNow(session) }
            }
            AlarmCoordinator.ACTION_RESET -> {
                val session = intent.alarmSession(context, 1) ?: return
                runAsync { coordinator.resetNow(session) }
            }
        }
    }
}

class AlarmRestoreReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_MY_PACKAGE_REPLACED, AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED -> {
                runAsync { (context.applicationContext as CommuteApplication).alarms.reconcile() }
            }
        }
    }
}

internal fun Intent.alarmSession(context: Context, segments: Int): String? {
    val uri = data ?: return null
    if (uri.scheme != AlarmCoordinator.SCHEME || uri.authority != context.packageName ||
        uri.pathSegments.size != segments
    ) return null
    val id = uri.pathSegments[0]
    return id.takeIf { runCatching { UUID.fromString(it).toString() == it }.getOrDefault(false) }
}

private fun BroadcastReceiver.runAsync(operation: suspend () -> Unit) {
    val result = goAsync()
    CoroutineScope(Dispatchers.IO).launch {
        try {
            withTimeout(7_500) { operation() }
        } catch (cancelled: CancellationException) {
            Log.w("CommuteAlarm", "Reminder broadcast was cancelled", cancelled)
            throw cancelled
        } catch (error: Exception) {
            Log.e("CommuteAlarm", "Could not process reminder broadcast", error)
        } finally {
            result.finish()
        }
    }
}
