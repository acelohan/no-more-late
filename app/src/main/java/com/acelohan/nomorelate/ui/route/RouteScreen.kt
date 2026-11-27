package com.acelohan.nomorelate.ui.route

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.acelohan.nomorelate.R
import com.acelohan.nomorelate.domain.CommuteSettings
import com.acelohan.nomorelate.domain.TravelMode
import com.acelohan.nomorelate.platform.maps.DirectionsResult
import com.acelohan.nomorelate.platform.maps.openDirections

@Composable
fun RouteScreen(
    settings: CommuteSettings,
    busy: Boolean,
    active: Boolean,
    onSave: (CommuteSettings) -> Unit,
    onDemo: () -> Unit,
    onPreview: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val focus = LocalFocusManager.current
    var origin by rememberSaveable(settings.origin) { mutableStateOf(settings.origin) }
    var destination by rememberSaveable(settings.destination) { mutableStateOf(settings.destination) }
    var vehicle by rememberSaveable(settings.travelMode) { mutableStateOf(settings.travelMode) }
    var prep by rememberSaveable(settings.prepMinutes) { mutableStateOf(settings.prepMinutes.toString()) }
    var travel by rememberSaveable(settings.travelEstimateMinutes) {
        mutableStateOf(settings.travelEstimateMinutes.toString())
    }
    var directionsResult by rememberSaveable(origin, destination, vehicle) {
        mutableStateOf<DirectionsResult?>(null)
    }

    val prepMinutes = prep.toIntOrNull()?.takeIf { it in 0..180 }
    val travelMinutes = travel.toIntOrNull()?.takeIf { it in 1..300 }
    val changed = origin.trim() != settings.origin || destination.trim() != settings.destination ||
        vehicle != settings.travelMode || prepMinutes != settings.prepMinutes ||
        travelMinutes != settings.travelEstimateMinutes

    Column(
        modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        RouteCard(title = stringResource(R.string.route_locations_vehicle)) {
            OutlinedTextField(
                value = origin,
                onValueChange = { origin = it },
                label = { Text(stringResource(R.string.route_home)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                enabled = !busy,
            )
            OutlinedTextField(
                value = destination,
                onValueChange = { destination = it },
                label = { Text(stringResource(R.string.route_work)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                enabled = !busy,
            )
            Text(stringResource(R.string.route_vehicle), style = MaterialTheme.typography.labelLarge)
            RouteControlPair(
                first = { slot ->
                    FilterChip(
                        selected = vehicle == TravelMode.MOTORCYCLE,
                        onClick = { vehicle = TravelMode.MOTORCYCLE },
                        label = { Text(stringResource(R.string.route_motorcycle)) },
                        modifier = slot,
                        enabled = !busy,
                    )
                },
                second = { slot ->
                    FilterChip(
                        selected = vehicle == TravelMode.CAR,
                        onClick = { vehicle = TravelMode.CAR },
                        label = { Text(stringResource(R.string.route_car)) },
                        modifier = slot,
                        enabled = !busy,
                    )
                },
            )
            OutlinedButton(
                onClick = {
                    focus.clearFocus()
                    directionsResult = openDirections(context, origin, destination, vehicle)
                },
                enabled = !busy,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(R.string.route_open_maps))
            }
            val error = when (directionsResult) {
                DirectionsResult.MISSING_ADDRESS -> R.string.route_maps_missing_address
                DirectionsResult.URL_TOO_LONG -> R.string.route_maps_address_too_long
                DirectionsResult.NO_HANDLER -> R.string.route_maps_no_handler
                DirectionsResult.OPENED, null -> null
            }
            if (error != null) {
                Text(
                    stringResource(error),
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }

        RouteCard(title = stringResource(R.string.route_time_estimates)) {
            RouteControlPair(
                first = { slot ->
                    MinutesField(
                        value = prep,
                        onValueChange = { prep = it },
                        label = stringResource(R.string.route_prep_minutes),
                        error = if (prepMinutes == null) stringResource(R.string.route_invalid_prep) else null,
                        enabled = !busy,
                        modifier = slot,
                    )
                },
                second = { slot ->
                    MinutesField(
                        value = travel,
                        onValueChange = { travel = it },
                        label = stringResource(R.string.route_travel_minutes),
                        error = if (travelMinutes == null) stringResource(R.string.route_invalid_travel) else null,
                        enabled = !busy,
                        modifier = slot,
                    )
                },
            )
            Text(
                stringResource(R.string.route_estimate_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Button(
                onClick = {
                    focus.clearFocus()
                    if (prepMinutes != null && travelMinutes != null) {
                        onSave(
                            settings.copy(
                                origin = origin.trim(),
                                destination = destination.trim(),
                                travelMode = vehicle,
                                prepMinutes = prepMinutes,
                                travelEstimateMinutes = travelMinutes,
                            ),
                        )
                    }
                },
                enabled = !busy && changed && prepMinutes != null && travelMinutes != null,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(R.string.route_save))
            }
        }

        RouteCard(title = stringResource(R.string.route_alarm_test)) {
            RouteControlPair(
                first = { slot ->
                    OutlinedButton(
                        onClick = onDemo,
                        enabled = !busy && !active,
                        modifier = slot,
                    ) {
                        Text(stringResource(R.string.route_demo))
                    }
                },
                second = { slot ->
                    OutlinedButton(onClick = onPreview, enabled = !busy, modifier = slot) {
                        Text(stringResource(R.string.route_preview_sound))
                    }
                },
            )
            if (active) {
                Text(
                    stringResource(R.string.route_active_demo_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun RouteCard(title: String, content: @Composable () -> Unit) {
    Surface(modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            content()
        }
    }
}

@Composable
private fun RouteControlPair(
    first: @Composable (Modifier) -> Unit,
    second: @Composable (Modifier) -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        if (maxWidth < 280.dp || LocalDensity.current.fontScale > 1.3f) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                first(Modifier.fillMaxWidth())
                second(Modifier.fillMaxWidth())
            }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                first(Modifier.weight(1f))
                second(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun MinutesField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    error: String?,
    enabled: Boolean,
    modifier: Modifier,
) {
    OutlinedTextField(
        value = value,
        onValueChange = { updated ->
            if (updated.length <= 3 && updated.all { it.isDigit() }) onValueChange(updated)
        },
        label = { Text(label) },
        supportingText = if (error == null) null else { { Text(error) } },
        isError = error != null,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        singleLine = true,
        enabled = enabled,
        modifier = modifier,
    )
}
