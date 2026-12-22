package com.appnotis.agenda.notify

import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.PowerManager
import com.appnotis.agenda.AlarmActivity
import com.appnotis.agenda.MainActivity
import com.appnotis.agenda.R
import com.appnotis.agenda.data.Fmt
import com.appnotis.agenda.data.Task

object Notifier {
    /** Acento del tema del sistema (Material You) para iconos y botones de las notificaciones. */
    private fun accent(ctx: Context) = ctx.getColor(android.R.color.system_accent1_600)

    fun taskNotifId(taskId: String) = 10_000 + (taskId.hashCode() and 0x0FFFFFFF)

    private fun openApp(ctx: Context, requestCode: Int): PendingIntent =
        PendingIntent.getActivity(
            ctx, requestCode,
            Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    private fun action(ctx: Context, act: String, id: String, code: Int): PendingIntent =
        PendingIntent.getBroadcast(
            ctx, code,
            Intent(ctx, ActionReceiver::class.java).setAction(act).putExtra(ActionReceiver.EXTRA_ID, id),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    private fun button(ctx: Context, text: String, pi: PendingIntent) =
        Notification.Action.Builder(Icon.createWithResource(ctx, R.drawable.ic_sparkle), text, pi).build()

    private const val NUDGE_ID = 8

    /** «Tienes 3 cosas sin hacer»: lo atrasado, lo de hoy y lo que no tiene fecha. */
    fun showNudge(ctx: Context, open: List<Task>) {
        val now = System.currentTimeMillis()
        fun line(t: Task) = listOfNotNull(
            t.title,
            t.dueAt?.let { if (it < now) "se te pasó" + if (Fmt.isToday(it)) "" else " (${Fmt.day(it).lowercase()})" else Fmt.due(t, false) },
        ).joinToString(" · ")
        val first = open.first()
        val n = Notification.Builder(ctx, Channels.NUDGE)
            .setSmallIcon(R.drawable.ic_stat_tasks)
            .setColor(accent(ctx))
            .setContentTitle(if (open.size == 1) "Tienes algo sin hacer" else "Tienes ${open.size} cosas sin hacer")
            .setContentText(line(first))
            .setStyle(
                Notification.BigTextStyle().bigText(
                    open.take(5).joinToString("\n") { "• " + line(it) } + if (open.size > 5) "\ny ${open.size - 5} más" else "",
                ),
            )
            .setCategory(Notification.CATEGORY_REMINDER)
            .setAutoCancel(true)
            .setContentIntent(openApp(ctx, NUDGE_ID))
            .addAction(button(ctx, "Hecho: ${first.title.take(24)}", action(ctx, ActionReceiver.ACTION_DONE, first.id, NUDGE_ID + 1)))
            .build()
        ctx.getSystemService(NotificationManager::class.java).notify(NUDGE_ID, n)
    }

    fun cancelNudge(ctx: Context) = cancel(ctx, NUDGE_ID)

    /**
     * Formato alarma. Con el móvil bloqueado o apagado se abre a pantalla completa y suena ella; con el
     * móvil en uso Android solo enseña un aviso arriba, así que suena el propio aviso hasta que lo
     * atiendas. [quiet]: la pantalla de alarma ya está abierta y sonando (el aviso se calla).
     */
    fun showAlarm(ctx: Context, task: Task, snoozeMin: Int, quiet: Boolean = false) {
        val id = taskNotifId(task.id)
        val inUse = ctx.getSystemService(PowerManager::class.java).isInteractive &&
            !ctx.getSystemService(KeyguardManager::class.java).isKeyguardLocked
        val loud = inUse && !quiet
        val screen = Intent(ctx, AlarmActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_USER_ACTION)
            .putExtra(AlarmActivity.EXTRA_TASK_ID, task.id)
        val full = PendingIntent.getActivity(ctx, id + 3, screen, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val n = Notification.Builder(ctx, if (loud) Channels.ALARMS_LOUD else Channels.ALARMS)
            .setSmallIcon(R.drawable.ic_stat_tasks)
            .setColor(accent(ctx))
            .setContentTitle(task.title)
            .setContentText(listOfNotNull(if (task.noTime) "Alarma" else task.dueAt?.let { "Alarma de las ${Fmt.time(it)}" } ?: "Alarma", task.location).joinToString(" · "))
            .setCategory(Notification.CATEGORY_ALARM)
            .apply { if (!quiet) setFullScreenIntent(full, true) }
            .setContentIntent(full)
            .setOngoing(true)
            .addAction(button(ctx, "Hecho", action(ctx, ActionReceiver.ACTION_DONE, task.id, id + 1)))
            .addAction(button(ctx, "Posponer $snoozeMin min", action(ctx, ActionReceiver.ACTION_SNOOZE, task.id, id + 2)))
            .build()
        if (loud) n.flags = n.flags or Notification.FLAG_INSISTENT
        ctx.getSystemService(NotificationManager::class.java).notify(id, n)
    }

    /** Aviso a la hora de una tarea, con Hecho y Posponer. */
    fun showReminder(ctx: Context, task: Task, snoozeMin: Int, again: Boolean = false) {
        val id = taskNotifId(task.id)
        val due = task.dueAt?.takeIf { !task.noTime }
        val whenTxt = when {
            again && due == null -> "Sigue pendiente"
            again -> "Sigue pendiente · " + (if (due!! > System.currentTimeMillis()) "empieza a las " else "era a las ") + Fmt.time(due)
            due == null -> "Para hoy"
            task.remindBeforeMin > 0 && task.snoozedUntil == null -> "A las ${Fmt.time(due)} · empieza en ${lead(task.remindBeforeMin)}"
            else -> "Tu tarea de las ${Fmt.time(due)}"
        }
        val n = Notification.Builder(ctx, Channels.REMINDERS)
            .setSmallIcon(R.drawable.ic_sparkle)
            .setColor(accent(ctx))
            .setContentTitle(task.title)
            .setContentText(listOfNotNull(whenTxt, task.location).joinToString(" · "))
            .setCategory(Notification.CATEGORY_REMINDER)
            .setContentIntent(openApp(ctx, id))
            .setAutoCancel(true)
            .setShowWhen(true)
            .addAction(button(ctx, "Hecho", action(ctx, ActionReceiver.ACTION_DONE, task.id, id + 1)))
            .addAction(button(ctx, "Posponer $snoozeMin min", action(ctx, ActionReceiver.ACTION_SNOOZE, task.id, id + 2)))
            .build()
        ctx.getSystemService(NotificationManager::class.java).notify(id, n)
    }

    /** "15 min", "1 h", "2 días". */
    fun lead(min: Int) = when {
        min < 60 -> "$min min"
        min < 24 * 60 -> if (min % 60 == 0) "${min / 60} h" else "${min / 60} h ${min % 60} min"
        else -> (min / (24 * 60)).let { if (it == 1) "1 día" else "$it días" }
    }

    fun cancel(ctx: Context, notifId: Int) = ctx.getSystemService(NotificationManager::class.java).cancel(notifId)
}
