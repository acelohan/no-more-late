package com.acelohan.nomorelate.ui

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.acelohan.nomorelate.R
import com.acelohan.nomorelate.platform.alarm.AlarmAccess

@Composable
internal fun ReminderAccessButton(access: AlarmAccess, refresh: () -> Unit) {
    val context = LocalContext.current
    var explaining by rememberSaveable { mutableStateOf(false) }
    var askedForNotifications by rememberSaveable { mutableStateOf(false) }
    var unavailable by remember { mutableStateOf(false) }
    val notifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { refresh() }
    val settings = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { refresh() }

    fun openSettings(intent: Intent) {
        try {
            settings.launch(intent)
        } catch (_: ActivityNotFoundException) {
            unavailable = true
        }
    }

    TextButton(onClick = { explaining = true }, modifier = Modifier.fillMaxWidth()) {
        Text(
            stringResource(R.string.reminder_foreground_only),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    if (explaining) {
        AlertDialog(
            onDismissRequest = { explaining = false },
            title = { Text(stringResource(R.string.reminder_access_title)) },
            text = {
                Text(stringResource(if (!access.notifications) R.string.reminder_notifications_reason else R.string.reminder_exact_reason))
            },
            confirmButton = {
                TextButton(onClick = {
                    explaining = false
                    when {
                        !access.notifications -> {
                            if (Build.VERSION.SDK_INT >= 33 && !askedForNotifications &&
                                context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                            ) {
                                askedForNotifications = true
                                notifications.launch(Manifest.permission.POST_NOTIFICATIONS)
                            } else {
                                openSettings(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                    .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
                            }
                        }
                        !access.exact && Build.VERSION.SDK_INT >= 31 -> openSettings(
                            Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.fromParts("package", context.packageName, null)),
                        )
                    }
                }) {
                    Text(stringResource(R.string.reminder_access_continue))
                }
            },
            dismissButton = {
                TextButton(onClick = { explaining = false }) { Text(stringResource(R.string.reminder_access_later)) }
            },
        )
    }
    if (unavailable) {
        AlertDialog(
            onDismissRequest = { unavailable = false },
            title = { Text(stringResource(R.string.reminder_access_title)) },
            text = { Text(stringResource(R.string.reminder_settings_unavailable)) },
            confirmButton = {
                TextButton(onClick = { unavailable = false }) { Text(stringResource(R.string.p3_done)) }
            },
        )
    }
}
