package com.acelohan.nomorelate.ui.countdown

import android.app.TimePickerDialog
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.acelohan.nomorelate.R
import com.acelohan.nomorelate.domain.*
import com.acelohan.nomorelate.ui.history.tripComparisonText
import com.acelohan.nomorelate.ui.theme.CommutePhaseColor
import com.acelohan.nomorelate.ui.theme.phaseColor
import java.time.Duration
import java.time.Instant
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

private val clockFormat = DateTimeFormatter.ofPattern("HH:mm", Locale.ENGLISH)

@Composable
fun CountdownScreen(
    schedule: CommuteSession,
    active: Boolean,
    stats: HistoryStats,
    streak: StreakState?,
    now: Instant,
    busy: Boolean,
    arrival: CompletedTrip?,
    demoRemaining: Long?,
    deadlineStopped: Boolean,
    milestoneDismissed: Boolean,
    onDeadlineChange: (LocalTime) -> Unit,
    onUseFreeze: () -> Unit,
    onReset: () -> Unit,
    onDismissMilestone: () -> Unit,
    onStopAlarm: () -> Unit,
    reminderAccess: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    fabVisible: Boolean = false,
) {
    val context = LocalContext.current
    val phase = if (active) CommuteRules.phase(schedule, now) else null
    val demo = demoRemaining != null
    val remaining = demoRemaining ?: if (active) Duration.between(now, schedule.targetAt).toMillis().coerceAtLeast(0) else 0
    val total = if (demo) 10_000L else Duration.between(schedule.startedAt, schedule.targetAt).toMillis().coerceAtLeast(1)
    val expired = (active || demo) && remaining == 0L
    val tone = when {
        expired -> MaterialTheme.colorScheme.error
        demo -> MaterialTheme.colorScheme.primary
        phase == CommutePhase.GET_READY -> phaseColor(CommutePhaseColor.GET_READY)
        phase == CommutePhase.LEAVE -> phaseColor(CommutePhaseColor.LEAVE)
        phase == CommutePhase.DEADLINE -> MaterialTheme.colorScheme.error
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val proportion = (remaining.toDouble() / total).coerceIn(0.0, 1.0).toFloat()
    val zone = schedule.zoneId
    val prep = schedule.prepAt?.atZone(zone)?.format(clockFormat)
    val leave = schedule.leaveAt.atZone(zone).format(clockFormat)
    val target = schedule.targetAt.atZone(zone).format(clockFormat)
    val tomorrow = schedule.targetAt.atZone(zone).toLocalDate().isAfter(now.atZone(zone).toLocalDate())
    val fontScale = LocalDensity.current.fontScale
    Column(
        modifier.verticalScroll(rememberScrollState()).padding(bottom = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        StreakCard(
            streak = streak,
            busy = busy,
            onUseFreeze = onUseFreeze,
        )
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        stringResource(R.string.p3_streak, stats.currentStreak),
                        Modifier.weight(1f),
                        color = phaseColor(CommutePhaseColor.GET_READY),
                        style = MaterialTheme.typography.labelLarge,
                    )
                    Text(stringResource(R.string.p3_best, stats.bestStreak), style = MaterialTheme.typography.labelMedium)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.p3_deadline), Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
                    TextButton(
                        enabled = !active && !demo && !busy,
                        onClick = {
                            val current = schedule.settings.targetTime
                            TimePickerDialog(context, { _, hours, mins ->
                                onDeadlineChange(LocalTime.of(hours, mins))
                            }, current.hour, current.minute, true).apply {
                                setTitle(R.string.p3_deadline)
                            }.show()
                        },
                    ) {
                        Text(
                            target,
                            style = MaterialTheme.typography.titleLarge,
                            color = if (active || demo || busy) {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            } else {
                                MaterialTheme.colorScheme.primary
                            },
                        )
                    }
                    TextButton(
                        enabled = !busy && (active || demo || arrival != null),
                        onClick = onReset,
                    ) {
                        Text(stringResource(R.string.p3_reset))
                    }
                }
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    BoxWithConstraints(
                        modifier = Modifier.widthIn(max = if (fontScale > 1.2f) 330.dp else 260.dp)
                            .fillMaxWidth().aspectRatio(1f),
                        contentAlignment = Alignment.Center,
                    ) {
                        val ringText = if (maxWidth < 245.dp || fontScale > 1.5f) {
                            MaterialTheme.typography.headlineSmall
                        } else MaterialTheme.typography.headlineMedium
                        val trackColor = MaterialTheme.colorScheme.surfaceVariant
                        Canvas(Modifier.matchParentSize()) {
                            val width = 8.dp.toPx()
                            val inset = width / 2
                            val arcSize = Size(size.width - width, size.height - width)
                            drawCircle(trackColor, radius = size.minDimension / 2 - inset, style = Stroke(width))
                            val sweep = if (expired) 360f else proportion * 360f
                            if (sweep > 0f) drawArc(
                                color = tone,
                                startAngle = -90f,
                                sweepAngle = sweep,
                                useCenter = false,
                                topLeft = Offset(inset, inset),
                                size = arcSize,
                                style = Stroke(width, cap = StrokeCap.Round),
                            )
                        }
                        Column(
                            Modifier.fillMaxWidth(.78f),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(stringResource(when {
                                demo -> R.string.p3_demo
                                expired -> R.string.p3_time_up
                                active -> R.string.p3_counting
                                else -> R.string.p3_ready
                            }), style = MaterialTheme.typography.labelMedium, color = tone, textAlign = TextAlign.Center)
                            Text(
                                durationLabel(remaining),
                                style = ringText.copy(fontFeatureSettings = "tnum"),
                                maxLines = 1,
                            )
                            if (fontScale <= 1.3f && !demo) Text(
                                if (active) stringResource(if (tomorrow) R.string.p3_target_tomorrow else R.string.p3_target, target)
                                else stringResource(R.string.p3_set_and_start),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                }
            }
        }
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Timeline(prep = prep, leave = leave, target = target, phase = phase, active = active)
                Text(stringResource(when (phase) {
                    CommutePhase.GET_READY -> R.string.p3_getting_ready
                    CommutePhase.LEAVE -> R.string.p3_leaving
                    CommutePhase.DEADLINE -> R.string.p3_deadline_passed
                    else -> if (active) R.string.p3_waiting else R.string.p3_estimate_hint
                }), style = MaterialTheme.typography.bodySmall)
            }
        }
        when {
            demo && expired -> Banner(
                stringResource(R.string.p3_demo_done), stringResource(R.string.p3_demo_detail),
                phaseColor(CommutePhaseColor.GET_READY),
                stringResource(R.string.p3_done), onReset,
            )
            demo -> Unit
            active && phase == CommutePhase.DEADLINE -> Banner(
                stringResource(R.string.p3_time_up), stringResource(R.string.p3_deadline_passed),
                MaterialTheme.colorScheme.error,
                if (deadlineStopped) null else stringResource(R.string.p3_stop_alarm), onStopAlarm,
            )
            active && !milestoneDismissed && phase == CommutePhase.GET_READY -> Banner(
                stringResource(R.string.p3_getting_ready), stringResource(R.string.p3_getting_ready_detail, leave),
                phaseColor(CommutePhaseColor.GET_READY), stringResource(R.string.p3_got_it), onDismissMilestone,
            )
            active && !milestoneDismissed && phase == CommutePhase.LEAVE -> Banner(
                stringResource(R.string.p3_leaving), stringResource(R.string.p3_leave_detail),
                phaseColor(CommutePhaseColor.LEAVE), stringResource(R.string.p3_got_it), onDismissMilestone,
            )
            !active && arrival != null -> Banner(
                stringResource(if (arrival.onTime) R.string.p3_arrived_on_time else R.string.p3_arrived_late),
                tripComparisonText(arrival),
                if (arrival.onTime) phaseColor(CommutePhaseColor.GET_READY) else MaterialTheme.colorScheme.error,
            )
        }
        reminderAccess()
        if (fabVisible) {
            Spacer(Modifier.height(88.dp))
        }
    }
}

private enum class MilestoneState { UPCOMING, CURRENT, DONE }

@Composable
private fun Timeline(
    prep: String?,
    leave: String,
    target: String,
    phase: CommutePhase?,
    active: Boolean,
) {
    Row(Modifier.fillMaxWidth()) {
        TimelineItem(
            label = stringResource(R.string.p3_prep),
            time = prep ?: "—",
            accent = phaseColor(CommutePhaseColor.GET_READY),
            state = milestoneState(active, current = phase == CommutePhase.GET_READY, done = phase == CommutePhase.LEAVE || phase == CommutePhase.DEADLINE),
            modifier = Modifier.weight(1f),
        )
        TimelineItem(
            label = stringResource(R.string.p3_leave),
            time = leave,
            accent = phaseColor(CommutePhaseColor.LEAVE),
            state = milestoneState(active, current = phase == CommutePhase.LEAVE, done = phase == CommutePhase.DEADLINE),
            modifier = Modifier.weight(1f),
        )
        TimelineItem(
            label = stringResource(R.string.p3_deadline),
            time = target,
            accent = MaterialTheme.colorScheme.error,
            state = milestoneState(active, current = phase == CommutePhase.DEADLINE, done = false),
            modifier = Modifier.weight(1f),
        )
    }
}

private fun milestoneState(active: Boolean, current: Boolean, done: Boolean): MilestoneState = when {
    !active -> MilestoneState.UPCOMING
    current -> MilestoneState.CURRENT
    done -> MilestoneState.DONE
    else -> MilestoneState.UPCOMING
}

@Composable
private fun TimelineItem(label: String, time: String, accent: Color, state: MilestoneState, modifier: Modifier = Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            time,
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
            color = when (state) {
                MilestoneState.CURRENT -> accent
                MilestoneState.DONE -> MaterialTheme.colorScheme.onSurface
                MilestoneState.UPCOMING -> MaterialTheme.colorScheme.onSurfaceVariant
            },
        )
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            textAlign = TextAlign.Center,
            color = if (state == MilestoneState.CURRENT) accent else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun Banner(title: String, detail: String, accent: Color, action: String? = null, onAction: () -> Unit = {}) {
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp), color = accent.copy(alpha = .13f)) {
        val text: @Composable () -> Unit = {
            Text(title, color = accent, style = MaterialTheme.typography.titleSmall)
            Text(detail, color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.bodySmall)
        }
        val button: @Composable () -> Unit = {
            if (action != null) TextButton(onClick = onAction) { Text(action, color = accent) }
        }
        val padding = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
        if (LocalDensity.current.fontScale > 1.3f) {
            Column(padding) {
                text()
                button()
            }
        } else {
            Row(padding, verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) { text() }
                button()
            }
        }
    }
}

private fun durationLabel(millis: Long): String {
    val seconds = (millis + 999) / 1_000
    return String.format(Locale.ENGLISH, "%02d:%02d:%02d", seconds / 3600, seconds / 60 % 60, seconds % 60)
}

