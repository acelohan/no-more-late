package com.acelohan.nomorelate.ui.countdown

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.acelohan.nomorelate.R
import com.acelohan.nomorelate.domain.StreakDayStatus
import com.acelohan.nomorelate.domain.StreakState
import com.acelohan.nomorelate.domain.StreakTier
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter

private val dayFormatter = DateTimeFormatter.ofPattern("EEE")

@Composable
fun StreakCard(
    streak: StreakState?,
    busy: Boolean,
    onUseFreeze: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (streak == null) return

    Card(modifier = modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.streak_current, streak.currentStreak),
                    Modifier.weight(1f),
                    color = streakColor(streak.currentStreak),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    stringResource(R.string.streak_best, streak.bestStreak),
                    style = MaterialTheme.typography.labelMedium,
                )
            }

            Text(
                stringResource(streak.tier.label),
                style = MaterialTheme.typography.labelMedium,
                color = streakColor(streak.currentStreak),
            )

            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                streak.week.forEach { day ->
                    Column(
                        Modifier.weight(1f),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = dayColor(day.status),
                            modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                        ) {
                            Box(Modifier.padding(vertical = 3.dp), contentAlignment = Alignment.Center) {
                                Text(
                                    day.date.format(dayFormatter),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color.White,
                                    textAlign = TextAlign.Center,
                                    maxLines = 1,
                                )
                            }
                        }
                        Text(
                            when (day.status) {
                                StreakDayStatus.PERFECT -> stringResource(R.string.streak_status_perfect)
                                StreakDayStatus.GRACE -> stringResource(R.string.streak_status_grace)
                                StreakDayStatus.FROZEN -> stringResource(R.string.streak_status_frozen)
                                StreakDayStatus.MISSED -> stringResource(R.string.streak_status_missed)
                                StreakDayStatus.UPCOMING -> stringResource(R.string.streak_status_upcoming)
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }

            Text(
                stringResource(R.string.streak_freeze, streak.freezeCount),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Text(
                when (streak.today.status) {
                    StreakDayStatus.PERFECT -> stringResource(R.string.streak_message_perfect)
                    StreakDayStatus.GRACE -> stringResource(R.string.streak_message_grace)
                    StreakDayStatus.FROZEN -> stringResource(R.string.streak_message_frozen)
                    StreakDayStatus.MISSED -> stringResource(R.string.streak_message_missed)
                    StreakDayStatus.UPCOMING -> stringResource(R.string.streak_message_upcoming)
                },
                style = MaterialTheme.typography.bodyMedium,
            )

            if (streak.today.status == StreakDayStatus.MISSED && streak.freezeCount > 0) {
                TextButton(onClick = onUseFreeze, enabled = !busy) {
                    Text(stringResource(R.string.streak_use_freeze))
                }
            }
        }
    }
}

private fun streakColor(streak: Int): Color = when {
    streak >= 14 -> Color(0xFFFF6D00)
    streak >= 7 -> Color(0xFFFF8A00)
    streak >= 3 -> Color(0xFFFFB300)
    else -> Color(0xFFFFC107)
}

private fun dayColor(status: StreakDayStatus): Color = when (status) {
    StreakDayStatus.PERFECT -> Color(0xFF16A34A)
    StreakDayStatus.GRACE -> Color(0xFFEA580C)
    StreakDayStatus.FROZEN -> Color(0xFF2563EB)
    StreakDayStatus.MISSED -> Color(0xFFDC2626)
    StreakDayStatus.UPCOMING -> Color(0xFF94A3B8)
}

private val StreakTier.label: Int
    get() = when (this) {
        StreakTier.SPARK -> R.string.streak_tier_spark
        StreakTier.FLAME -> R.string.streak_tier_flame
        StreakTier.BONFIRE -> R.string.streak_tier_bonfire
        StreakTier.INFERNO -> R.string.streak_tier_inferno
    }
