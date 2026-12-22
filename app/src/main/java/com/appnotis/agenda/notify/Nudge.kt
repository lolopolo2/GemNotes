package com.appnotis.agenda.notify

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.appnotis.agenda.AppNotisApp
import com.appnotis.agenda.data.Agenda
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * Si llevas unas horas sin mirar Ango y te queda algo sin hacer, te lo recuerda. Usar la app pone el
 * contador a cero. Solo entre las 9:00 y las 22:00, y nada si no hay pendientes.
 */
object Nudge {
    private const val REQ = 7_700
    private const val PREFS = "nudge"
    private const val FIRST_HOUR = 9
    private const val LAST_HOUR = 22

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** La acabas de usar: el contador empieza de nuevo y, si había un aviso de estos, se quita. */
    fun used(ctx: Context) {
        prefs(ctx).edit().putLong("last", System.currentTimeMillis()).apply()
        Notifier.cancelNudge(ctx)
        schedule(ctx)
    }

    /** Programa la siguiente comprobación (o la quita si está en «nunca»). */
    fun schedule(ctx: Context) {
        val am = ctx.getSystemService(AlarmManager::class.java)
        val pi = PendingIntent.getBroadcast(
            ctx, REQ, Intent(ctx, NudgeReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val every = AppNotisApp.store.current.settings.nudgeEveryHours
        if (every <= 0) { am.cancel(pi); return }
        val zone = ZoneId.systemDefault()
        val now = LocalDateTime.now(zone)
        // La primera vez cuenta desde ahora (si no, avisaría nada más instalarla).
        if (!prefs(ctx).contains("last")) prefs(ctx).edit().putLong("last", System.currentTimeMillis()).apply()
        val last = prefs(ctx).getLong("last", 0)
        var next = LocalDateTime.ofInstant(Instant.ofEpochMilli(last), zone).plusHours(every.toLong())
        if (next.isBefore(now.plusMinutes(1))) next = now.plusMinutes(1)
        if (next.hour >= LAST_HOUR) next = next.toLocalDate().plusDays(1).atTime(FIRST_HOUR, 0)
        else if (next.hour < FIRST_HOUR) next = next.toLocalDate().atTime(FIRST_HOUR, 0)
        // No hace falta precisión al segundo: alarma no exacta, gasta menos batería.
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next.atZone(zone).toInstant().toEpochMilli(), pi)
    }

    internal fun tick(ctx: Context) {
        val every = AppNotisApp.store.current.settings.nudgeEveryHours
        if (every <= 0) return
        val now = System.currentTimeMillis()
        val idle = now - prefs(ctx).getLong("last", 0)
        val open = Agenda.open(AppNotisApp.store.current.tasks)
        if (idle >= every * 3_600_000L - 60_000 && LocalDateTime.now().hour in FIRST_HOUR until LAST_HOUR) {
            if (open.isNotEmpty()) Notifier.showNudge(ctx, open)
            // La siguiente, dentro de otras tantas horas (haya habido aviso o no).
            prefs(ctx).edit().putLong("last", now).apply()
        }
        schedule(ctx)
    }
}

class NudgeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = Nudge.tick(context.applicationContext)
}
