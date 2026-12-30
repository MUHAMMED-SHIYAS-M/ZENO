package com.zeno.assistant.core.automation

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.zeno.assistant.MainActivity
import com.zeno.assistant.R
import com.zeno.assistant.ZenoApp
import com.zeno.assistant.core.common.AiTier
import com.zeno.assistant.core.common.AutomationItem
import com.zeno.assistant.core.common.ToolCallRequest
import com.zeno.assistant.core.control.OrchestratorOutcome
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.util.Calendar

/**
 * Phase 6: Schedules daily time-based ZENO routines using AlarmManager.setAndAllowWhileIdle.
 * Expects triggerValue in 24-hour "HH:mm" format (e.g., "07:30", "22:30").
 */
object AutomationScheduler {
    const val EXTRA_AUTOMATION_ID = "extra_automation_id"
    const val CHANNEL_ID = "zeno_automations"

    fun scheduleAll(context: Context, items: List<AutomationItem>) {
        items.forEach { item ->
            if (item.enabled && item.triggerType == "SCHEDULE") {
                schedule(context, item)
            } else {
                cancel(context, item.id)
            }
        }
    }

    fun schedule(context: Context, item: AutomationItem) {
        if (item.id <= 0 || item.triggerType != "SCHEDULE") return
        val match = Regex("^(\\d{1,2}):(\\d{2})$").find(item.triggerValue.trim()) ?: return
        val hour = match.groupValues[1].toIntOrNull()?.coerceIn(0, 23) ?: return
        val minute = match.groupValues[2].toIntOrNull()?.coerceIn(0, 59) ?: return

        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            if (timeInMillis <= System.currentTimeMillis() + 5_000L) {
                add(Calendar.DAY_OF_YEAR, 1)
            }
        }

        val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val pi = buildPendingIntent(context, item.id)
        runCatching {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, cal.timeInMillis, pi)
        }
    }

    fun cancel(context: Context, automationId: Long) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        am.cancel(buildPendingIntent(context, automationId))
    }

    private fun buildPendingIntent(context: Context, automationId: Long): PendingIntent {
        val intent = Intent(context, AutomationAlarmReceiver::class.java).apply {
            putExtra(EXTRA_AUTOMATION_ID, automationId)
        }
        return PendingIntent.getBroadcast(
            context,
            automationId.toInt(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    fun postResultNotification(context: Context, title: String, summary: String) {
        val mgr = context.getSystemService(NotificationManager::class.java) ?: return
        mgr.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "ZENO Routines", NotificationManager.IMPORTANCE_DEFAULT)
        )
        val open = PendingIntent.getActivity(
            context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        val notif = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_zeno_tile)
            .setContentTitle(title)
            .setContentText(summary.take(120))
            .setStyle(NotificationCompat.BigTextStyle().bigText(summary))
            .setAutoCancel(true)
            .setContentIntent(open)
            .build()
        mgr.notify((System.currentTimeMillis() % 100000).toInt(), notif)
    }
}

class AutomationAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getLongExtra(AutomationScheduler.EXTRA_AUTOMATION_ID, -1L)
        if (id <= 0L) return
        val pendingResult = goAsync()
        val app = context.applicationContext as? ZenoApp ?: run {
            pendingResult.finish()
            return
        }

        CoroutineScope(Dispatchers.IO).launch {
            try {
                app.container.database.refreshAll()
                val item = app.container.database.automations.value.firstOrNull { it.id == id } ?: return@launch
                if (!item.enabled) return@launch

                val lines = mutableListOf<String>()
                for (step in item.steps) {
                    val res = app.container.orchestrator.handleToolRequest(
                        ToolCallRequest(step.toolName, step.args, AiTier.TIER0_RULES)
                    )
                    when (res) {
                        is OrchestratorOutcome.Completed -> lines.add("${step.label}: ${res.message}")
                        is OrchestratorOutcome.AwaitingConfirmation -> lines.add("${step.label}: awaiting confirmation")
                    }
                }
                app.container.database.updateAutomationRun(item.id, "Scheduled run OK")
                AutomationScheduler.postResultNotification(context, "ZENO · ${item.name}", lines.joinToString("\n"))
                // Re-arm for tomorrow
                AutomationScheduler.schedule(context, item)
            } finally {
                pendingResult.finish()
            }
        }
    }
}

class ZenoBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        val pendingResult = goAsync()
        val app = context.applicationContext as? ZenoApp ?: run {
            pendingResult.finish()
            return
        }
        CoroutineScope(Dispatchers.IO).launch {
            try {
                app.container.database.refreshAll()
                AutomationScheduler.scheduleAll(context, app.container.database.automations.value)
            } finally {
                pendingResult.finish()
            }
        }
    }
}
