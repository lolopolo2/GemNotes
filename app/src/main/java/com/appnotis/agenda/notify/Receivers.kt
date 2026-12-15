package com.appnotis.agenda.notify

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.appnotis.agenda.AppNotisApp
import com.appnotis.agenda.data.Task
import com.appnotis.agenda.data.TaskOps
import kotlinx.coroutines.launch

private fun BroadcastReceiver.async(block: suspend () -> Unit) {
    val pending = goAsync()
    AppNotisApp.scope.launch {
        try { block() } finally { pending.finish() }
    }
}

/** Salta a la hora del recordatorio. */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getStringExtra(ReminderScheduler.EXTRA_TASK_ID) ?: return
        val ctx = context.applicationContext
        async {
            val store = AppNotisApp.store
            val task = store.task(id) ?: return@async
            if (task.done) return@async
            val settings = store.current.settings
            val canFull = runCatching { ctx.getSystemService(android.app.NotificationManager::class.java).canUseFullScreenIntent() }.getOrDefault(false)
            if ((task.alarm ?: settings.alarmByDefault) && canFull) Notifier.showAlarm(ctx, task, settings.snoozeMinutes)
            else Notifier.showReminder(ctx, task, settings.snoozeMinutes)
            LiveProgress.show(ctx, focusTaskId = task.id)
        }
    }
}

/** Botones de las notificaciones. */
class ActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getStringExtra(EXTRA_ID) ?: return
        val ctx = context.applicationContext
        async {
            when (intent.action) {
                ACTION_DONE -> { com.appnotis.agenda.AlarmActivity.dismiss(id); TaskOps.setDone(ctx, id, true); Notifier.cancelDigest(ctx) }
                ACTION_SNOOZE -> { com.appnotis.agenda.AlarmActivity.dismiss(id); TaskOps.snooze(ctx, id) }
                ACTION_ACCEPT -> TaskOps.acceptSuggestion(ctx, id, fromNotification = true)
                ACTION_DISMISS -> TaskOps.dismissSuggestion(ctx, id)
            }
        }
    }

    companion object {
        const val EXTRA_ID = "id"
        const val ACTION_DONE = "com.appnotis.agenda.DONE"
        const val ACTION_SNOOZE = "com.appnotis.agenda.SNOOZE"
        const val ACTION_ACCEPT = "com.appnotis.agenda.ACCEPT"
        const val ACTION_DISMISS = "com.appnotis.agenda.DISMISS"
    }
}

/** Tras reiniciar el móvil hay que volver a programar las alarmas. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val ctx = context.applicationContext
        async {
            val tasks: List<Task> = AppNotisApp.store.current.tasks
            ReminderScheduler.rescheduleAll(ctx, tasks)
            LiveScheduler.ensure(ctx)
        }
    }
}
