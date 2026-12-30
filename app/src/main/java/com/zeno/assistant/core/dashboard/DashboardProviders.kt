package com.zeno.assistant.core.dashboard

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CalendarContract
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

data class WeatherSnapshot(
    val city: String,
    val temperatureC: Int,
    val condition: String,
    val windKmh: Int,
    val updatedAt: Long = System.currentTimeMillis()
)

data class CalendarEventSummary(
    val title: String,
    val startTimeMs: Long,
    val displayTime: String
)

/**
 * Fetches live weather from Open-Meteo (free, no API key required).
 */
class WeatherProvider {
    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun fetch(cityName: String): Result<WeatherSnapshot> = withContext(Dispatchers.IO) {
        val cleaned = cityName.trim().ifBlank { "Kochi" }
        runCatching {
            val encoded = URLEncoder.encode(cleaned, "UTF-8")
            val geoReq = Request.Builder()
                .url("https://geocoding-api.open-meteo.com/v1/search?name=$encoded&count=1&language=en&format=json")
                .build()
            val (lat, lon, resolvedName) = client.newCall(geoReq).execute().use { resp ->
                if (!resp.isSuccessful) error("Weather lookup failed (${resp.code})")
                val root = json.parseToJsonElement(resp.body?.string().orEmpty()).jsonObject
                val first = root["results"]?.jsonArray?.firstOrNull()?.jsonObject
                    ?: error("City \"$cleaned\" not found.")
                Triple(
                    first["latitude"]?.jsonPrimitive?.doubleOrNull ?: error("Missing latitude"),
                    first["longitude"]?.jsonPrimitive?.doubleOrNull ?: error("Missing longitude"),
                    first["name"]?.jsonPrimitive?.content ?: cleaned
                )
            }

            val wxReq = Request.Builder()
                .url("https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon&current=temperature_2m,weather_code,wind_speed_10m")
                .build()
            client.newCall(wxReq).execute().use { resp ->
                if (!resp.isSuccessful) error("Forecast failed (${resp.code})")
                val root = json.parseToJsonElement(resp.body?.string().orEmpty()).jsonObject
                val cur = root["current"]?.jsonObject ?: error("No current weather")
                val temp = cur["temperature_2m"]?.jsonPrimitive?.doubleOrNull?.roundToInt() ?: 0
                val wind = cur["wind_speed_10m"]?.jsonPrimitive?.doubleOrNull?.roundToInt() ?: 0
                val code = cur["weather_code"]?.jsonPrimitive?.intOrNull ?: 0
                WeatherSnapshot(
                    city = resolvedName,
                    temperatureC = temp,
                    condition = wmoCodeToText(code),
                    windKmh = wind
                )
            }
        }
    }

    private fun wmoCodeToText(code: Int): String = when (code) {
        0 -> "Clear sky"
        1, 2 -> "Partly cloudy"
        3 -> "Overcast"
        45, 48 -> "Foggy"
        51, 53, 55, 56, 57 -> "Drizzle"
        61, 63, 65, 66, 67 -> "Rain"
        71, 73, 75, 77 -> "Snow"
        80, 81, 82 -> "Rain showers"
        95, 96, 99 -> "Thunderstorm"
        else -> "Fair"
    }
}

class CalendarProvider(private val context: Context) {
    fun hasPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALENDAR) ==
            PackageManager.PERMISSION_GRANTED

    fun nextEvents(limit: Int = 3): List<CalendarEventSummary> {
        if (!hasPermission()) return emptyList()
        val now = System.currentTimeMillis()
        val end = now + 48L * 60 * 60 * 1000
        val out = mutableListOf<CalendarEventSummary>()

        runCatching {
            val uri = CalendarContract.Events.CONTENT_URI
            val projection = arrayOf(
                CalendarContract.Events.TITLE,
                CalendarContract.Events.DTSTART
            )
            val selection = "${CalendarContract.Events.DTSTART} >= ? AND ${CalendarContract.Events.DTSTART} <= ?"
            val args = arrayOf(now.toString(), end.toString())
            val sort = "${CalendarContract.Events.DTSTART} ASC"

            context.contentResolver.query(uri, projection, selection, args, sort)?.use { c ->
                val fmt = SimpleDateFormat("EEE, h:mm a", Locale.getDefault())
                while (c.moveToNext() && out.size < limit) {
                    val title = c.getString(0)?.trim().orEmpty().ifBlank { "Untitled event" }
                    val start = c.getLong(1)
                    out.add(CalendarEventSummary(title, start, fmt.format(Date(start))))
                }
            }
        }
        return out
    }
}
