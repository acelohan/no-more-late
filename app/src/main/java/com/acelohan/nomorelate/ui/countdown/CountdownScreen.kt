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
import java.time.Duration
import java.time.Instant
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

private val clockFormat = DateTimeFormatter.ofPattern("HH:mm", Locale.ENGLISH)
private val green = Color(0xFF6EE7B7)
private val amber = Color(0xFFFCD34D)
private val red = Color(0xFFFF91A4)
private val sky = Color(0xFF7DD3FC)
private val track = Color(0xFF263248)

@Composable
fun CountdownScreen(
    schedule: CommuteSession,
    active: Boolean,
    stats: HistoryStats,
    now: Instant,
    busy: Boolean,
    arrival: CompletedTrip?,
    demoRemaining: Long?,
    deadlineStopped: Boolean,
    milestoneDismissed: Boolean,
    onDeadlineChange: (LocalTime) -> Unit,
    onStart: () -> Unit,
    onArrive: () -> Unit,
    onReset: () -> Unit,
    onDismissMilestone: () -> Unit,
    onStopAlarm: () -> Unit,
    reminderAccess: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val phase = if (active) CommuteRules.phase(schedule, now) else null
    val demo = demoRemaining != null
    val remaining = demoRemaining ?: if (active) Duration.between(now, schedule.targetAt).toMillis().coerceAtLeast(0) else 0
    val total = if (demo) 10_000L else Duration.between(schedule.startedAt, schedule.targetAt).toMillis().coerceAtLeast(1)
    val expired = (active || demo) && remaining == 0L
    val tone = when {
        expired -> red
        demo || active && remaining <= 300_000L -> amber
        active -> green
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
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
        ) {
            Row(
                Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    stringResource(R.string.p3_streak, stats.currentStreak),
                    Modifier.weight(1f),
                    color = amber,
                    style = MaterialTheme.typography.labelLarge,
                )
                Text(stringResource(R.string.p3_best, stats.bestStreak), style = MaterialTheme.typography.labelMedium)
            }
        }
        Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
            Row(
                Modifier.padding(horizontal = 10.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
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
                    Text(target, color = if (active || demo || busy) MaterialTheme.colorScheme.onSurfaceVariant else sky)
                }
                TextButton(
                    enabled = !busy && (active || demo || arrival != null),
                    onClick = onReset,
                    colors = ButtonDefaults.textButtonColors(contentColor = sky),
                ) {
                    Text(stringResource(R.string.p3_reset))
                }
            }
        }
        Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp)) {
            Box(
                Modifier.padding(vertical = 10.dp, horizontal = 6.dp),
                contentAlignment = Alignment.Center,
            ) {
                BoxWithConstraints(
                    modifier = Modifier.widthIn(max = if (fontScale > 1.2f) 310.dp else 226.dp)
                        .fillMaxWidth().aspectRatio(1f),
                    contentAlignment = Alignment.Center,
                ) {
                    val ringText = if (maxWidth < 215.dp || fontScale > 1.5f) {
                        MaterialTheme.typography.headlineSmall
                    } else MaterialTheme.typography.headlineMedium
                    Canvas(Modifier.matchParentSize()) {
                        val width = 8.dp.toPx()
                        val inset = width / 2
                        val arcSize = Size(size.width - width, size.height - width)
                        drawCircle(track, radius = size.minDimension / 2 - inset, style = Stroke(width))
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
                        if (!demo) Button(
                            onClick = if (active) onArrive else onStart,
                            enabled = !busy,
                            colors = if (active) ButtonDefaults.buttonColors(
                                containerColor = Color(0xFF047857), contentColor = Color.White,
                            ) else ButtonDefaults.buttonColors(),
                        ) {
                            Text(stringResource(if (active) R.string.p3_arrive else R.string.p3_start))
                        }
                    }
                }
            }
        }
        Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
            Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Milestone(stringResource(R.string.p3_prep), prep ?: "—", amber, Modifier.weight(1f))
                    Milestone(stringResource(R.string.p3_leave), leave, sky, Modifier.weight(1f))
                }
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
                stringResource(R.string.p3_demo_done), stringResource(R.string.p3_demo_detail), green,
                stringResource(R.string.p3_done), onReset,
            )
            demo -> Unit
            active && phase == CommutePhase.DEADLINE -> Banner(
                stringResource(R.string.p3_time_up), stringResource(R.string.p3_deadline_passed), red,
                if (deadlineStopped) null else stringResource(R.string.p3_stop_alarm), onStopAlarm,
            )
            active && !milestoneDismissed && phase == CommutePhase.GET_READY -> Banner(
                stringResource(R.string.p3_getting_ready), stringResource(R.string.p3_getting_ready_detail, leave),
                amber, stringResource(R.string.p3_got_it), onDismissMilestone,
            )
            active && !milestoneDismissed && phase == CommutePhase.LEAVE -> Banner(
                stringResource(R.string.p3_leaving), stringResource(R.string.p3_leave_detail),
                sky, stringResource(R.string.p3_got_it), onDismissMilestone,
            )
            !active && arrival != null -> Banner(
                stringResource(if (arrival.onTime) R.string.p3_arrived_on_time else R.string.p3_arrived_late),
                tripComparisonText(arrival), if (arrival.onTime) green else amber,
            )
        }
        reminderAccess()
    }
}

@Composable
private fun Milestone(label: String, time: String, accent: Color, modifier: Modifier) {
    Surface(modifier, shape = RoundedCornerShape(8.dp), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
            Text(label, style = MaterialTheme.typography.labelMedium)
            Text(time, color = accent, style = MaterialTheme.typography.titleMedium)
        }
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
