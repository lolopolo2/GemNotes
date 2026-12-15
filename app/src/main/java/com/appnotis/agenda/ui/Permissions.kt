package com.appnotis.agenda.ui

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import com.appnotis.agenda.listen.NotisListenerService
import com.appnotis.agenda.listen.ScreenshotWatcher

object Permissions {
    enum class Kind { LISTENER, ACCESSIBILITY, POST, PROMOTED, EXACT, MEDIA, FULLSCREEN }

    data class Snapshot(
        val listener: Boolean = false,
        val post: Boolean = false,
        val promoted: Boolean = false,
        val exact: Boolean = false,
        val media: Boolean = false,
        val accessibility: Boolean = false,
        val fullScreen: Boolean = false,
    ) {
        /** Lo imprescindible. Live Updates y Fotos solo cuentan si esas funciones están encendidas. */
        fun allOk(s: com.appnotis.agenda.data.Settings) =
            listener && accessibility && post && exact && (!s.liveEnabled || promoted) && (!s.screenshotsEnabled || media)
    }

    fun snapshot(ctx: Context): Snapshot {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        return Snapshot(
            listener = nm.isNotificationListenerAccessGranted(ComponentName(ctx, NotisListenerService::class.java)),
            post = ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED,
            promoted = runCatching { nm.canPostPromotedNotifications() }.getOrDefault(false),
            exact = ctx.getSystemService(AlarmManager::class.java).canScheduleExactAlarms(),
            media = ScreenshotWatcher.hasPermission(ctx),
            accessibility = accessibilityOn(ctx),
            fullScreen = runCatching { nm.canUseFullScreenIntent() }.getOrDefault(false),
        )
    }

    fun listenerSettings(ctx: Context) = Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
        .putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, ComponentName(ctx, NotisListenerService::class.java).flattenToString())

    fun promotedSettings(ctx: Context) = Intent(Settings.ACTION_APP_NOTIFICATION_PROMOTION_SETTINGS)
        .putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName)

    fun exactSettings(ctx: Context) = Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${ctx.packageName}"))

    fun appSettings(ctx: Context) = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}"))
}

fun Permissions.accessibilityOn(ctx: Context): Boolean {
    val me = ComponentName(ctx, com.appnotis.agenda.listen.NotisAccessibilityService::class.java)
    val list = Settings.Secure.getString(ctx.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES).orEmpty()
    return list.split(':').any { ComponentName.unflattenFromString(it) == me }
}

fun Permissions.accessibilitySettings(ctx: Context) = Intent("android.settings.ACCESSIBILITY_DETAILS_SETTINGS")
    .putExtra(Intent.EXTRA_COMPONENT_NAME, ComponentName(ctx, com.appnotis.agenda.listen.NotisAccessibilityService::class.java).flattenToString())

fun Permissions.fullScreenSettings(ctx: Context) =
    Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.parse("package:${ctx.packageName}"))
