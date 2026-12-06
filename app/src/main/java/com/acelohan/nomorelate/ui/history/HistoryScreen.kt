package com.acelohan.nomorelate.ui.history

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.acelohan.nomorelate.R
import com.acelohan.nomorelate.data.CommuteHistory
import com.acelohan.nomorelate.domain.CompletedTrip
import com.acelohan.nomorelate.domain.EstimateComparison
import com.acelohan.nomorelate.ui.theme.CommutePhaseColor
import com.acelohan.nomorelate.ui.theme.phaseColor
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import kotlin.math.abs

private val timeFormatter = DateTimeFormatter.ofPattern("HH:mm", Locale.ENGLISH)

private fun formatArrival(arrivedAt: Instant): String {
    val local = arrivedAt.atZone(ZoneId.systemDefault())
    val date = local.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(Locale.getDefault()))
    return "$date · ${local.format(timeFormatter)}"
}

@Composable
fun HistoryScreen(
    history: CommuteHistory,
    busy: Boolean,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var confirmClear by rememberSaveable { mutableStateOf(false) }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            HistoryCard {
                Text(stringResource(R.string.history_heading), style = MaterialTheme.typography.titleMedium)
                Text(
                    stringResource(R.string.history_counts, history.stats.total, history.stats.onTime),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium,
                )
                if (history.stats.total == 0) {
                    Text(
                        stringResource(R.string.history_empty),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                } else {
                    OutlinedButton(
                        enabled = !busy,
                        onClick = { confirmClear = true },
                        modifier = Modifier.align(Alignment.End),
                    ) {
                        Text(stringResource(R.string.history_clear))
                    }
                }
            }
        }

        items(history.recent, key = { it.sessionId }) { trip ->
            TripCard(trip)
        }
    }

    if (confirmClear && history.stats.total > 0) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text(stringResource(R.string.history_clear_question)) },
            text = { Text(stringResource(R.string.history_clear_explanation)) },
            confirmButton = {
                TextButton(
                    enabled = !busy,
                    onClick = {
                        confirmClear = false
                        onClear()
                    },
                ) {
                    Text(stringResource(R.string.history_delete_all), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmClear = false }) {
                    Text(stringResource(R.string.history_cancel))
                }
            },
        )
    }
}

@Composable
private fun TripCard(trip: CompletedTrip) {
    val onTimeColor = phaseColor(CommutePhaseColor.GET_READY)
    val lateColor = MaterialTheme.colorScheme.error
    HistoryCard {
        Text(formatArrival(trip.arrivedAt), style = MaterialTheme.typography.titleSmall)
        Text(
            stringResource(if (trip.onTime) R.string.history_on_time else R.string.history_late),
            color = if (trip.onTime) onTimeColor else lateColor,
            style = MaterialTheme.typography.labelMedium,
        )
        Text(
            stringResource(R.string.history_duration, trip.actualMinutes, trip.estimatedMinutes),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodyMedium,
        )
        Text(
            tripComparisonText(trip),
            color = when (trip.comparison) {
                EstimateComparison.UNDER -> onTimeColor
                EstimateComparison.CLOSE -> MaterialTheme.colorScheme.onSurfaceVariant
                EstimateComparison.OVER -> lateColor
            },
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}

@Composable
fun tripComparisonText(trip: CompletedTrip): String = when (trip.comparison) {
    EstimateComparison.UNDER -> stringResource(R.string.history_under_estimate, abs(trip.differenceMinutes))
    EstimateComparison.CLOSE -> stringResource(R.string.history_close_to_estimate)
    EstimateComparison.OVER -> stringResource(R.string.history_over_estimate, abs(trip.differenceMinutes))
}

@Composable
private fun HistoryCard(content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            content = content,
        )
    }
}
