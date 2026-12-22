package com.jarvis.app.core.weather

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.CancellationSignal
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import kotlin.coroutines.resume
import kotlin.math.roundToInt

data class WeatherSummary(val temperature: Int, val description: String) {
    val compact: String get() = "$temperature°"
}

object WeatherService {
    suspend fun current(context: Context): WeatherSummary? {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION)
            != PackageManager.PERMISSION_GRANTED) return null

        // Some Android location providers never invoke their callback; never leave the UI
        // spinning forever while waiting for a position.
        val location = withTimeoutOrNull(10_000L) { obtainApproximateLocation(context) } ?: return null
        return withContext(Dispatchers.IO) {
            var connection: HttpURLConnection? = null
            try {
                val url = URL(
                    "https://api.open-meteo.com/v1/forecast?latitude=${location.latitude}" +
                        "&longitude=${location.longitude}&current=temperature_2m,weather_code&timezone=auto"
                )
                connection = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 8000
                    readTimeout = 8000
                }
                if (connection.responseCode !in 200..299) return@withContext null
                val body = connection.inputStream.bufferedReader().use { it.readText() }
                val current = JSONObject(body).getJSONObject("current")
                WeatherSummary(
                    current.getDouble("temperature_2m").roundToInt(),
                    descriptionFor(current.getInt("weather_code"))
                )
            } catch (_: Exception) {
                null
            } finally {
                connection?.disconnect()
            }
        }
    }

    @Suppress("MissingPermission")
    private suspend fun obtainApproximateLocation(context: Context): Location? {
        val manager = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                suspendCancellableCoroutine { continuation ->
                    val cancellation = CancellationSignal()
                    continuation.invokeOnCancellation { cancellation.cancel() }
                    try {
                        manager.getCurrentLocation(
                            LocationManager.NETWORK_PROVIDER,
                            cancellation,
                            context.mainExecutor
                        ) { location ->
                            if (continuation.isActive) continuation.resume(location)
                        }
                    } catch (_: Exception) {
                        if (continuation.isActive) continuation.resume(null)
                    }
                }
            } else {
                manager.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
                    ?: manager.getLastKnownLocation(LocationManager.PASSIVE_PROVIDER)
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun descriptionFor(code: Int): String = when (code) {
        0 -> "Dégagé"
        1, 2 -> "Peu nuageux"
        3 -> "Nuageux"
        45, 48 -> "Brouillard"
        51, 53, 55, 56, 57 -> "Bruine"
        61, 63, 65, 66, 67 -> "Pluie"
        71, 73, 75, 77, 85, 86 -> "Neige"
        80, 81, 82 -> "Averses"
        95, 96, 99 -> "Orage"
        else -> "Météo"
    }
}
