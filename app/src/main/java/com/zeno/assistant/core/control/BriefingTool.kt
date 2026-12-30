package com.zeno.assistant.core.control

import com.zeno.assistant.BuildConfig
import com.zeno.assistant.core.common.ToolRiskLevel
import com.zeno.assistant.core.dashboard.CalendarProvider
import com.zeno.assistant.core.dashboard.WeatherProvider
import com.zeno.assistant.core.database.ZenoDatabase
import com.zeno.assistant.core.datastore.ZenoPreferences
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

fun buildPhase6Tools(
    inspector: DeviceInspector,
    weatherProvider: WeatherProvider,
    calendarProvider: CalendarProvider,
    preferences: ZenoPreferences,
    database: ZenoDatabase
): List<ZenoTool> = listOf(
    WeatherTool(weatherProvider, preferences),
    BriefingTool(inspector, weatherProvider, calendarProvider, preferences, database)
)

class WeatherTool(
    private val weatherProvider: WeatherProvider,
    private val preferences: ZenoPreferences
) : ZenoTool {
    override val name = "weather.current"
    override val description = "Get live current weather for a city (uses Open-Meteo, no API key needed)."
    override val riskLevel = ToolRiskLevel.LOW
    override val params = listOf(
        ToolParamSpec("city", "STRING", "Optional city name; defaults to Settings city")
    )

    override suspend fun execute(args: Map<String, String>): ToolExecutionResult {
        val city = args["city"]?.trim().orEmpty().ifBlank {
            preferences.getSnapshot().defaultCity
        }
        return weatherProvider.fetch(city).fold(
            onSuccess = { w ->
                val msg = "${w.city}: ${w.temperatureC}°C, ${w.condition}, wind ${w.windKmh} km/h."
                ToolExecutionResult.Executed(msg)
            },
            onFailure = { ex ->
                ToolExecutionResult.Failed("Couldn't fetch weather: ${ex.message ?: "offline"}")
            }
        )
    }
}

class BriefingTool(
    private val inspector: DeviceInspector,
    private val weatherProvider: WeatherProvider,
    private val calendarProvider: CalendarProvider,
    private val preferences: ZenoPreferences,
    private val database: ZenoDatabase
) : ZenoTool {
    override val name = "briefing.now"
    override val description = "Deliver a concise JARVIS-style briefing covering time, battery, weather, calendar, notifications, and pinned memories."
    override val riskLevel = ToolRiskLevel.LOW
    override val params: List<ToolParamSpec> = emptyList()

    override suspend fun execute(args: Map<String, String>): ToolExecutionResult {
        val settings = preferences.getSnapshot()
        val snap = inspector.snapshot()
        val now = Date()
        val timeStr = SimpleDateFormat("h:mm a", Locale.getDefault()).format(now)
        val dateStr = SimpleDateFormat("EEEE, d MMMM", Locale.getDefault()).format(now)
        val hour = SimpleDateFormat("H", Locale.getDefault()).format(now).toIntOrNull() ?: 9
        val salutation = when (hour) {
            in 4..11 -> "Good morning."
            in 12..16 -> "Good afternoon."
            else -> "Good evening."
        }

        val lines = mutableListOf(
            "$salutation It's $timeStr on $dateStr.",
            "Battery is at ${snap.batteryPercent}% (${if (snap.isCharging) "charging" else "on battery"}), ${snap.networkLabel}."
        )

        if (snap.isOnline) {
            weatherProvider.fetch(settings.defaultCity).getOrNull()?.let { w ->
                lines.add("Weather in ${w.city}: ${w.temperatureC}°C and ${w.condition.lowercase()}.")
            }
        }

        val events = calendarProvider.nextEvents(limit = 2)
        if (events.isNotEmpty()) {
            lines.add("Next up: ${events.first().title} (${events.first().displayTime}).")
        }

        if (BuildConfig.ADVANCED_SERVICES_ENABLED) {
            val count = ZenoNotificationListener.notifications.value.size
            if (count > 0) lines.add("You have $count unread notification${if (count == 1) "" else "s"}.")
        }

        val pinned = database.memories.value.filter { it.pinned }.take(2)
        if (pinned.isNotEmpty()) {
            lines.add("Focus: ${pinned.joinToString("; ") { it.content }}")
        }

        val full = lines.joinToString(" ")
        return ToolExecutionResult.Executed(message = lines.joinToString("\n"), spokenMessage = full)
    }
}
