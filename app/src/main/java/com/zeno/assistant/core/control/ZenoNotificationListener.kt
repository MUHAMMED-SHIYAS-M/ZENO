package com.zeno.assistant.core.control

import android.app.Notification
import android.app.PendingIntent
import android.app.RemoteInput
import android.content.Intent
import android.os.Bundle
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.zeno.assistant.ZenoApp
import com.zeno.assistant.core.common.Redactor
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.runBlocking

data class NotificationSnapshot(
    val key: String,
    val packageName: String,
    val appName: String,
    val title: String,
    val text: String,
    val postTime: Long,
    val canReply: Boolean,
    val replyAction: Notification.Action? = null
)

class ZenoNotificationListener : NotificationListenerService() {

    override fun onListenerConnected() {
        super.onListenerConnected()
        instance = this
        _isConnected.value = true
        refreshNotifications()
    }

    override fun onListenerDisconnected() {
        _isConnected.value = false
        instance = null
        super.onListenerDisconnected()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        refreshNotifications()
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        refreshNotifications()
    }

    fun refreshNotifications() {
        val denylist = runCatching {
            val app = application as? ZenoApp
            app?.let { runBlocking { it.container.preferences.getSnapshot().denylistedPackages } }
        }.getOrNull().orEmpty()

        val pm = packageManager
        val list = runCatching { activeNotifications?.toList().orEmpty() }.getOrDefault(emptyList())
            .filter { sbn ->
                sbn.packageName != packageName &&
                    !sbn.isOngoing &&
                    sbn.packageName !in denylist
            }
            .mapNotNull { sbn ->
                val extras = sbn.notification.extras
                val title = extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
                val text = (extras?.getCharSequence(Notification.EXTRA_BIG_TEXT)
                    ?: extras?.getCharSequence(Notification.EXTRA_TEXT))?.toString()?.trim().orEmpty()
                if (title.isEmpty() && text.isEmpty()) return@mapNotNull null

                val appLabel = runCatching {
                    pm.getApplicationLabel(pm.getApplicationInfo(sbn.packageName, 0)).toString()
                }.getOrDefault(sbn.packageName.substringAfterLast('.'))

                val replyAction = sbn.notification.actions?.firstOrNull { action ->
                    action.remoteInputs?.any { it.allowFreeFormInput } == true
                }

                NotificationSnapshot(
                    key = sbn.key,
                    packageName = sbn.packageName,
                    appName = appLabel,
                    title = Redactor.redactForCloud(title),
                    text = Redactor.redactForCloud(text),
                    postTime = sbn.postTime,
                    canReply = replyAction != null,
                    replyAction = replyAction
                )
            }
            .sortedByDescending { it.postTime }
            .take(25)

        _notifications.value = list
    }

    fun sendQuickReply(item: NotificationSnapshot, replyText: String): Result<String> {
        val action = item.replyAction
            ?: return Result.failure(IllegalStateException("This notification does not support quick reply."))
        val remoteInputs = action.remoteInputs
            ?: return Result.failure(IllegalStateException("No reply input found."))

        return runCatching {
            val intent = Intent()
            val bundle = Bundle()
            for (input in remoteInputs) {
                bundle.putCharSequence(input.resultKey, replyText)
            }
            RemoteInput.addResultsToIntent(remoteInputs, intent, bundle)
            action.actionIntent.send(this, 0, intent)
            "Replied to ${item.title} (${item.appName})."
        }.recoverCatching { ex ->
            if (ex is PendingIntent.CanceledException) {
                error("Reply action expired.")
            } else {
                throw ex
            }
        }
    }

    companion object {
        @Volatile
        private var instance: ZenoNotificationListener? = null

        private val _isConnected = MutableStateFlow(false)
        val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

        private val _notifications = MutableStateFlow<List<NotificationSnapshot>>(emptyList())
        val notifications: StateFlow<List<NotificationSnapshot>> = _notifications.asStateFlow()

        fun getInstance(): ZenoNotificationListener? = instance
    }
}
