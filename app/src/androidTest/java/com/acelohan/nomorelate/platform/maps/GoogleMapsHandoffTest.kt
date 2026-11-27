package com.acelohan.nomorelate.platform.maps

import android.content.ActivityNotFoundException
import android.content.Intent
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.acelohan.nomorelate.domain.TravelMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class GoogleMapsHandoffTest {
    @Test
    fun sendsEncodedMotorcycleDirectionsToMapsFirst() {
        val launched = mutableListOf<Intent>()
        val origin = "  12 Đồng Khởi & A/B  "
        val destination = "Work #1 + annex"
        val result = openDirections(origin, destination, TravelMode.MOTORCYCLE) { launched.add(it) }

        assertEquals(DirectionsResult.OPENED, result)
        val maps = launched.single()
        assertEquals("com.google.android.apps.maps", maps.`package`)
        assertEquals(Intent.ACTION_VIEW, maps.action)
        val url = requireNotNull(maps.data)
        assertEquals("https", url.scheme)
        assertEquals("www.google.com", url.host)
        assertEquals("/maps/dir/", url.path)
        assertEquals("1", url.getQueryParameter("api"))
        assertEquals(origin.trim(), url.getQueryParameter("origin"))
        assertEquals(destination, url.getQueryParameter("destination"))
        assertEquals("two-wheeler", url.getQueryParameter("travelmode"))
    }

    @Test
    fun triesSameCarUrlWithoutPackageWhenMapsIsAbsent() {
        val launched = mutableListOf<Intent>()
        val result = openDirections("Home", "Work", TravelMode.CAR) { intent ->
            launched.add(intent)
            if (intent.`package` != null) throw ActivityNotFoundException()
        }

        assertEquals(DirectionsResult.OPENED, result)
        assertEquals(2, launched.size)
        assertNull(launched.last().`package`)
        assertEquals(launched.first().data, launched.last().data)
        assertEquals("driving", launched.last().data?.getQueryParameter("travelmode"))
    }

    @Test
    fun rejectsMissingAddressesWithoutLaunchingAndReportsUnavailableHandler() {
        var attempted = false
        val missing = openDirections("Home", " ", TravelMode.CAR) { attempted = true }
        assertEquals(DirectionsResult.MISSING_ADDRESS, missing)
        assertFalse(attempted)

        val oversized = openDirections("A".repeat(2_048), "Work", TravelMode.CAR) { attempted = true }
        assertEquals(DirectionsResult.URL_TOO_LONG, oversized)
        assertFalse(attempted)

        val result = openDirections("Home", "Work", TravelMode.CAR) { throw ActivityNotFoundException() }
        assertEquals(DirectionsResult.NO_HANDLER, result)
    }
}
