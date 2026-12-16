package com.appnotis.agenda.notify

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.appnotis.agenda.data.Task

object ReminderScheduler {
    const val EXTRA_TASK_ID = "task_id"
    const val EXTRA_AGAIN = "again"
    /** Cuántas veces vuelve a avisar como mucho si quitas el aviso sin hacer la tarea. */
    const val MAX_AGAIN = 3
    private const val PREFS = "renotify"

    private fun pending(ctx: Context, taskId: String, flags: Int): PendingIntent? =
        PendingIntent.getBroadcast(
            ctx,
            taskId.hashCode(),
            Intent(ctx, ReminderReceiver::class.java).putExtra(EXTRA_TASK_ID, taskId).setAction("remind:$taskId"),
            flags or PendingIntent.FLAG_IMMUTABLE,
        )

    private fun againPending(ctx: Context, taskId: String, flags: Int): PendingIntent? =
        PendingIntent.getBroadcast(
            ctx,
            taskId.hashCode(),
            Intent(ctx, ReminderReceiver::class.java).putExtra(EXTRA_TASK_ID, taskId).putExtra(EXTRA_AGAIN, true).setAction("again:$taskId"),
            flags or PendingIntent.FLAG_IMMUTABLE,
        )

    private fun setAt(ctx: Context, at: Long, pi: PendingIntent) {
        val am = ctx.getSystemService(AlarmManager::class.java)
        if (am.canScheduleExactAlarms()) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
    }

    /** Programa (o reprograma) la alarma exacta de una tarea. */
    fun schedule(ctx: Context, task: Task) {
        cancel(ctx, task.id)
        val at = task.remindAt ?: return
        if (task.done || at <= System.currentTimeMillis()) return
        val pi = pending(ctx, task.id, PendingIntent.FLAG_UPDATE_CURRENT) ?: return
        setAt(ctx, at, pi)
    }

    /** Vuelve a mirar dentro de [minutes] si la tarea sigue sin hacer y el aviso ya no está a la vista. */
    fun scheduleAgain(ctx: Context, taskId: String, minutes: Int) {
        if (minutes <= 0) return
        val pi = againPending(ctx, taskId, PendingIntent.FLAG_UPDATE_CURRENT) ?: return
        setAt(ctx, System.currentTimeMillis() + minutes * 60_000L, pi)
    }

    fun againCount(ctx: Context, taskId: String): Int =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt(taskId, 0)

    fun setAgainCount(ctx: Context, taskId: String, n: Int) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().apply { if (n <= 0) remove(taskId) else putInt(taskId, n) }.apply()
    }

    /** Quita la alarma de la tarea y también los avisos repetidos pendientes. */
    fun cancel(ctx: Context, taskId: String) {
        val am = ctx.getSystemService(AlarmManager::class.java)
        listOfNotNull(pending(ctx, taskId, PendingIntent.FLAG_NO_CREATE), againPending(ctx, taskId, PendingIntent.FLAG_NO_CREATE))
            .forEach { am.cancel(it); it.cancel() }
        setAgainCount(ctx, taskId, 0)
    }

    fun rescheduleAll(ctx: Context, tasks: List<Task>) {
        tasks.forEach { schedule(ctx, it) }
    }
}
