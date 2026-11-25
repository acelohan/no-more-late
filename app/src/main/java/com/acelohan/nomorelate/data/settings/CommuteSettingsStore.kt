package com.acelohan.nomorelate.data.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.acelohan.nomorelate.domain.CommuteSettings
import com.acelohan.nomorelate.domain.TravelMode
import java.io.IOException
import java.time.LocalTime
import java.time.format.DateTimeParseException
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map

class CommuteSettingsStore(private val store: DataStore<Preferences>) {
    val settings = store.data
        .catch { error -> if (error is IOException) emit(emptyPreferences()) else throw error }
        .map(::read)

    suspend fun update(transform: (CommuteSettings) -> CommuteSettings) {
        store.edit { preferences ->
            val next = transform(read(preferences))
            preferences[origin] = next.origin
            preferences[destination] = next.destination
            preferences[travelMode] = next.travelMode.name
            preferences[prepMinutes] = next.prepMinutes
            preferences[estimateMinutes] = next.travelEstimateMinutes
            preferences[deadline] = next.targetTime.toString()
            preferences[muted] = next.isMuted
        }
    }

    private fun read(preferences: Preferences): CommuteSettings = CommuteSettings(
        origin = preferences[origin] ?: defaults.origin,
        destination = preferences[destination] ?: defaults.destination,
        travelMode = TravelMode.entries.firstOrNull { it.name == preferences[travelMode] }
            ?: defaults.travelMode,
        prepMinutes = preferences[prepMinutes]?.takeIf { it in 0..180 } ?: defaults.prepMinutes,
        travelEstimateMinutes = preferences[estimateMinutes]?.takeIf { it in 1..300 }
            ?: defaults.travelEstimateMinutes,
        targetTime = try {
            preferences[deadline]?.let(LocalTime::parse) ?: defaults.targetTime
        } catch (_: DateTimeParseException) {
            defaults.targetTime
        },
        isMuted = preferences[muted] ?: defaults.isMuted,
    )

    private companion object {
        val defaults = CommuteSettings()
        val origin = stringPreferencesKey("origin")
        val destination = stringPreferencesKey("destination")
        val travelMode = stringPreferencesKey("travel_mode")
        val prepMinutes = intPreferencesKey("prep_minutes")
        val estimateMinutes = intPreferencesKey("estimate_minutes")
        val deadline = stringPreferencesKey("deadline")
        val muted = booleanPreferencesKey("muted")
    }
}
