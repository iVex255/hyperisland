package com.vex.hyperisland

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings

/** Read-only helpers that detect the two permissions the island overlay depends on. */
object Permissions {

    /** True when any accessibility service belonging to this app is enabled. */
    fun isAccessibilityServiceEnabled(context: Context): Boolean {
        val enabled = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false

        if (enabled.isBlank()) return false

        val packageName = context.packageName
        return enabled.split(':').any { component ->
            component.startsWith(packageName + "/")
        }
    }

    /** True when this app is an enabled notification listener. */
    fun isNotificationListenerEnabled(context: Context): Boolean {
        val enabled = Settings.Secure.getString(
            context.contentResolver,
            "enabled_notification_listeners"
        ) ?: return false

        if (enabled.isBlank()) return false

        val packageName = context.packageName
        return enabled.split(':').any { component ->
            component.startsWith(packageName + "/") || component.startsWith(packageName + "//")
        }
    }

    /** Opens the system accessibility settings screen. */
    fun accessibilitySettingsIntent(): Intent =
        Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

    /** Opens the system notification-listener access screen. */
    fun notificationAccessSettingsIntent(): Intent =
        Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

    /** Opens this app's own detail page in system settings. */
    fun appDetailsSettingsIntent(context: Context): Intent =
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.fromParts("package", context.packageName, null)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
}
