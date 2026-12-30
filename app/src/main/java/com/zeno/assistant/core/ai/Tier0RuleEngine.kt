package com.zeno.assistant.core.ai

import com.zeno.assistant.core.common.AiTier
import com.zeno.assistant.core.common.ToolCallRequest

/**
 * Fast (<50ms) deterministic offline parser supporting English & common Manglish commands.
 */
class Tier0RuleEngine {

    fun match(rawInput: String): AiDecision? {
        val text = rawInput.trim()
        if (text.isEmpty()) return null
        val lower = text.lowercase()

        // Torch / Flashlight (English + Manglish)
        if (Regex("\\b(torch|flashlight|flash|light)\\b").containsMatchIn(lower)) {
            if (Regex("\\b(on|enable|turn on|on aakku|onakku|kathi)\\b").containsMatchIn(lower)) {
                return ruleTool("device.torch", mapOf("state" to "on"))
            }
            if (Regex("\\b(off|disable|turn off|off aakku|offakku|nirthu)\\b").containsMatchIn(lower)) {
                return ruleTool("device.torch", mapOf("state" to "off"))
            }
            if (Regex("\\btoggle\\b").containsMatchIn(lower)) {
                return ruleTool("device.torch", mapOf("state" to "toggle"))
            }
        }

        // Open app: "open youtube" or "youtube thurakku" / "youtube open cheyyu"
        Regex("^(?:open|launch|start)\\s+(.+)$", RegexOption.IGNORE_CASE).find(text)?.let {
            val app = it.groupValues[1].trim().removeSuffix("please").trim()
            if (app.isNotEmpty() && !app.startsWith("the door")) {
                return ruleTool("app.open", mapOf("app_name" to app))
            }
        }
        Regex("^(.+?)\\s+(?:thurakku|open cheyyu|open aakku)$", RegexOption.IGNORE_CASE).find(text)?.let {
            val app = it.groupValues[1].trim()
            if (app.isNotEmpty()) return ruleTool("app.open", mapOf("app_name" to app))
        }

        // Volume controls (English + Manglish)
        if (Regex("\\b(volume|sound|audio)\\b").containsMatchIn(lower)) {
            Regex("(\\d{1,3})").find(lower)?.let {
                return ruleTool("device.volume", mapOf("percent" to it.groupValues[1]))
            }
            if (Regex("\\b(mute|silent|zero)\\b").containsMatchIn(lower)) {
                return ruleTool("device.volume", mapOf("direction" to "mute"))
            }
            if (Regex("\\b(up|increase|higher|max|kootu|koodu)\\b").containsMatchIn(lower)) {
                return ruleTool("device.volume", mapOf("direction" to "up"))
            }
            if (Regex("\\b(down|decrease|lower|quiet|kurakku)\\b").containsMatchIn(lower)) {
                return ruleTool("device.volume", mapOf("direction" to "down"))
            }
        }

        // Brightness controls (English + Manglish)
        if (lower.contains("brightness")) {
            Regex("(\\d{1,3})").find(lower)?.let {
                return ruleTool("device.brightness", mapOf("percent" to it.groupValues[1]))
            }
            if (Regex("\\b(up|increase|higher|max|kootu)\\b").containsMatchIn(lower)) {
                return ruleTool("device.brightness", mapOf("direction" to "up"))
            }
            if (Regex("\\b(down|decrease|lower|dim|kurakku)\\b").containsMatchIn(lower)) {
                return ruleTool("device.brightness", mapOf("direction" to "down"))
            }
        }

        // Alarm: "set alarm for 6:30 am" / "alarm 7 pm" / "alarm vekku 6:30"
        if (lower.contains("alarm")) {
            Regex("(\\d{1,2})(?::(\\d{2}))?\\s*(am|pm)?", RegexOption.IGNORE_CASE).find(lower)?.let { m ->
                var hour = m.groupValues[1].toIntOrNull() ?: return@let
                val min = m.groupValues[2].toIntOrNull() ?: 0
                val ampm = m.groupValues[3].lowercase()
                if (ampm == "pm" && hour < 12) hour += 12
                if (ampm == "am" && hour == 12) hour = 0
                if (hour in 0..23 && min in 0..59) {
                    return ruleTool(
                        "clock.alarm",
                        mapOf("hour" to hour.toString(), "minute" to min.toString(), "label" to "ZENO Alarm")
                    )
                }
            }
        }

        // Timer: "timer for 5 minutes" / "set a 30 second timer"
        if (lower.contains("timer")) {
            Regex("(\\d+)\\s*(hour|hours|hr|minute|minutes|min|second|seconds|sec)", RegexOption.IGNORE_CASE).find(lower)?.let { m ->
                val value = m.groupValues[1].toIntOrNull() ?: return@let
                val unit = m.groupValues[2].lowercase()
                val seconds = when {
                    unit.startsWith("h") -> value * 3600
                    unit.startsWith("m") -> value * 60
                    else -> value
                }
                return ruleTool("clock.timer", mapOf("seconds" to seconds.toString()))
            }
        }

        // Phone call: "call Amma" / "Amma vilikku"
        Regex("^(?:call|dial|phone)\\s+(.+)$", RegexOption.IGNORE_CASE).find(text)?.let {
            val target = it.groupValues[1].trim()
            if (target.isNotEmpty()) return ruleTool("phone.call", mapOf("target" to target))
        }
        Regex("^(.+?)\\s+(?:vilikku|vilicholu)$", RegexOption.IGNORE_CASE).find(text)?.let {
            val target = it.groupValues[1].trim()
            if (target.isNotEmpty()) return ruleTool("phone.call", mapOf("target" to target))
        }

        // SMS draft: "message Rahul I am on the way"
        Regex("^(?:text|sms|message)\\s+(\\S+)\\s+(.+)$", RegexOption.IGNORE_CASE).find(text)?.let {
            return ruleTool(
                "phone.sms_draft",
                mapOf("target" to it.groupValues[1].trim(), "message" to it.groupValues[2].trim())
            )
        }

        // Navigation: "navigate to Kochi" / "directions to Airport"
        Regex("^(?:navigate to|directions to|take me to|route to)\\s+(.+)$", RegexOption.IGNORE_CASE).find(text)?.let {
            return ruleTool("maps.navigate", mapOf("destination" to it.groupValues[1].trim()))
        }

        // Battery / Device status
        if (Regex("\\b(battery|device status|phone status|storage|connectivity)\\b").containsMatchIn(lower)) {
            return ruleTool("device.status", emptyMap())
        }

        // Time / Date
        if (Regex("\\b(what time|current time|time now|what date|today'?s date|samayam)\\b").containsMatchIn(lower)) {
            return ruleTool("device.time", emptyMap())
        }

        // Remember fact
        Regex("^(?:remember that|remember|note that|save memory)\\s+(.+)$", RegexOption.IGNORE_CASE).find(text)?.let {
            val fact = it.groupValues[1].trim()
            if (fact.isNotEmpty()) {
                return ruleTool(
                    "memory.remember",
                    mapOf("key" to fact.take(28), "content" to fact, "category" to "FACT")
                )
            }
        }

        // Recall memory
        Regex("^(?:what do you remember about|recall|search memory for|do you remember)\\s+(.+?)\\??$", RegexOption.IGNORE_CASE).find(text)?.let {
            val q = it.groupValues[1].trim()
            if (q.isNotEmpty()) return ruleTool("memory.recall", mapOf("query" to q))
        }

        // Phase 3: Notifications (read / reply)
        if (Regex("\\b(read|check|show|summarize|any)\\b.*\\b(notifications|notification|messages|alerts)\\b").containsMatchIn(lower)) {
            val filter = when {
                lower.contains("whatsapp") -> "WhatsApp"
                lower.contains("telegram") -> "Telegram"
                lower.contains("instagram") -> "Instagram"
                lower.contains("gmail") || lower.contains("email") -> "Gmail"
                else -> ""
            }
            val args = if (filter.isNotEmpty()) mapOf("app_filter" to filter) else emptyMap()
            return ruleTool("notifications.read", args)
        }
        Regex("^reply to\\s+([^:,-]+?)\\s*(?:saying|with|:|-)\\s*(.+)$", RegexOption.IGNORE_CASE).find(text)?.let {
            return ruleTool(
                "notifications.reply",
                mapOf("sender" to it.groupValues[1].trim(), "message" to it.groupValues[2].trim())
            )
        }

        // Phase 3: Screen reading & UI automation
        if (Regex("\\b(read (?:this |the )?screen|what(?:'s| is) on (?:my )?screen|summarize screen)\\b").containsMatchIn(lower)) {
            return ruleTool("screen.read", emptyMap())
        }
        Regex("^(?:tap|click|press)\\s+(.+)$", RegexOption.IGNORE_CASE).find(text)?.let {
            val target = it.groupValues[1].trim()
            if (target.isNotEmpty()) return ruleTool("screen.tap_text", mapOf("text" to target))
        }

        // Phase 3: System global actions
        when {
            Regex("\\b(go home|home screen)\\b").containsMatchIn(lower) ->
                return ruleTool("device.global_action", mapOf("action" to "home"))
            Regex("\\b(go back|navigate back)\\b").containsMatchIn(lower) ->
                return ruleTool("device.global_action", mapOf("action" to "back"))
            Regex("\\b(recent apps|recents|overview)\\b").containsMatchIn(lower) ->
                return ruleTool("device.global_action", mapOf("action" to "recents"))
            Regex("\\b(quick settings|control panel|control center)\\b").containsMatchIn(lower) ->
                return ruleTool("device.global_action", mapOf("action" to "quick_settings"))
            Regex("\\b(open notifications|notification shade|pull down notifications)\\b").containsMatchIn(lower) ->
                return ruleTool("device.global_action", mapOf("action" to "notifications"))
            Regex("\\b(take (?:a )?screenshot|screenshot)\\b").containsMatchIn(lower) ->
                return ruleTool("device.global_action", mapOf("action" to "screenshot"))
            Regex("\\b(lock (?:the )?(?:phone|screen))\\b").containsMatchIn(lower) ->
                return ruleTool("device.global_action", mapOf("action" to "lock_screen"))
        }

        // Phase 6: Briefing & live weather
        if (Regex("\\b(briefing|daily summary|morning update|evening update|status report)\\b").containsMatchIn(lower)) {
            return ruleTool("briefing.now", emptyMap())
        }
        Regex("(?:weather|temperature|forecast)(?:\\s+(?:in|at|for)\\s+(.+))?$", RegexOption.IGNORE_CASE).find(text)?.let { m ->
            val city = m.groupValues[1].trim().removeSuffix("?").trim()
            val args = if (city.isNotEmpty()) mapOf("city" to city) else emptyMap()
            return ruleTool("weather.current", args)
        }

        // Media playback controls
        when {
            Regex("\\b(pause music|pause media|pause playback|stop music)\\b").containsMatchIn(lower) ->
                return ruleTool("media.control", mapOf("action" to "pause"))
            Regex("\\b(play music|resume music|resume playback)\\b").containsMatchIn(lower) ->
                return ruleTool("media.control", mapOf("action" to "play"))
            Regex("\\b(next song|next track|skip song|skip track)\\b").containsMatchIn(lower) ->
                return ruleTool("media.control", mapOf("action" to "next"))
            Regex("\\b(previous song|previous track|last song)\\b").containsMatchIn(lower) ->
                return ruleTool("media.control", mapOf("action" to "previous"))
        }

        // Connectivity / Settings quick panels
        when {
            Regex("\\b(wifi|wi-fi)\\s+(?:settings|panel)\\b").containsMatchIn(lower) ->
                return ruleTool("device.panel", mapOf("panel" to "wifi"))
            Regex("\\b(internet|mobile data|network)\\s+(?:settings|panel)\\b").containsMatchIn(lower) ->
                return ruleTool("device.panel", mapOf("panel" to "internet"))
            Regex("\\b(bluetooth|bt)\\s+(?:settings|panel)\\b").containsMatchIn(lower) ->
                return ruleTool("device.panel", mapOf("panel" to "bluetooth"))
        }

        // Calendar event / reminder
        Regex("^(?:remind me to|add event|schedule|create reminder)\\s+(.+)$", RegexOption.IGNORE_CASE).find(text)?.let { m ->
            val title = m.groupValues[1].trim()
            if (title.isNotEmpty()) return ruleTool("calendar.add_event", mapOf("title" to title))
        }

        // Web search
        Regex("^(?:search for|google|look up|search)\\s+(.+)$", RegexOption.IGNORE_CASE).find(text)?.let { m ->
            val q = m.groupValues[1].trim()
            if (q.isNotEmpty()) return ruleTool("web.search", mapOf("query" to q))
        }

        // News headlines
        if (Regex("\\b(news|headlines|top stories|latest news)\\b").containsMatchIn(lower)) {
            return ruleTool("news.headlines", emptyMap())
        }

        return null
    }

    private fun ruleTool(name: String, args: Map<String, String>) = AiDecision(
        replyText = "",
        tier = AiTier.TIER0_RULES,
        toolCalls = listOf(ToolCallRequest(toolName = name, args = args, originTier = AiTier.TIER0_RULES)),
        confidence = 0.96f
    )
}
