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
import com.appnotis.agenda.calendar.CalendarWriter
import com.appnotis.agenda.listen.NotisListenerService

object Permissions {
    enum class Kind { LISTENER, POST, EXACT, FULLSCREEN, MIC, CALENDAR }

    data class Snapshot(
        val listener: Boolean = false,
        val post: Boolean = false,
        val exact: Boolean = false,
        val fullScreen: Boolean = false,
        val mic: Boolean = false,
        val calendar: Boolean = false,
    ) {
        /** Lo imprescindible para no perderse un aviso. El resto son extras que se piden al usarlos. */
        val essentials get() = post && exact
    }

    fun snapshot(ctx: Context): Snapshot {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        return Snapshot(
            listener = nm.isNotificationListenerAccessGranted(ComponentName(ctx, NotisListenerService::class.java)),
            post = has(ctx, Manifest.permission.POST_NOTIFICATIONS),
            exact = ctx.getSystemService(AlarmManager::class.java).canScheduleExactAlarms(),
            fullScreen = runCatching { nm.canUseFullScreenIntent() }.getOrDefault(false),
            mic = has(ctx, Manifest.permission.RECORD_AUDIO),
            calendar = CalendarWriter.granted(ctx),
        )
    }

    fun has(ctx: Context, permission: String) = ctx.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

    fun listenerSettings(ctx: Context) = Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
        .putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, ComponentName(ctx, NotisListenerService::class.java).flattenToString())

    fun exactSettings(ctx: Context) = Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, app(ctx))

    fun appSettings(ctx: Context) = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, app(ctx))

    fun fullScreenSettings(ctx: Context) = Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, app(ctx))

    private fun app(ctx: Context) = Uri.parse("package:${ctx.packageName}")
}
