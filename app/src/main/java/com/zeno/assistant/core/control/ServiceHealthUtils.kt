package com.zeno.assistant.core.control

import android.app.role.RoleManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.text.TextUtils

object ServiceHealthUtils {
    fun isNotificationListenerEnabled(context: Context): Boolean {
        val flat = Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners")
            ?: return false
        val target = ComponentName(context, ZenoNotificationListener::class.java).flattenToString()
        return flat.split(":").any {
            TextUtils.equals(it, target) || it.contains(context.packageName)
        }
    }

    fun isAccessibilityEnabled(context: Context): Boolean {
        val enabled = Settings.Secure.getInt(
            context.contentResolver,
            Settings.Secure.ACCESSIBILITY_ENABLED,
            0
        ) == 1
        if (!enabled) return false
        val flat = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false
        val target = ComponentName(context, ZenoAccessibilityService::class.java).flattenToString()
        return flat.split(":").any {
            TextUtils.equals(it, target) || it.contains(ZenoAccessibilityService::class.java.simpleName)
        }
    }

    fun isDefaultAssistant(context: Context): Boolean {
        val rm = context.getSystemService(RoleManager::class.java)
        if (rm != null && rm.isRoleAvailable(RoleManager.ROLE_ASSISTANT)) {
            return rm.isRoleHeld(RoleManager.ROLE_ASSISTANT)
        }
        val assistant = Settings.Secure.getString(context.contentResolver, "assistant").orEmpty()
        return assistant.contains(context.packageName)
    }

    fun openNotificationAccessSettings(context: Context) {
        context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
    }

    fun openAccessibilitySettings(context: Context) {
        context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
    }

    fun openDefaultAssistantSettings(context: Context) {
        runCatching {
            context.startActivity(Intent(Settings.ACTION_VOICE_INPUT_SETTINGS))
        }.onFailure {
            context.startActivity(Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS))
        }
    }

    fun openAppInfoForRestrictedSettings(context: Context) {
        val intent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.parse("package:${context.packageName}")
        )
        context.startActivity(intent)
    }
}
