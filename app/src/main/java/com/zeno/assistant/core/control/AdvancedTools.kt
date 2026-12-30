package com.zeno.assistant.core.control

import com.zeno.assistant.core.common.ToolRiskLevel

fun buildAdvancedTools(): List<ZenoTool> = listOf(
    ReadNotificationsTool(),
    ReplyNotificationTool(),
    ReadScreenTool(),
    TapScreenTextTool(),
    GlobalActionTool()
)

class ReadNotificationsTool : ZenoTool {
    override val name = "notifications.read"
    override val description = "Read and summarize recent unread notifications (respects sensitive app denylist)."
    override val riskLevel = ToolRiskLevel.LOW
    override val params = listOf(
        ToolParamSpec("app_filter", "STRING", "Optional app name filter, e.g. WhatsApp")
    )

    override suspend fun execute(args: Map<String, String>): ToolExecutionResult {
        val listener = ZenoNotificationListener.getInstance()
            ?: return ToolExecutionResult.NeedsPermission(
                "Enable Notification Access in Settings → Permissions Health Center to read notifications.",
                "NOTIFICATION_LISTENER"
            )

        listener.refreshNotifications()
        val filter = args["app_filter"]?.trim().orEmpty()
        val list = ZenoNotificationListener.notifications.value.filter { item ->
            filter.isEmpty() || item.appName.contains(filter, ignoreCase = true)
        }

        if (list.isEmpty()) {
            val msg = if (filter.isEmpty()) "You have no unread notifications right now."
            else "No unread notifications from $filter."
            return ToolExecutionResult.Executed(msg)
        }

        val top = list.take(5)
        val lines = top.joinToString("\n") { "• ${it.appName} — ${it.title}: ${it.text}" }
        val spoken = if (top.size == 1) {
            "One notification from ${top.first().appName}. ${top.first().title}: ${top.first().text}"
        } else {
            "You have ${list.size} unread notifications. Latest from ${top.first().appName}: ${top.first().title}, ${top.first().text}"
        }
        return ToolExecutionResult.Executed(
            message = "Unread notifications (${list.size}):\n$lines",
            spokenMessage = spoken
        )
    }
}

class ReplyNotificationTool : ZenoTool {
    override val name = "notifications.reply"
    override val description = "Reply to a recent notification (such as WhatsApp or SMS) using RemoteInput. Always requires confirmation."
    override val riskLevel = ToolRiskLevel.HIGH
    override val params = listOf(
        ToolParamSpec("sender", "STRING", "Sender name or app name to reply to", required = true),
        ToolParamSpec("message", "STRING", "Reply text to send", required = true)
    )

    private fun findTarget(sender: String): NotificationSnapshot? {
        val list = ZenoNotificationListener.notifications.value.filter { it.canReply }
        return list.firstOrNull {
            it.title.contains(sender, ignoreCase = true) ||
                it.appName.contains(sender, ignoreCase = true)
        }
    }

    override suspend fun preview(args: Map<String, String>): ToolConfirmationPreview {
        val sender = args["sender"]?.trim().orEmpty()
        val message = args["message"]?.trim().orEmpty()
        val target = findTarget(sender)
        return if (target != null) {
            ToolConfirmationPreview(
                title = "Reply to ${target.title} (${target.appName})?",
                description = "Message: \"$message\"",
                spokenPrompt = "Confirm replying to ${target.title} on ${target.appName}."
            )
        } else {
            ToolConfirmationPreview(
                title = "Reply to \"$sender\"?",
                description = "No matching replyable notification found yet. Message: \"$message\"",
                spokenPrompt = "No matching notification found for $sender."
            )
        }
    }

    override suspend fun execute(args: Map<String, String>): ToolExecutionResult {
        val listener = ZenoNotificationListener.getInstance()
            ?: return ToolExecutionResult.NeedsPermission(
                "Enable Notification Access in Settings first.",
                "NOTIFICATION_LISTENER"
            )
        val sender = args["sender"]?.trim().orEmpty()
        val message = args["message"]?.trim().orEmpty()
        val target = findTarget(sender)
            ?: return ToolExecutionResult.Failed("No replyable notification found matching \"$sender\".")

        return listener.sendQuickReply(target, message).fold(
            onSuccess = { ToolExecutionResult.Executed(it) },
            onFailure = { ToolExecutionResult.Failed(it.message ?: "Reply failed.") }
        )
    }
}

class ReadScreenTool : ZenoTool {
    override val name = "screen.read"
    override val description = "Read visible text from the current active screen using AccessibilityService (denylist protected)."
    override val riskLevel = ToolRiskLevel.LOW
    override val params: List<ToolParamSpec> = emptyList()

    override suspend fun execute(args: Map<String, String>): ToolExecutionResult {
        val service = ZenoAccessibilityService.getInstance()
            ?: return ToolExecutionResult.NeedsPermission(
                "Enable ZENO Accessibility Service in Settings → Permissions Health Center to inspect the screen.",
                "ACCESSIBILITY"
            )
        return service.readVisibleScreenText().fold(
            onSuccess = {
                ToolExecutionResult.Executed(
                    message = "Screen content:\n$it",
                    spokenMessage = it.lineSequence().take(4).joinToString(". ")
                )
            },
            onFailure = { ToolExecutionResult.Failed(it.message ?: "Unable to read screen.") }
        )
    }
}

class TapScreenTextTool : ZenoTool {
    override val name = "screen.tap_text"
    override val description = "Tap a visible button or item on the current screen by its text label. Requires confirmation."
    override val riskLevel = ToolRiskLevel.HIGH
    override val params = listOf(
        ToolParamSpec("text", "STRING", "Visible label of the button or item to tap", required = true)
    )

    override suspend fun preview(args: Map<String, String>): ToolConfirmationPreview {
        val label = args["text"]?.trim().orEmpty()
        return ToolConfirmationPreview(
            title = "Tap \"$label\" on screen?",
            description = "ZENO will click the UI element matching \"$label\" in the active app.",
            spokenPrompt = "Confirm tapping $label on your screen."
        )
    }

    override suspend fun execute(args: Map<String, String>): ToolExecutionResult {
        val service = ZenoAccessibilityService.getInstance()
            ?: return ToolExecutionResult.NeedsPermission(
                "Enable ZENO Accessibility Service in Settings first.",
                "ACCESSIBILITY"
            )
        val label = args["text"]?.trim().orEmpty()
        if (label.isEmpty()) return ToolExecutionResult.Failed("Specify what text to tap.")
        return service.tapElementByText(label).fold(
            onSuccess = { ToolExecutionResult.Executed(it) },
            onFailure = { ToolExecutionResult.Failed(it.message ?: "Tap failed.") }
        )
    }
}

class GlobalActionTool : ZenoTool {
    override val name = "device.global_action"
    override val description = "Execute system navigation or control actions via Accessibility: home, back, recents, notifications, quick_settings, screenshot, lock_screen, power_dialog."
    override val riskLevel = ToolRiskLevel.MEDIUM
    override val params = listOf(
        ToolParamSpec("action", "STRING", "One of: home, back, recents, notifications, quick_settings, screenshot, lock_screen, power_dialog", required = true)
    )

    override suspend fun execute(args: Map<String, String>): ToolExecutionResult {
        val service = ZenoAccessibilityService.getInstance()
            ?: return ToolExecutionResult.NeedsPermission(
                "Enable ZENO Accessibility Service in Settings → Permissions Health Center for system navigation actions.",
                "ACCESSIBILITY"
            )
        val action = args["action"]?.trim().orEmpty()
        return service.performSystemAction(action).fold(
            onSuccess = { ToolExecutionResult.Executed(it) },
            onFailure = { ToolExecutionResult.Failed(it.message ?: "Action failed.") }
        )
    }
}
