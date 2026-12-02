package com.acelohan.nomorelate.ui

import android.os.SystemClock
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.acelohan.nomorelate.data.CommuteHistory
import com.acelohan.nomorelate.data.CommuteRepository
import com.acelohan.nomorelate.domain.CommuteSession
import com.acelohan.nomorelate.domain.CommutePhase
import com.acelohan.nomorelate.domain.CommuteSettings
import com.acelohan.nomorelate.domain.CompletedTrip
import com.acelohan.nomorelate.domain.StreakState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import com.acelohan.nomorelate.platform.alarm.AlarmCoordinator

data class CommuteContent(
    val streak: StreakState?,
    val settings: CommuteSettings,
    val session: CommuteSession?,
    val history: CommuteHistory,
)

class CommuteViewModel(
    private val repository: CommuteRepository,
    private val alarms: AlarmCoordinator,
) : ViewModel() {
    val content = combine(repository.settings, repository.activeSession, repository.history, repository.streakState) { settings, session, history, streak -> CommuteContent(streak, settings, session, history) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val reminderState = repository.activeReminderState
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val _busy = MutableStateFlow(false)
    val busy = _busy.asStateFlow()
    private val _failed = MutableStateFlow(false)
    val failed = _failed.asStateFlow()
    private val _arrival = MutableStateFlow<CompletedTrip?>(null)
    val arrival = _arrival.asStateFlow()
    private val _demoEnd = MutableStateFlow<Long?>(null)
    val demoEnd = _demoEnd.asStateFlow()
    private val _alarmAccess = MutableStateFlow(alarms.access())
    val alarmAccess = _alarmAccess.asStateFlow()

    fun refreshAlarmAccess() {
        _alarmAccess.value = alarms.access()
        viewModelScope.launch {
            try {
                alarms.reconcile()
                _alarmAccess.value = alarms.access()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                android.util.Log.w("CommuteViewModel", "Could not reconcile commute reminders", error)
            }
        }
    }

    suspend fun claimForegroundReminder(id: String, phase: CommutePhase): Boolean =
        repository.claimReminder(id, phase)

    suspend fun isDeadlineSilenced(id: String): Boolean =
        repository.reminderState(id)?.deadlineSilenced != false

    fun stopAlarm(id: String) = write { alarms.stopDeadline(id) }

    fun toggleSound(deadlineSessionId: String?) = write {
        repository.updateSettings { it.copy(isMuted = !it.isMuted) }
        if (deadlineSessionId != null) alarms.stopDeadline(deadlineSessionId)
        alarms.reconcile()
    }

    fun editSettings(transform: (CommuteSettings) -> CommuteSettings) = write {
        repository.updateSettings(transform)
    }

    fun start() = write {
        if (_demoEnd.value == null) {
            val session = repository.start()
            _arrival.value = null
            alarms.reconcile()
            alarms.remindCurrent(session.id)
        }
    }

    fun arrive(id: String) = write {
        repository.arrive(id)?.let { _arrival.value = it }
        alarms.reconcile()
    }

    fun reset(id: String?) {
        cancelDemo()
        _arrival.value = null
        if (id != null) write {
            repository.reset(id)
            alarms.reconcile()
        }
    }

    fun useFreeze(date: java.time.LocalDate) = write {
        repository.streak.useFreeze(date)
    }

    fun clearHistory() = write {
        repository.clearHistory()
        _arrival.value = null
    }

    fun startDemo(): Boolean {
        if (_busy.value || content.value?.let { it.session != null } != false || _demoEnd.value != null) {
            return false
        }
        _arrival.value = null
        _demoEnd.value = SystemClock.elapsedRealtime() + DEMO_MILLIS
        return true
    }

    fun cancelDemo() {
        _demoEnd.value = null
    }

    fun dismissFailure() { _failed.value = false }

    private fun write(action: suspend () -> Unit) {
        if (_busy.value) return
        _busy.value = true
        viewModelScope.launch {
            try {
                action()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                android.util.Log.e("CommuteViewModel", "Could not save commute data", error)
                _failed.value = true
            } finally {
                _busy.value = false
            }
        }
    }

    companion object {
        const val DEMO_MILLIS = 10_000L
    }
}

