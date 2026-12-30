package com.zeno.assistant.core.control

import android.accessibilityservice.AccessibilityService
import android.os.Build
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.zeno.assistant.ZenoApp
import com.zeno.assistant.core.common.Redactor
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.runBlocking

/**
 * Advanced, strictly opt-in UI control service for ZENO.
 * Always ignores sensitive/denylisted banking, UPI, and authenticator packages.
 */
class ZenoAccessibilityService : AccessibilityService() {

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        _isConnected.value = true
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val pkg = event?.packageName?.toString().orEmpty()
        if (pkg.isNotEmpty()) {
            currentPackageName = pkg
        }
    }

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        _isConnected.value = false
        instance = null
        super.onDestroy()
    }

    private fun isDenylisted(pkg: String): Boolean {
        val denylist = runCatching {
            val app = application as? ZenoApp
            app?.let { runBlocking { it.container.preferences.getSnapshot().denylistedPackages } }
        }.getOrNull().orEmpty()
        return pkg in denylist
    }

    fun readVisibleScreenText(maxLines: Int = 35): Result<String> {
        val root = rootInActiveWindow
            ?: return Result.failure(IllegalStateException("No active screen content accessible."))
        val pkg = root.packageName?.toString().orEmpty()
        if (isDenylisted(pkg)) {
            return Result.failure(IllegalStateException("Blocked: current app is on your Sensitive App Denylist."))
        }

        val collected = LinkedHashSet<String>()
        collectText(root, collected, maxLines)
        if (collected.isEmpty()) {
            return Result.success("Screen appears empty or contains only graphics.")
        }
        val raw = collected.joinToString("\n")
        return Result.success(Redactor.redactForCloud(raw))
    }

    private fun collectText(node: AccessibilityNodeInfo?, out: MutableSet<String>, limit: Int) {
        if (node == null || out.size >= limit) return
        val label = (node.text ?: node.contentDescription)?.toString()?.trim().orEmpty()
        if (label.isNotEmpty() && label.length in 2..140) {
            out.add(label)
        }
        for (i in 0 until node.childCount) {
            if (out.size >= limit) break
            collectText(node.getChild(i), out, limit)
        }
    }

    fun tapElementByText(targetText: String): Result<String> {
        val root = rootInActiveWindow
            ?: return Result.failure(IllegalStateException("No active window to interact with."))
        val pkg = root.packageName?.toString().orEmpty()
        if (isDenylisted(pkg)) {
            return Result.failure(IllegalStateException("Blocked: cannot tap inside a denylisted sensitive app."))
        }

        val matches = root.findAccessibilityNodeInfosByText(targetText)
        val node = matches.firstOrNull { !it.isPassword }
            ?: return Result.failure(IllegalStateException("Couldn't find \"$targetText\" on the current screen."))

        var clickable: AccessibilityNodeInfo? = node
        var depth = 0
        while (clickable != null && !clickable.isClickable && depth < 5) {
            clickable = clickable.parent
            depth++
        }
        val targetNode = clickable ?: node
        val ok = targetNode.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        return if (ok) {
            Result.success("Tapped \"$targetText\".")
        } else {
            Result.failure(IllegalStateException("Found \"$targetText\" but Android rejected the click action."))
        }
    }

    fun performSystemAction(actionKey: String): Result<String> {
        val normalized = actionKey.lowercase().trim()
        val actionId = when (normalized) {
            "home" -> GLOBAL_ACTION_HOME
            "back" -> GLOBAL_ACTION_BACK
            "recents", "recent_apps", "overview" -> GLOBAL_ACTION_RECENTS
            "notifications", "notification_shade" -> GLOBAL_ACTION_NOTIFICATIONS
            "quick_settings", "control_center" -> GLOBAL_ACTION_QUICK_SETTINGS
            "power_dialog" -> GLOBAL_ACTION_POWER_DIALOG
            "lock_screen", "lock" -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) GLOBAL_ACTION_LOCK_SCREEN
                else return Result.failure(IllegalStateException("Lock screen action requires Android 9+."))
            }
            "screenshot" -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) GLOBAL_ACTION_TAKE_SCREENSHOT
                else return Result.failure(IllegalStateException("Screenshot action requires Android 9+."))
            }
            else -> return Result.failure(IllegalStateException("Unsupported system action: $actionKey"))
        }

        val ok = performGlobalAction(actionId)
        return if (ok) {
            Result.success("Performed $normalized.")
        } else {
            Result.failure(IllegalStateException("Android declined system action: $normalized."))
        }
    }

    companion object {
        @Volatile
        private var instance: ZenoAccessibilityService? = null

        @Volatile
        var currentPackageName: String = ""
            private set

        private val _isConnected = MutableStateFlow(false)
        val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

        fun getInstance(): ZenoAccessibilityService? = instance
    }
}
