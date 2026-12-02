package com.appnotis.agenda.notify

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.appnotis.agenda.data.Task

object ReminderScheduler {
    const val EXTRA_TASK_ID = "task_id"

    private fun pending(ctx: Context, taskId: String, flags: Int): PendingIntent? =
        PendingIntent.getBroadcast(
            ctx,
            taskId.hashCode(),
            Intent(ctx, ReminderReceiver::class.java).putExtra(EXTRA_TASK_ID, taskId).setAction("remind:$taskId"),
            flags or PendingIntent.FLAG_IMMUTABLE,
        )

    /** Programa (o reprograma) la alarma exacta de una tarea. */
    fun schedule(ctx: Context, task: Task) {
        cancel(ctx, task.id)
        val at = task.remindAt ?: return
        if (task.done || at <= System.currentTimeMillis()) return
        val am = ctx.getSystemService(AlarmManager::class.java)
        val pi = pending(ctx, task.id, PendingIntent.FLAG_UPDATE_CURRENT) ?: return
        if (am.canScheduleExactAlarms()) {
            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        } else {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        }
    }

    fun cancel(ctx: Context, taskId: String) {
        val pi = pending(ctx, taskId, PendingIntent.FLAG_NO_CREATE) ?: return
        ctx.getSystemService(AlarmManager::class.java).cancel(pi)
        pi.cancel()
    }

    fun rescheduleAll(ctx: Context, tasks: List<Task>) {
        tasks.forEach { schedule(ctx, it) }
    }
}
