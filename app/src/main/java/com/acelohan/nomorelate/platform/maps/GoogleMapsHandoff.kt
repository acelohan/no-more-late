package com.acelohan.nomorelate.platform.maps

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import com.acelohan.nomorelate.domain.TravelMode

private const val MAPS_PACKAGE = "com.google.android.apps.maps"

internal enum class DirectionsResult { OPENED, MISSING_ADDRESS, URL_TOO_LONG, NO_HANDLER }

internal fun openDirections(
    context: Context,
    origin: String,
    destination: String,
    mode: TravelMode,
): DirectionsResult = openDirections(origin, destination, mode, context::startActivity)

internal fun openDirections(
    origin: String,
    destination: String,
    mode: TravelMode,
    startActivity: (Intent) -> Unit,
): DirectionsResult {
    if (origin.isBlank() || destination.isBlank()) return DirectionsResult.MISSING_ADDRESS
    val directions = Uri.parse("https://www.google.com/maps/dir/").buildUpon()
        .appendQueryParameter("api", "1")
        .appendQueryParameter("origin", origin.trim())
        .appendQueryParameter("destination", destination.trim())
        .appendQueryParameter(
            "travelmode",
            when (mode) {
                TravelMode.MOTORCYCLE -> "two-wheeler"
                TravelMode.CAR -> "driving"
            },
        )
        .build()
    if (directions.toString().length > 2_048) return DirectionsResult.URL_TOO_LONG

    val web = Intent(Intent.ACTION_VIEW, directions)
    val maps = Intent(web).setPackage(MAPS_PACKAGE)
    return if (tryLaunch(maps, startActivity) || tryLaunch(web, startActivity)) {
        DirectionsResult.OPENED
    } else {
        DirectionsResult.NO_HANDLER
    }
}

private fun tryLaunch(intent: Intent, startActivity: (Intent) -> Unit): Boolean = try {
    startActivity(intent)
    true
} catch (_: ActivityNotFoundException) {
    false
} catch (_: SecurityException) {
    false
}
