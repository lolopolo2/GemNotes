package com.appnotis.agenda.notify

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.Icon
import com.appnotis.agenda.MainActivity
import com.appnotis.agenda.R
import com.appnotis.agenda.data.Fmt
import com.appnotis.agenda.data.Origin
import com.appnotis.agenda.data.Suggestion
import com.appnotis.agenda.data.Task

object Notifier {
    /** Acento del tema del sistema (Material You) para iconos y botones de las notificaciones. */
    fun accent(ctx: Context) = ctx.getColor(android.R.color.system_accent1_600)

    fun taskNotifId(taskId: String) = 10_000 + (taskId.hashCode() and 0x0FFFFFFF)
    fun suggestionNotifId(id: String) = 20_000 + (id.hashCode() and 0x0FFFFFFF)

    fun openApp(ctx: Context, tab: String? = null, requestCode: Int = 0): PendingIntent =
        PendingIntent.getActivity(
            ctx, requestCode,
            Intent(ctx, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                .apply { tab?.let { putExtra(MainActivity.EXTRA_TAB, it) } },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    internal fun action(ctx: Context, act: String, id: String, code: Int): PendingIntent =
        PendingIntent.getBroadcast(
            ctx, code,
            Intent(ctx, ActionReceiver::class.java).setAction(act).putExtra(ActionReceiver.EXTRA_ID, id),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    private fun icon(ctx: Context) = Icon.createWithResource(ctx, R.drawable.ic_sparkle)

    /** Aviso periódico sin Live Update: "Te quedan 3 tareas hoy" con la siguiente y botón Hecho. */
    fun showDayDigest(ctx: Context, today: List<Task>) {
        val pending = today.filter { !it.done }
        if (pending.isEmpty()) return
        val next = pending.minByOrNull { it.dueAt ?: Long.MAX_VALUE }!!
        val title = if (pending.size == 1) "Te queda 1 tarea hoy" else "Te quedan ${pending.size} tareas hoy"
        val lines = pending.take(5).joinToString("\n") { t -> (t.dueAt?.let { Fmt.time(it) + " · " } ?: "· ") + t.title }
        val n = Notification.Builder(ctx, Channels.LIVE)
            .setSmallIcon(R.drawable.ic_stat_tasks)
            .setColor(accent(ctx))
            .setContentTitle(title)
            .setContentText("Siguiente: " + next.title + (next.dueAt?.let { " · ${Fmt.time(it)}" } ?: ""))
            .setStyle(Notification.BigTextStyle().bigText(lines))
            .setCategory(Notification.CATEGORY_REMINDER)
            .setOnlyAlertOnce(true)
            .setAutoCancel(true)
            .setTimeoutAfter(60 * 60_000L)
            .setContentIntent(openApp(ctx, requestCode = DIGEST_ID))
            .addAction(Notification.Action.Builder(icon(ctx), "Hecho: ${next.title.take(24)}", action(ctx, ActionReceiver.ACTION_DONE, next.id, DIGEST_ID + 1)).build())
            .build()
        ctx.getSystemService(NotificationManager::class.java).notify(DIGEST_ID, n)
    }

    private const val DIGEST_ID = 8

    fun cancelDigest(ctx: Context) = cancel(ctx, DIGEST_ID)

    /** Aviso a la hora de una tarea: "Es hora de estudiar" + Hecho / Posponer. */
    /** Formato alarma: pantalla completa (también con el móvil bloqueado) hasta que la atiendas. */
    fun showAlarm(ctx: Context, task: Task, snoozeMin: Int) {
        val id = taskNotifId(task.id)
        val full = PendingIntent.getActivity(
            ctx, id + 3,
            Intent(ctx, com.appnotis.agenda.AlarmActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_USER_ACTION)
                .putExtra(com.appnotis.agenda.AlarmActivity.EXTRA_TASK_ID, task.id),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val n = Notification.Builder(ctx, Channels.ALARMS)
            .setSmallIcon(R.drawable.ic_stat_tasks)
            .setColor(accent(ctx))
            .setContentTitle(task.title)
            .setContentText(task.dueAt?.let { "Alarma de las ${Fmt.time(it)}" + (task.location?.let { l -> " · $l" } ?: "") } ?: "Alarma")
            .setCategory(Notification.CATEGORY_ALARM)
            .setFullScreenIntent(full, true)
            .setContentIntent(full)
            .setOngoing(true)
            .addAction(Notification.Action.Builder(icon(ctx), "Hecho", action(ctx, ActionReceiver.ACTION_DONE, task.id, id + 1)).build())
            .addAction(Notification.Action.Builder(icon(ctx), "Posponer $snoozeMin min", action(ctx, ActionReceiver.ACTION_SNOOZE, task.id, id + 2)).build())
            .build()
        ctx.getSystemService(NotificationManager::class.java).notify(id, n)
        // Con el móvil en uso, Android muestra la pantalla completa solo como aviso flotante:
        // abrimos la alarma directamente (permitido porque el servicio de accesibilidad está activo).
        runCatching {
            ctx.startActivity(
                Intent(ctx, com.appnotis.agenda.AlarmActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    .putExtra(com.appnotis.agenda.AlarmActivity.EXTRA_TASK_ID, task.id)
            )
        }
    }

    fun showReminder(ctx: Context, task: Task, snoozeMin: Int, again: Boolean = false) {
        val id = taskNotifId(task.id)
        val text = if (again) buildString {
            append("Sigue pendiente")
            task.dueAt?.let { append(if (it > System.currentTimeMillis()) " · empieza a las ${Fmt.time(it)}" else " · era a las ${Fmt.time(it)}") }
            task.location?.let { append(" · $it") }
        } else buildString {
            task.dueAt?.let { append("Tu tarea de las ${Fmt.time(it)}") ; append(if (task.remindBeforeMin > 0 && task.snoozedUntil == null) " empieza en ${task.remindBeforeMin} min" else " empieza ahora") }
            task.location?.let { append(" · $it") }
        }.ifBlank { "Toca ponerse con ello" }
        val n = Notification.Builder(ctx, Channels.REMINDERS)
            .setSmallIcon(R.drawable.ic_sparkle)
            .setColor(accent(ctx))
            .setContentTitle(task.title)
            .setContentText(text)
            .setSubText("Agenda")
            .setCategory(Notification.CATEGORY_REMINDER)
            .setContentIntent(openApp(ctx, requestCode = id))
            .setAutoCancel(true)
            .setShowWhen(true)
            .addAction(Notification.Action.Builder(icon(ctx), "Hecho", action(ctx, ActionReceiver.ACTION_DONE, task.id, id + 1)).build())
            .addAction(Notification.Action.Builder(icon(ctx), "Posponer $snoozeMin min", action(ctx, ActionReceiver.ACTION_SNOOZE, task.id, id + 2)).build())
            .build()
        ctx.getSystemService(NotificationManager::class.java).notify(id, n)
    }

    /** "✦ Plan detectado · Mañana 17:00" con Crear recordatorio / Ignorar. */
    fun showSuggestion(ctx: Context, s: Suggestion, quiet: Boolean = false) {
        val id = suggestionNotifId(s.id)
        val whenTxt = s.dueAt?.let { Fmt.dayTime(it) }
        val remind = s.dueAt?.let { if (s.remindBeforeMin > 0) "aviso a las ${Fmt.time(it - s.remindBeforeMin * 60_000L)}" else null }
        val title = listOfNotNull(s.title, whenTxt).joinToString(" · ")
        val body = listOfNotNull(s.location, remind).joinToString(" · ").ifBlank { s.summary ?: "¿Quieres que te lo recuerde?" }
        val from = when (s.origin) {
            Origin.SCREENSHOT -> "En una captura"
            else -> listOfNotNull(s.sender, s.sourceApp).joinToString(" · ").ifBlank { "En un mensaje" }
        }
        val n = Notification.Builder(ctx, if (quiet) Channels.LIVE else Channels.SUGGESTIONS)
            .setSmallIcon(R.drawable.ic_sparkle)
            .setColor(accent(ctx))
            .setContentTitle("✦ $title")
            .setContentText(body)
            .setSubText("Plan detectado")
            .setStyle(Notification.BigTextStyle().bigText("$body\n“${s.originalText.take(160)}”\n$from"))
            .setCategory(Notification.CATEGORY_RECOMMENDATION)
            .setContentIntent(
                PendingIntent.getActivity(
                    ctx, id,
                    Intent(ctx, com.appnotis.agenda.QuickConfirmActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        .putExtra(com.appnotis.agenda.QuickConfirmActivity.EXTRA_ID, s.id),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
            )
            .setAutoCancel(true)
            .addAction(Notification.Action.Builder(icon(ctx), "Crear recordatorio", action(ctx, ActionReceiver.ACTION_ACCEPT, s.id, id + 1)).build())
            .addAction(Notification.Action.Builder(icon(ctx), "Ignorar", action(ctx, ActionReceiver.ACTION_DISMISS, s.id, id + 2)).build())
            .build()
        ctx.getSystemService(NotificationManager::class.java).notify(id, n)
    }

    /** Confirmación breve tras crear desde la notificación. */
    fun showCreated(ctx: Context, s: Suggestion, task: Task) {
        val id = suggestionNotifId(s.id)
        // Canal silencioso: solo confirma, no vuelve a sonar.
        val n = Notification.Builder(ctx, Channels.LIVE)
            .setSmallIcon(R.drawable.ic_sparkle)
            .setColor(Color.parseColor("#81C995"))
            .setContentTitle("✓ Creado: ${task.title}")
            .setContentText(task.remindAt?.let { "Alarma programada para ${Fmt.dayTime(it)}" } ?: "Añadido a tu agenda")
            .setOnlyAlertOnce(true)
            .setTimeoutAfter(6_000)
            .setContentIntent(openApp(ctx, requestCode = id))
            .setAutoCancel(true)
            .build()
        ctx.getSystemService(NotificationManager::class.java).notify(id, n)
    }

    fun cancel(ctx: Context, notifId: Int) = ctx.getSystemService(NotificationManager::class.java).cancel(notifId)
}
