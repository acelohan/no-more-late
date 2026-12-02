package com.acelohan.nomorelate.ui

import android.media.ToneGenerator
import android.os.SystemClock
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.acelohan.nomorelate.R
import com.acelohan.nomorelate.domain.ClockReading
import com.acelohan.nomorelate.domain.CommutePhase
import com.acelohan.nomorelate.domain.CommuteRules
import com.acelohan.nomorelate.ui.countdown.CountdownScreen
import com.acelohan.nomorelate.ui.history.HistoryScreen
import com.acelohan.nomorelate.ui.route.RouteScreen
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.delay

private enum class CommuteTab(val label: Int) {
    Countdown(R.string.tab_countdown),
    Route(R.string.tab_route),
    History(R.string.tab_history),
}

private enum class CommuteFab { HIDDEN, START, ARRIVE }

private data class DisplayClock(val wall: Instant, val elapsed: Long, val zone: ZoneId)
private fun readDisplayClock() = DisplayClock(Instant.now(), SystemClock.elapsedRealtime(), ZoneId.systemDefault())

@Composable
fun CommuteApp(model: CommuteViewModel) {
    val content by model.content.collectAsStateWithLifecycle()
    val busy by model.busy.collectAsStateWithLifecycle()
    val arrival by model.arrival.collectAsStateWithLifecycle()
    val demo by model.demoEnd.collectAsStateWithLifecycle()
    val failed by model.failed.collectAsStateWithLifecycle()
    val alarmAccess by model.alarmAccess.collectAsStateWithLifecycle()
    val reminderState by model.reminderState.collectAsStateWithLifecycle()
    val stateHolder = rememberSaveableStateHolder()
    val sound = remember { ForegroundSound() }
    val snackbars = remember { SnackbarHostState() }
    val errorText = stringResource(R.string.p3_save_error)
    var activeTab by rememberSaveable { mutableStateOf(CommuteTab.Countdown) }
    var resumed by remember { mutableStateOf(false) }

    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val clock by produceState(readDisplayClock(), lifecycle, demo) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                value = readDisplayClock()
                delay(250)
            }
        }
    }

    LifecycleResumeEffect(model, sound) {
        resumed = true
        model.refreshAlarmAccess()
        onPauseOrDispose {
            resumed = false
            model.cancelDemo()
            sound.release()
        }
    }
    LaunchedEffect(failed) {
        if (failed) {
            snackbars.showSnackbar(errorText)
            model.dismissFailure()
        }
    }

    val state = content
    val session = state?.session
    val muted = state?.settings?.isMuted ?: false
    val phase = session?.let { CommuteRules.phase(it, clock.wall) }
    var silentDeadline by rememberSaveable(session?.id) { mutableStateOf(false) }
    var dismissedMilestone by rememberSaveable(session?.id) { mutableStateOf<String?>(null) }
    val deadlineStopped = silentDeadline ||
        (reminderState?.sessionId == session?.id && reminderState?.deadlineSilenced == true)
    val demoRemaining = demo?.let { (it - clock.elapsed).coerceIn(0, CommuteViewModel.DEMO_MILLIS) }
    val demoDone = demoRemaining == 0L

    LaunchedEffect(resumed, session?.id, phase, muted, deadlineStopped, demo, demoDone, alarmAccess.ready) {
        if (!resumed) return@LaunchedEffect
        val effectivePhase = session?.let { CommuteRules.phase(it, Instant.now()) }
        if (effectivePhase != phase) return@LaunchedEffect
        when {
            demoDone && !muted -> sound.play(ToneGenerator.TONE_PROP_ACK)
            phase == CommutePhase.DEADLINE && !alarmAccess.ready && !muted && !deadlineStopped -> {
                while (!model.isDeadlineSilenced(session.id)) {
                    sound.play(ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD)
                    delay(1_500)
                }
            }
            !alarmAccess.ready && (phase == CommutePhase.GET_READY || phase == CommutePhase.LEAVE) -> {
                if (model.claimForegroundReminder(session.id, phase)) {
                    if (!muted) sound.play(
                        if (phase == CommutePhase.GET_READY) ToneGenerator.TONE_PROP_BEEP
                        else ToneGenerator.TONE_PROP_BEEP2,
                    )
                }
            }
        }
    }

    val countdownVisible = activeTab == CommuteTab.Countdown && state != null
    val fabState = when {
        !countdownVisible || demo != null || busy -> CommuteFab.HIDDEN
        session != null -> CommuteFab.ARRIVE
        else -> CommuteFab.START
    }
    Scaffold(
        snackbarHost = { SnackbarHost(snackbars) },
        floatingActionButton = {
            when (fabState) {
                CommuteFab.HIDDEN -> Unit
                CommuteFab.START -> FloatingActionButton(onClick = { model.start() }) {
                    Icon(Icons.Filled.PlayArrow, contentDescription = stringResource(R.string.p3_start))
                }
                CommuteFab.ARRIVE -> ExtendedFloatingActionButton(
                    onClick = {
                        sound.stop()
                        silentDeadline = true
                        session?.let { model.arrive(it.id) }
                    },
                    icon = { Icon(Icons.Filled.Check, contentDescription = null) },
                    text = { Text(stringResource(R.string.p3_arrive)) },
                )
            }
        },
    ) { insets ->
        Box(
            modifier = Modifier.fillMaxSize().padding(insets).consumeWindowInsets(insets).imePadding(),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                modifier = Modifier.widthIn(max = 480.dp).fillMaxWidth().fillMaxHeight()
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(stringResource(R.string.app_name), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                    FilledTonalButton(
                        enabled = state != null && !busy,
                        onClick = {
                            if (!muted) {
                                sound.stop()
                                if (phase == CommutePhase.DEADLINE) silentDeadline = true
                            }
                            model.toggleSound(session?.id?.takeIf { !muted && phase == CommutePhase.DEADLINE })
                        },
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = MaterialTheme.colorScheme.surface,
                            contentColor = MaterialTheme.colorScheme.onSurface,
                        ),
                    ) {
                        Text(stringResource(if (muted) R.string.p3_muted else R.string.p3_unmuted))
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth().selectableGroup(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    CommuteTab.entries.forEach { tab ->
                        val selected = tab == activeTab
                        val shape = RoundedCornerShape(12.dp)
                        Surface(
                            modifier = Modifier.weight(1f).clip(shape)
                                .selectable(selected = selected, role = Role.Tab) { activeTab = tab },
                            shape = shape,
                            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
                            contentColor = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                        ) {
                            Box(
                                modifier = Modifier.heightIn(min = 48.dp).padding(horizontal = 4.dp, vertical = 8.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    stringResource(tab.label),
                                    style = MaterialTheme.typography.labelLarge,
                                    textAlign = TextAlign.Center,
                                )
                            }
                        }
                    }
                }
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    if (state == null) {
                        CircularProgressIndicator(Modifier.align(Alignment.Center))
                    } else stateHolder.SaveableStateProvider(activeTab.name) {
                        when (activeTab) {
                            CommuteTab.Countdown -> {
                                val date = clock.wall.atZone(clock.zone).toLocalDate()
                                val deadlinePassed = !clock.wall.isBefore(
                                    date.atTime(state.settings.targetTime).atZone(clock.zone).toInstant(),
                                )
                                val schedule = session ?: remember(state.settings, clock.zone, date, deadlinePassed) {
                                    CommuteRules.start("preview", state.settings, ClockReading(clock.wall, clock.elapsed, null, clock.zone))
                                }
                                CountdownScreen(
                                    schedule = schedule,
                                    active = session != null,
                                    stats = state.history.stats,
                                    streak = state.streak,
                                    now = clock.wall,
                                    busy = busy,
                                    arrival = arrival,
                                    demoRemaining = demoRemaining,
                                    deadlineStopped = deadlineStopped || muted,
                                    milestoneDismissed = dismissedMilestone == phase?.name,
                                    onDeadlineChange = { time -> model.editSettings { it.copy(targetTime = time) } },
                                    onUseFreeze = {
                                        model.useFreeze(clock.wall.atZone(clock.zone).toLocalDate())
                                    },
                                    onReset = {
                                        sound.stop()
                                        if (session != null) silentDeadline = true
                                        model.reset(session?.id)
                                    },
                                    onDismissMilestone = { dismissedMilestone = phase?.name },
                                    onStopAlarm = {
                                        silentDeadline = true
                                        sound.stop()
                                        session?.let { model.stopAlarm(it.id) }
                                    },
                                    reminderAccess = {
                                        if (!alarmAccess.ready) ReminderAccessButton(alarmAccess, model::refreshAlarmAccess)
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                    fabVisible = fabState != CommuteFab.HIDDEN,
                                )
                            }
                            CommuteTab.Route -> RouteScreen(
                                settings = state.settings,
                                busy = busy,
                                active = session != null || demo != null,
                                onSave = { route ->
                                    model.editSettings {
                                        it.copy(
                                            origin = route.origin,
                                            destination = route.destination,
                                            travelMode = route.travelMode,
                                            prepMinutes = route.prepMinutes,
                                            travelEstimateMinutes = route.travelEstimateMinutes,
                                        )
                                    }
                                },
                                onDemo = { if (model.startDemo()) activeTab = CommuteTab.Countdown },
                                onPreview = { if (resumed && !muted) sound.play(ToneGenerator.TONE_PROP_ACK) },
                                modifier = Modifier.fillMaxSize(),
                            )
                            CommuteTab.History -> HistoryScreen(
                                history = state.history,
                                busy = busy,
                                onClear = { model.clearHistory() },
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    }
                }
            }
        }
    }
}

