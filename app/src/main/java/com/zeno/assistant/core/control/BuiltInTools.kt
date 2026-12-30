package com.zeno.assistant.core.control

import android.Manifest
import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.BatteryManager
import android.os.Environment
import android.os.StatFs
import android.provider.AlarmClock
import android.provider.ContactsContract
import android.provider.Settings
import androidx.core.content.ContextCompat
import com.zeno.assistant.core.common.DeviceSnapshot
import com.zeno.assistant.core.common.MemoryCategory
import com.zeno.assistant.core.common.MemoryItem
import com.zeno.assistant.core.common.ToolRiskLevel
import com.zeno.assistant.core.database.ZenoDatabase
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

class DeviceInspector(private val context: Context) {
    @Volatile
    var torchState: Boolean = false

    fun isOnline(): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        val net = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(net) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    fun getNetworkLabel(): String {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return "Offline"
        val net = cm.activeNetwork ?: return "Offline"
        val caps = cm.getNetworkCapabilities(net) ?: return "Offline"
        return when {
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Mobile Data"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
            else -> "Online"
        }
    }

    fun snapshot(): DeviceSnapshot {
        val batteryIntent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val batteryPct = if (level >= 0 && scale > 0) ((level * 100f) / scale).roundToInt() else 0
        val status = batteryIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL

        val audio = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        val maxVol = audio?.getStreamMaxVolume(AudioManager.STREAM_MUSIC)?.coerceAtLeast(1) ?: 15
        val curVol = audio?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: 0
        val volPct = ((curVol * 100f) / maxVol).roundToInt()

        val rawBrightness = runCatching {
            Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS)
        }.getOrDefault(128)
        val brightPct = ((rawBrightness * 100f) / 255f).roundToInt().coerceIn(0, 100)

        val stat = runCatching { StatFs(Environment.getDataDirectory().path) }.getOrNull()
        val freeGb = if (stat != null) stat.availableBytes / (1024.0 * 1024.0 * 1024.0) else 0.0
        val totalGb = if (stat != null) stat.totalBytes / (1024.0 * 1024.0 * 1024.0) else 0.0

        return DeviceSnapshot(
            batteryPercent = batteryPct,
            isCharging = charging,
            networkLabel = getNetworkLabel(),
            isOnline = isOnline(),
            mediaVolumePercent = volPct,
            brightnessPercent = brightPct,
            freeStorageGb = (freeGb * 10).roundToInt() / 10.0,
            totalStorageGb = (totalGb * 10).roundToInt() / 10.0,
            torchOn = torchState
        )
    }

    fun getAvailableRamMb(): Long {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return 0
        val info = ActivityManager.MemoryInfo()
        am.getMemoryInfo(info)
        return info.availMem / (1024 * 1024)
    }
}

fun buildBuiltInTools(
    context: Context,
    inspector: DeviceInspector,
    database: ZenoDatabase
): List<ZenoTool> = listOf(
    OpenAppTool(context),
    TorchTool(context, inspector),
    VolumeTool(context),
    BrightnessTool(context),
    AlarmTool(context),
    TimerTool(context),
    CallTool(context, database),
    SmsDraftTool(context, database),
    NavigateTool(context),
    DeviceStatusTool(inspector),
    TimeDateTool(),
    RememberFactTool(database),
    RecallMemoryTool(database)
)

class OpenAppTool(private val context: Context) : ZenoTool {
    override val name = "app.open"
    override val description = "Open an installed Android app by name (e.g., YouTube, WhatsApp, Camera, Spotify, Settings)."
    override val riskLevel = ToolRiskLevel.LOW
    override val params = listOf(
        ToolParamSpec("app_name", "STRING", "Human-readable name of the app to open", required = true)
    )

    override suspend fun execute(args: Map<String, String>): ToolExecutionResult {
        val query = args["app_name"]?.trim().orEmpty()
        if (query.isEmpty()) return ToolExecutionResult.Failed("Please tell me which app to open.")

        if (query.equals("settings", ignoreCase = true)) {
            val intent = Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            return ToolExecutionResult.Executed("Opened Settings.")
        }

        val pm = context.packageManager
        val mainIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val apps = pm.queryIntentActivities(mainIntent, PackageManager.MATCH_ALL)
        val q = query.lowercase()

        val bestMatch = apps.mapNotNull { info ->
            val label = info.loadLabel(pm).toString()
            val lower = label.lowercase()
            val score = when {
                lower == q -> 100
                lower.startsWith(q) -> 85
                lower.contains(q) -> 70
                info.activityInfo.packageName.lowercase().contains(q) -> 55
                else -> 0
            }
            if (score > 0) Triple(info, label, score) else null
        }.maxByOrNull { it.third }

        if (bestMatch == null) {
            return ToolExecutionResult.Failed("I couldn't find an installed app matching \"$query\".")
        }

        val launch = pm.getLaunchIntentForPackage(bestMatch.first.activityInfo.packageName)
            ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            ?: return ToolExecutionResult.Failed("Found ${bestMatch.second}, but it has no launch screen.")

        context.startActivity(launch)
        return ToolExecutionResult.Executed("Opening ${bestMatch.second}.")
    }
}

class TorchTool(
    private val context: Context,
    private val inspector: DeviceInspector
) : ZenoTool {
    override val name = "device.torch"
    override val description = "Turn the phone flashlight/torch on, off, or toggle it."
    override val riskLevel = ToolRiskLevel.LOW
    override val params = listOf(
        ToolParamSpec("state", "STRING", "Desired state: on, off, or toggle", required = true)
    )

    override suspend fun execute(args: Map<String, String>): ToolExecutionResult {
        val desired = args["state"]?.lowercase()?.trim() ?: "toggle"
        val camMgr = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
            ?: return ToolExecutionResult.Failed("Camera service unavailable.")

        val flashCameraId = runCatching {
            camMgr.cameraIdList.firstOrNull { id ->
                camMgr.getCameraCharacteristics(id)
                    .get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            }
        }.getOrNull() ?: return ToolExecutionResult.Failed("No flashlight hardware found.")

        val target = when (desired) {
            "on", "true", "enable" -> true
            "off", "false", "disable" -> false
            else -> !inspector.torchState
        }

        return runCatching {
            camMgr.setTorchMode(flashCameraId, target)
            inspector.torchState = target
            ToolExecutionResult.Executed(if (target) "Flashlight turned on." else "Flashlight turned off.")
        }.getOrElse {
            ToolExecutionResult.Failed("Couldn't toggle flashlight: ${it.message}")
        }
    }
}

class VolumeTool(private val context: Context) : ZenoTool {
    override val name = "device.volume"
    override val description = "Set media volume percentage (0-100), mute, or step volume up/down."
    override val riskLevel = ToolRiskLevel.LOW
    override val params = listOf(
        ToolParamSpec("percent", "INTEGER", "Target volume percentage from 0 to 100"),
        ToolParamSpec("direction", "STRING", "Optional relative change: up, down, or mute")
    )

    override suspend fun execute(args: Map<String, String>): ToolExecutionResult {
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            ?: return ToolExecutionResult.Failed("Audio service unavailable.")
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)

        val percent = args["percent"]?.toIntOrNull()
        val direction = args["direction"]?.lowercase()?.trim()

        return when {
            direction == "mute" -> {
                audio.setStreamVolume(AudioManager.STREAM_MUSIC, 0, AudioManager.FLAG_SHOW_UI)
                ToolExecutionResult.Executed("Media volume muted.")
            }
            direction == "up" -> {
                audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI)
                val pct = ((audio.getStreamVolume(AudioManager.STREAM_MUSIC) * 100f) / max).roundToInt()
                ToolExecutionResult.Executed("Increased media volume to $pct%.")
            }
            direction == "down" -> {
                audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI)
                val pct = ((audio.getStreamVolume(AudioManager.STREAM_MUSIC) * 100f) / max).roundToInt()
                ToolExecutionResult.Executed("Lowered media volume to $pct%.")
            }
            percent != null -> {
                val clamped = percent.coerceIn(0, 100)
                val targetIndex = ((clamped / 100f) * max).roundToInt()
                audio.setStreamVolume(AudioManager.STREAM_MUSIC, targetIndex, AudioManager.FLAG_SHOW_UI)
                ToolExecutionResult.Executed("Media volume set to $clamped%.")
            }
            else -> ToolExecutionResult.Failed("Specify a volume percentage or up/down/mute.")
        }
    }
}

class BrightnessTool(private val context: Context) : ZenoTool {
    override val name = "device.brightness"
    override val description = "Adjust screen brightness percentage (5-100) or step up/down."
    override val riskLevel = ToolRiskLevel.MEDIUM
    override val params = listOf(
        ToolParamSpec("percent", "INTEGER", "Target brightness percentage (5-100)"),
        ToolParamSpec("direction", "STRING", "Optional: up or down")
    )

    override suspend fun execute(args: Map<String, String>): ToolExecutionResult {
        if (!Settings.System.canWrite(context)) {
            return ToolExecutionResult.NeedsPermission(
                "Grant 'Modify system settings' in Settings → Permissions to adjust brightness.",
                "WRITE_SETTINGS"
            )
        }
        val current = runCatching {
            Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS)
        }.getOrDefault(128)

        val percent = args["percent"]?.toIntOrNull()
        val direction = args["direction"]?.lowercase()?.trim()

        val targetRaw = when {
            percent != null -> ((percent.coerceIn(5, 100) / 100f) * 255f).roundToInt()
            direction == "up" -> (current + 50).coerceAtMost(255)
            direction == "down" -> (current - 50).coerceAtLeast(13)
            else -> return ToolExecutionResult.Failed("Specify brightness percent or up/down.")
        }

        Settings.System.putInt(
            context.contentResolver,
            Settings.System.SCREEN_BRIGHTNESS_MODE,
            Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
        )
        Settings.System.putInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, targetRaw)
        val outPct = ((targetRaw * 100f) / 255f).roundToInt()
        return ToolExecutionResult.Executed("Screen brightness set to $outPct%.")
    }
}

class AlarmTool(private val context: Context) : ZenoTool {
    override val name = "clock.alarm"
    override val description = "Set an alarm on the phone using 24-hour hour and minute."
    override val riskLevel = ToolRiskLevel.MEDIUM
    override val params = listOf(
        ToolParamSpec("hour", "INTEGER", "Hour in 24-hour format (0-23)", required = true),
        ToolParamSpec("minute", "INTEGER", "Minute (0-59)", required = true),
        ToolParamSpec("label", "STRING", "Optional alarm label")
    )

    override suspend fun execute(args: Map<String, String>): ToolExecutionResult {
        val hour = args["hour"]?.toIntOrNull()?.coerceIn(0, 23)
            ?: return ToolExecutionResult.Failed("Please provide a valid alarm hour.")
        val minute = args["minute"]?.toIntOrNull()?.coerceIn(0, 59) ?: 0
        val label = args["label"]?.takeIf { it.isNotBlank() } ?: "ZENO Alarm"

        val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
            putExtra(AlarmClock.EXTRA_HOUR, hour)
            putExtra(AlarmClock.EXTRA_MINUTES, minute)
            putExtra(AlarmClock.EXTRA_MESSAGE, label)
            putExtra(AlarmClock.EXTRA_SKIP_UI, true)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(intent)
            val timeStr = String.format(Locale.getDefault(), "%02d:%02d", hour, minute)
            ToolExecutionResult.Executed("Alarm set for $timeStr ($label).")
        }.getOrElse {
            ToolExecutionResult.Failed("Couldn't set alarm: ${it.message}")
        }
    }
}

class TimerTool(private val context: Context) : ZenoTool {
    override val name = "clock.timer"
    override val description = "Start a countdown timer in seconds."
    override val riskLevel = ToolRiskLevel.MEDIUM
    override val params = listOf(
        ToolParamSpec("seconds", "INTEGER", "Duration in seconds", required = true),
        ToolParamSpec("label", "STRING", "Optional timer label")
    )

    override suspend fun execute(args: Map<String, String>): ToolExecutionResult {
        val seconds = args["seconds"]?.toIntOrNull()?.coerceAtLeast(1)
            ?: return ToolExecutionResult.Failed("Please provide a valid timer duration.")
        val label = args["label"]?.takeIf { it.isNotBlank() } ?: "ZENO Timer"

        val intent = Intent(AlarmClock.ACTION_SET_TIMER).apply {
            putExtra(AlarmClock.EXTRA_LENGTH, seconds)
            putExtra(AlarmClock.EXTRA_MESSAGE, label)
            putExtra(AlarmClock.EXTRA_SKIP_UI, true)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(intent)
            val pretty = if (seconds >= 60) "${seconds / 60}m ${seconds % 60}s".replace(" 0s", "") else "${seconds}s"
            ToolExecutionResult.Executed("Started a $pretty timer.")
        }.getOrElse {
            ToolExecutionResult.Failed("Couldn't start timer: ${it.message}")
        }
    }
}

class CallTool(
    private val context: Context,
    private val database: ZenoDatabase
) : ZenoTool {
    override val name = "phone.call"
    override val description = "Call a contact name, memory alias (e.g., Amma), or phone number. Always requires confirmation."
    override val riskLevel = ToolRiskLevel.HIGH
    override val params = listOf(
        ToolParamSpec("target", "STRING", "Contact name, alias, or phone number", required = true)
    )

    override suspend fun preview(args: Map<String, String>): ToolConfirmationPreview {
        val target = args["target"]?.trim().orEmpty()
        val resolved = resolvePhoneNumber(context, database, target)
        val display = resolved?.let { "${it.first} (${it.second})" } ?: target
        return ToolConfirmationPreview(
            title = "Call $display?",
            description = if (resolved != null) {
                "ZENO will place a phone call to ${resolved.first} at ${resolved.second}."
            } else {
                "No exact contact match found yet; ZENO will open the dialer for \"$target\"."
            },
            spokenPrompt = "Confirm calling ${resolved?.first ?: target}."
        )
    }

    override suspend fun execute(args: Map<String, String>): ToolExecutionResult {
        val target = args["target"]?.trim().orEmpty()
        if (target.isEmpty()) return ToolExecutionResult.Failed("No contact or number specified.")

        val resolved = resolvePhoneNumber(context, database, target)
        val number = resolved?.second ?: target.filter { it.isDigit() || it == '+' }
        if (number.isEmpty()) {
            return ToolExecutionResult.NeedsPermission(
                "Couldn't find a phone number for \"$target\". Grant Contacts permission or provide a number.",
                Manifest.permission.READ_CONTACTS
            )
        }

        val hasCallPerm = ContextCompat.checkSelfPermission(context, Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED
        val action = if (hasCallPerm) Intent.ACTION_CALL else Intent.ACTION_DIAL
        val intent = Intent(action, Uri.parse("tel:$number")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
        val nameLabel = resolved?.first ?: number
        return ToolExecutionResult.Executed(
            if (hasCallPerm) "Calling $nameLabel." else "Opening dialer for $nameLabel."
        )
    }
}

class SmsDraftTool(
    private val context: Context,
    private val database: ZenoDatabase
) : ZenoTool {
    override val name = "phone.sms_draft"
    override val description = "Open SMS composer prefilled with recipient and message body. Requires confirmation."
    override val riskLevel = ToolRiskLevel.HIGH
    override val params = listOf(
        ToolParamSpec("target", "STRING", "Contact name or phone number", required = true),
        ToolParamSpec("message", "STRING", "Message text to draft", required = true)
    )

    override suspend fun preview(args: Map<String, String>): ToolConfirmationPreview {
        val target = args["target"]?.trim().orEmpty()
        val message = args["message"]?.trim().orEmpty()
        return ToolConfirmationPreview(
            title = "Draft SMS to $target?",
            description = "Message: \"$message\"",
            spokenPrompt = "Confirm drafting a message to $target."
        )
    }

    override suspend fun execute(args: Map<String, String>): ToolExecutionResult {
        val target = args["target"]?.trim().orEmpty()
        val message = args["message"]?.trim().orEmpty()
        val resolved = resolvePhoneNumber(context, database, target)
        val number = resolved?.second ?: target.filter { it.isDigit() || it == '+' }

        val uri = Uri.parse("smsto:${Uri.encode(number)}")
        val intent = Intent(Intent.ACTION_SENDTO, uri).apply {
            putExtra("sms_body", message)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(intent)
            ToolExecutionResult.Executed("Opened SMS draft for ${resolved?.first ?: target}.")
        }.getOrElse {
            ToolExecutionResult.Failed("No messaging app available to open SMS draft.")
        }
    }
}

class NavigateTool(private val context: Context) : ZenoTool {
    override val name = "maps.navigate"
    override val description = "Start turn-by-turn navigation to a destination using Google Maps."
    override val riskLevel = ToolRiskLevel.LOW
    override val params = listOf(
        ToolParamSpec("destination", "STRING", "Place name or address", required = true)
    )

    override suspend fun execute(args: Map<String, String>): ToolExecutionResult {
        val dest = args["destination"]?.trim().orEmpty()
        if (dest.isEmpty()) return ToolExecutionResult.Failed("Please provide a destination.")

        val uri = Uri.parse("google.navigation:q=${Uri.encode(dest)}")
        val intent = Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val fallback = Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=${Uri.encode(dest)}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

        return runCatching {
            context.startActivity(intent)
            ToolExecutionResult.Executed("Starting navigation to $dest.")
        }.recoverCatching {
            context.startActivity(fallback)
            ToolExecutionResult.Executed("Opening map for $dest.")
        }.getOrElse {
            ToolExecutionResult.Failed("No maps application found on this device.")
        }
    }
}

class DeviceStatusTool(private val inspector: DeviceInspector) : ZenoTool {
    override val name = "device.status"
    override val description = "Read battery percentage, charging state, network status, volume, brightness, and free storage."
    override val riskLevel = ToolRiskLevel.LOW
    override val params: List<ToolParamSpec> = emptyList()

    override suspend fun execute(args: Map<String, String>): ToolExecutionResult {
        val s = inspector.snapshot()
        val charge = if (s.isCharging) "charging" else "on battery"
        val msg = "Battery ${s.batteryPercent}% ($charge), ${s.networkLabel}, volume ${s.mediaVolumePercent}%, brightness ${s.brightnessPercent}%, ${s.freeStorageGb} GB storage free."
        return ToolExecutionResult.Executed(msg)
    }
}

class TimeDateTool : ZenoTool {
    override val name = "device.time"
    override val description = "Tell the current local time and date."
    override val riskLevel = ToolRiskLevel.LOW
    override val params: List<ToolParamSpec> = emptyList()

    override suspend fun execute(args: Map<String, String>): ToolExecutionResult {
        val now = Date()
        val time = SimpleDateFormat("h:mm a", Locale.getDefault()).format(now)
        val date = SimpleDateFormat("EEEE, d MMMM yyyy", Locale.getDefault()).format(now)
        return ToolExecutionResult.Executed("It's $time on $date.")
    }
}

class RememberFactTool(private val database: ZenoDatabase) : ZenoTool {
    override val name = "memory.remember"
    override val description = "Save a durable user preference, contact alias, project detail, or important date into long-term memory."
    override val riskLevel = ToolRiskLevel.MEDIUM
    override val params = listOf(
        ToolParamSpec("key", "STRING", "Short title for the memory", required = true),
        ToolParamSpec("content", "STRING", "Details to remember", required = true),
        ToolParamSpec("category", "STRING", "PREFERENCE, PERSON, PROJECT, FACT, DATE, or ROUTINE")
    )

    override suspend fun execute(args: Map<String, String>): ToolExecutionResult {
        val content = args["content"]?.trim().orEmpty()
        if (content.isEmpty()) return ToolExecutionResult.Failed("Nothing provided to remember.")
        val key = args["key"]?.trim().orEmpty().ifBlank { content.take(28) }
        val category = runCatching {
            MemoryCategory.valueOf(args["category"]?.uppercase()?.trim().orEmpty())
        }.getOrDefault(MemoryCategory.FACT)

        database.upsertMemory(
            MemoryItem(
                category = category,
                key = key,
                content = content
            )
        )
        return ToolExecutionResult.Executed("Remembered: $content")
    }
}

class RecallMemoryTool(private val database: ZenoDatabase) : ZenoTool {
    override val name = "memory.recall"
    override val description = "Search ZENO's long-term memory for stored facts, aliases, or preferences."
    override val riskLevel = ToolRiskLevel.LOW
    override val params = listOf(
        ToolParamSpec("query", "STRING", "Keyword to search in memory", required = true)
    )

    override suspend fun execute(args: Map<String, String>): ToolExecutionResult {
        val query = args["query"]?.trim().orEmpty()
        val matches = database.searchMemories(query, limit = 5)
        if (matches.isEmpty()) {
            return ToolExecutionResult.Executed("I don't have any saved memory matching \"$query\".")
        }
        val joined = matches.joinToString("\n") { "• ${it.key}: ${it.content}" }
        return ToolExecutionResult.Executed(
            message = "From memory:\n$joined",
            spokenMessage = "I remember: ${matches.first().content}"
        )
    }
}

private suspend fun resolvePhoneNumber(
    context: Context,
    database: ZenoDatabase,
    rawTarget: String
): Pair<String, String>? {
    if (rawTarget.any { it.isDigit() } && rawTarget.count { it.isDigit() } >= 5) {
        return rawTarget to rawTarget.filter { it.isDigit() || it == '+' }
    }

    // Check memory aliases first (e.g. "Amma" -> "9876543210" or actual contact name)
    val aliasMem = database.searchMemories(rawTarget, limit = 3)
        .firstOrNull { it.category == MemoryCategory.PERSON }
    val searchTerm = if (aliasMem != null) {
        val digits = aliasMem.content.filter { it.isDigit() || it == '+' }
        if (digits.length >= 7) return aliasMem.key to digits
        aliasMem.content
    } else {
        rawTarget
    }

    val hasPerm = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED
    if (!hasPerm) return null

    val projection = arrayOf(
        ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
        ContactsContract.CommonDataKinds.Phone.NUMBER
    )
    val selection = "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} LIKE ?"
    val selArgs = arrayOf("%$searchTerm%")

    return runCatching {
        context.contentResolver.query(
            ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            projection,
            selection,
            selArgs,
            null
        )?.use { cursor ->
            if (cursor.moveToFirst()) {
                cursor.getString(0) to cursor.getString(1)
            } else {
                null
            }
        }
    }.getOrNull()
}
