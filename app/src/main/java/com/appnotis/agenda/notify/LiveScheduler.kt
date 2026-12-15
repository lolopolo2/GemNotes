package com.appnotis.agenda.notify

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.appnotis.agenda.AppNotisApp
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * Cada X horas (ajustable) te recuerda lo que te queda hoy: con la Live Update si está
 * encendida o, si no, con una notificación normal y silenciosa.
 * Solo entre las 8:00 y las 23:00 y solo si hay tareas pendientes para hoy.
 */
object LiveScheduler {
    private const val REQ = 7_700
    private const val FIRST_HOUR = 8
    private const val LAST_HOUR = 23

    private fun pending(ctx: Context) = PendingIntent.getBroadcast(
        ctx, REQ, Intent(ctx, LiveTickReceiver::class.java),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    /** Programa el ciclo solo si no hay ya uno en marcha (al arrancar la app o el móvil). */
    fun ensure(ctx: Context) {
        val exists = PendingIntent.getBroadcast(
            ctx, REQ, Intent(ctx, LiveTickReceiver::class.java),
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
        ) != null
        if (!exists) schedule(ctx)
    }

    /** Programa el siguiente aviso (o lo cancela si está en "nunca"). */
    fun schedule(ctx: Context) {
        val am = ctx.getSystemService(AlarmManager::class.java)
        val every = AppNotisApp.store.current.settings.liveEveryHours
        if (every <= 0) { am.cancel(pending(ctx)); return }
        val zone = ZoneId.systemDefault()
        val now = LocalDateTime.now(zone)
        var next = now.plusHours(every.toLong()).withSecond(0).withNano(0)
        if (next.hour >= LAST_HOUR || next.toLocalDate() != now.toLocalDate()) {
            next = now.toLocalDate().plusDays(1).atTime(FIRST_HOUR, 0)
        } else if (next.hour < FIRST_HOUR) {
            next = next.toLocalDate().atTime(FIRST_HOUR, 0)
        }
        val at = next.atZone(zone).toInstant().toEpochMilli()
        // No hace falta precisión al segundo: alarma "while idle" no exacta, gasta menos batería.
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending(ctx))
    }
}

class LiveTickReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val ctx = context.applicationContext
        val today = LiveProgress.todayTasks(AppNotisApp.store.current.tasks)
        val hour = LocalDateTime.now().hour
        if (hour in 8..22 && today.any { !it.done }) {
            // Con Live Update apagado, un aviso normal y silencioso con lo que te queda.
            if (AppNotisApp.store.current.settings.liveEnabled) LiveProgress.show(ctx) else Notifier.showDayDigest(ctx, today)
        }
        LiveScheduler.schedule(ctx)
    }
}
