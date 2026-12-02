package com.acelohan.nomorelate.platform.alarm

import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import androidx.core.app.ServiceCompat
import com.acelohan.nomorelate.CommuteApplication
import com.acelohan.nomorelate.R
import com.acelohan.nomorelate.domain.CommutePhase
import com.acelohan.nomorelate.domain.CommuteRules
import java.time.Instant
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class DeadlineAlarmService : Service() {
    private val scope = CoroutineScope(Dispatchers.Main.immediate + SupervisorJob())
    private val audio by lazy { getSystemService(AudioManager::class.java) }
    private var player: MediaPlayer? = null
    private var focus: AudioFocusRequest? = null
    private var playback: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val id = intent?.takeIf { it.action == AlarmCoordinator.ACTION_PLAY }?.alarmSession(this, 1)
        if (id == null) {
            stopSelfResult(startId)
            return START_NOT_STICKY
        }

        val app = application as CommuteApplication
        try {
            ServiceCompat.startForeground(
                this,
                AlarmCoordinator.DEADLINE_NOTICE,
                app.alarms.deadlineNotice(id),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK,
            )
        } catch (error: RuntimeException) {
            Log.w(TAG, "Deadline alarm cannot go foreground", error)
            stopSelfResult(startId)
            return START_NOT_STICKY
        }

        playback?.cancel()
        releaseAudio()
        releaseVibration()
        playback = scope.launch {
            try {
                val repository = app.commuteRepository
                suspend fun canPlay(): Boolean {
                    val session = repository.currentSession()?.takeIf { it.id == id } ?: return false
                    return CommuteRules.phase(session, Instant.now()) == CommutePhase.DEADLINE &&
                        repository.reminderState(id)?.let {
                            it.lastPhase == CommutePhase.DEADLINE && !it.deadlineSilenced
                        } == true && !repository.settings.first().isMuted && app.alarms.access().ready
                }
                if (!canPlay() || !startAudio()) {
                    stopSelfResult(startId)
                    return@launch
                }
                while (isActive) {
                    delay(1_000)
                    if (!canPlay()) {
                        stopSelfResult(startId)
                        break
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.e(TAG, "Could not play deadline alarm", error)
                stopSelfResult(startId)
            }
        }
        return START_NOT_STICKY
    }

    private fun vibrator(): Vibrator? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            getSystemService(VibratorManager::class.java)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION") getSystemService(Vibrator::class.java)
        }

    private fun startVibration() {
        val motor = vibrator() ?: return
        if (!motor.hasVibrator()) return
        try {
            motor.vibrate(VibrationEffect.createWaveform(ReminderHaptics.DEADLINE_PATTERN, ReminderHaptics.DEADLINE_REPEAT_INDEX))
        } catch (error: SecurityException) {
            Log.w(TAG, "No permission to vibrate for deadline alarm", error)
        }
    }

    private fun releaseVibration() {
        try {
            vibrator()?.cancel()
        } catch (error: SecurityException) {
            Log.w(TAG, "No permission to stop deadline vibration", error)
        }
    }

    private fun startAudio(): Boolean {
        val attributes = AlarmCoordinator.alarmAudio
        val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
            .setAudioAttributes(attributes)
            .setOnAudioFocusChangeListener { change ->
                when (change) {
                    AudioManager.AUDIOFOCUS_LOSS -> stopSelf()
                    AudioManager.AUDIOFOCUS_LOSS_TRANSIENT, AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK ->
                        player?.pause()
                    AudioManager.AUDIOFOCUS_GAIN -> player?.start()
                }
            }.build()
        if (audio.requestAudioFocus(request) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) return false
        focus = request
        val media = MediaPlayer.create(this, R.raw.commute_deadline, attributes, audio.generateAudioSessionId())
            ?: return false
        player = media
        media.setWakeMode(this, PowerManager.PARTIAL_WAKE_LOCK)
        media.isLooping = true
        media.setOnErrorListener { _, _, _ ->
            stopSelf()
            true
        }
        media.start()
        startVibration()
        Log.i(TAG, "Deadline audio started at ${System.currentTimeMillis()}")
        return true
    }

    private fun releaseAudio() {
        focus?.let(audio::abandonAudioFocusRequest)
        focus = null
        player?.release()
        player = null
    }

    override fun onDestroy() {
        scope.cancel()
        releaseAudio()
        releaseVibration()
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }

    private companion object {
        const val TAG = "CommuteAlarm"
    }
}
