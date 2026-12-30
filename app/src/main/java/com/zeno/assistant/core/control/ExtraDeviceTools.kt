package com.zeno.assistant.core.control

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.provider.CalendarContract
import android.provider.Settings
import android.view.KeyEvent
import com.zeno.assistant.core.common.ToolRiskLevel
import com.zeno.assistant.core.dashboard.NewsProvider
import java.util.Calendar

fun buildExtraDeviceTools(
    context: Context,
    newsProvider: NewsProvider
): List<ZenoTool> = listOf(
    MediaControlTool(context),
    CalendarAddEventTool(context),
    SettingsPanelTool(context),
    WebSearchTool(context),
    TopNewsTool(newsProvider)
)

class MediaControlTool(private val context: Context) : ZenoTool {
    override val name = "media.control"
    override val description = "Control media playback: play, pause, toggle, next, or previous track."
    override val riskLevel = ToolRiskLevel.LOW
    override val params = listOf(
        ToolParamSpec("action", "STRING", "One of: play, pause, toggle, next, previous", required = true)
    )

    override suspend fun execute(args: Map<String, String>): ToolExecutionResult {
        val action = args["action"]?.lowercase()?.trim().orEmpty()
        val keyCode = when (action) {
            "play" -> KeyEvent.KEYCODE_MEDIA_PLAY
            "pause", "stop" -> KeyEvent.KEYCODE_MEDIA_PAUSE
            "toggle", "play_pause" -> KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
            "next", "skip" -> KeyEvent.KEYCODE_MEDIA_NEXT
            "previous", "prev", "back" -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
            else -> return ToolExecutionResult.Failed("Unsupported media command: $action")
        }
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            ?: return ToolExecutionResult.Failed("Audio service unavailable.")
        val now = SystemClock.uptimeMillis()
        audio.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0))
        audio.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, keyCode, 0))
        val spoken = when (action) {
            "play" -> "Resumed playback."
            "pause", "stop" -> "Playback paused."
            "next", "skip" -> "Skipped to next track."
            "previous", "prev", "back" -> "Previous track."
            else -> "Toggled media playback."
        }
        return ToolExecutionResult.Executed(spoken)
    }
}

class CalendarAddEventTool(private val context: Context) : ZenoTool {
    override val name = "calendar.add_event"
    override val description = "Create a calendar reminder or event (opens pre-filled calendar composer)."
    override val riskLevel = ToolRiskLevel.MEDIUM
    override val params = listOf(
        ToolParamSpec("title", "STRING", "Event or reminder title", required = true),
        ToolParamSpec("hour", "INTEGER", "Optional 24-hour start hour (0-23)"),
        ToolParamSpec("minute", "INTEGER", "Optional start minute (0-59)"),
        ToolParamSpec("notes", "STRING", "Optional description")
    )

    override suspend fun execute(args: Map<String, String>): ToolExecutionResult {
        val title = args["title"]?.trim().orEmpty()
        if (title.isEmpty()) return ToolExecutionResult.Failed("Please provide an event title.")

        val cal = Calendar.getInstance()
        val hour = args["hour"]?.toIntOrNull()
        val minute = args["minute"]?.toIntOrNull() ?: 0
        if (hour != null) {
            cal.set(Calendar.HOUR_OF_DAY, hour.coerceIn(0, 23))
            cal.set(Calendar.MINUTE, minute.coerceIn(0, 59))
            if (cal.timeInMillis < System.currentTimeMillis()) cal.add(Calendar.DAY_OF_YEAR, 1)
        } else {
            cal.add(Calendar.HOUR_OF_DAY, 1)
        }
        val start = cal.timeInMillis
        val end = start + 60 * 60 * 1000L

        val intent = Intent(Intent.ACTION_INSERT).apply {
            data = CalendarContract.Events.CONTENT_URI
            putExtra(CalendarContract.Events.TITLE, title)
            putExtra(CalendarContract.Events.DESCRIPTION, args["notes"].orEmpty())
            putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, start)
            putExtra(CalendarContract.EXTRA_EVENT_END_TIME, end)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(intent)
            ToolExecutionResult.Executed("Opened calendar event for \"$title\".")
        }.getOrElse {
            ToolExecutionResult.Failed("No calendar app found to save \"$title\".")
        }
    }
}

class SettingsPanelTool(private val context: Context) : ZenoTool {
    override val name = "device.panel"
    override val description = "Open a quick Android connectivity or hardware settings panel (wifi, internet, bluetooth, volume, display, battery)."
    override val riskLevel = ToolRiskLevel.LOW
    override val params = listOf(
        ToolParamSpec("panel", "STRING", "One of: wifi, internet, bluetooth, volume, display, battery", required = true)
    )

    override suspend fun execute(args: Map<String, String>): ToolExecutionResult {
        val target = args["panel"]?.lowercase()?.trim().orEmpty()
        val action = when (target) {
            "wifi" -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) Settings.Panel.ACTION_WIFI else Settings.ACTION_WIFI_SETTINGS
            "internet", "data", "network" -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) Settings.Panel.ACTION_INTERNET_CONNECTIVITY else Settings.ACTION_WIRELESS_SETTINGS
            "bluetooth", "bt" -> Settings.ACTION_BLUETOOTH_SETTINGS
            "volume", "sound" -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) Settings.Panel.ACTION_VOLUME else Settings.ACTION_SOUND_SETTINGS
            "display", "brightness" -> Settings.ACTION_DISPLAY_SETTINGS
            "battery" -> Intent.ACTION_POWER_USAGE_SUMMARY
            else -> Settings.ACTION_SETTINGS
        }
        val intent = Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching {
            context.startActivity(intent)
            ToolExecutionResult.Executed("Opened $target panel.")
        }.getOrElse {
            ToolExecutionResult.Failed("Couldn't open $target settings.")
        }
    }
}

class WebSearchTool(private val context: Context) : ZenoTool {
    override val name = "web.search"
    override val description = "Search the web in the user's browser for live information."
    override val riskLevel = ToolRiskLevel.LOW
    override val params = listOf(
        ToolParamSpec("query", "STRING", "Search query", required = true)
    )

    override suspend fun execute(args: Map<String, String>): ToolExecutionResult {
        val q = args["query"]?.trim().orEmpty()
        if (q.isEmpty()) return ToolExecutionResult.Failed("Please provide a search query.")
        val url = "https://www.google.com/search?q=${Uri.encode(q)}"
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching {
            context.startActivity(intent)
            ToolExecutionResult.Executed("Searching the web for \"$q\".")
        }.getOrElse {
            ToolExecutionResult.Failed("No browser available to search.")
        }
    }
}

class TopNewsTool(private val newsProvider: NewsProvider) : ZenoTool {
    override val name = "news.headlines"
    override val description = "Read the latest top news headlines."
    override val riskLevel = ToolRiskLevel.LOW
    override val params: List<ToolParamSpec> = emptyList()

    override suspend fun execute(args: Map<String, String>): ToolExecutionResult {
        return newsProvider.fetchHeadlines(limit = 5).fold(
            onSuccess = { list ->
                if (list.isEmpty()) return@fold ToolExecutionResult.Executed("No headlines available right now.")
                val text = list.joinToString("\n") { "• ${it.title}" }
                val spoken = "Top headlines. " + list.take(3).joinToString(". ") { it.title }
                ToolExecutionResult.Executed(message = "Top Headlines:\n$text", spokenMessage = spoken)
            },
            onFailure = { ex ->
                ToolExecutionResult.Failed("Couldn't load news: ${ex.message ?: "offline"}")
            }
        )
    }
}
