package com.appnotis.agenda.digest

import android.app.ActivityOptions
import android.app.Notification
import android.content.Context
import android.content.Intent
import android.util.Log
import com.appnotis.agenda.listen.NotisListenerService

/**
 * Abre la conversación de la que vino un aviso de la noche.
 *
 * Si la notificación sigue en el móvil, se usa su propio acceso (abre ese chat o ese correo);
 * si ya se borró, se abre la app sin más. No se guarda nada: solo se mira lo que hay ahora.
 */
object NightOpener {
    private const val TAG = "NightOpener"

    /** Si hay algo que abrir: el aviso sigue en el móvil o la app está instalada. */
    fun canOpen(ctx: Context, pkg: String?): Boolean {
        if (pkg.isNullOrBlank()) return false
        val live = runCatching { NotisListenerService.instance?.activeNotifications?.any { it.packageName == pkg } }.getOrNull() == true
        return live || ctx.packageManager.getLaunchIntentForPackage(pkg) != null
    }

    /** true si se pudo abrir algo. */
    fun open(ctx: Context, pkg: String?, title: String?): Boolean {
        if (pkg.isNullOrBlank()) return false
        val live = runCatching { NotisListenerService.instance?.activeNotifications?.toList() }.getOrNull().orEmpty()
            .filter { it.packageName == pkg && it.notification.contentIntent != null }
        val match = live.filter { title != null && it.notification.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString() == title }
            .ifEmpty { live }
            .maxByOrNull { it.postTime }
        if (match != null) {
            val opts = ActivityOptions.makeBasic()
                .setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOW_ALWAYS)
                .toBundle()
            val sent = runCatching { match.notification.contentIntent.send(ctx, 0, null, null, null, null, opts) }
            if (sent.isSuccess) return true
            Log.w(TAG, "No se pudo abrir el aviso", sent.exceptionOrNull())
        }
        val launch = ctx.packageManager.getLaunchIntentForPackage(pkg) ?: return false
        return runCatching { ctx.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
    }
}
