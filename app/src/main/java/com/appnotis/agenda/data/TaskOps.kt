package com.appnotis.agenda.data

import android.content.Context
import com.appnotis.agenda.AppNotisApp
import com.appnotis.agenda.ai.TaskDraft
import com.appnotis.agenda.calendar.CalendarWriter
import com.appnotis.agenda.notify.Notifier
import com.appnotis.agenda.notify.ReminderScheduler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.ZoneId

/**
 * "La IA propone; el código ejecuta": todas las acciones reales (guardar, programar alarmas,
 * apuntar en el calendario) pasan por aquí.
 */
object TaskOps {
    private val store get() = AppNotisApp.store

    suspend fun create(ctx: Context, d: TaskDraft, origin: Origin, sourceText: String? = null): Task {
        val task = Task(
            title = d.title, dueAt = d.dueAt, noTime = d.noTime, remindBeforeMin = d.remindBeforeMin,
            location = d.location, alarm = d.alarm, repeat = d.repeat, countdown = d.countdown, origin = origin, sourceText = sourceText,
        )
        store.upsertTask(task)
        ReminderScheduler.schedule(ctx, task)
        val wants = d.calendar || (store.current.settings.calendarAlways && task.dueAt != null)
        return if (wants) setInCalendar(ctx, task.id, true) ?: task else task
    }

    /** Guarda los cambios de una tarea; si está en el calendario, su evento cambia con ella. */
    suspend fun save(ctx: Context, task: Task) {
        val ev = task.calendarEventId
        val synced = when {
            ev == null || task.done -> task
            // Se quedó sin fecha: en un calendario ya no tiene sitio.
            task.dueAt == null -> { withContext(Dispatchers.IO) { CalendarWriter.delete(ctx, ev) }; task.copy(calendarEventId = null) }
            else -> task.copy(calendarEventId = withContext(Dispatchers.IO) { CalendarWriter.upsert(ctx, task) } ?: ev)
        }
        store.upsertTask(synced)
        ReminderScheduler.schedule(ctx, synced)
    }

    /**
     * Pone o quita la tarea de Google Calendar. Si no tenía fecha, se apunta en el día de hoy.
     * Devuelve la tarea ya cambiada, o null si no se ha podido (sin permiso o sin calendario).
     */
    suspend fun setInCalendar(ctx: Context, id: String, on: Boolean): Task? {
        val t = store.task(id) ?: return null
        val updated = if (on) {
            val dated = if (t.dueAt == null) t.copy(dueAt = Fmt.endOfDay(LocalDate.now()), noTime = true) else t
            val ev = withContext(Dispatchers.IO) { CalendarWriter.upsert(ctx, dated) } ?: return null
            dated.copy(calendarEventId = ev)
        } else {
            t.calendarEventId?.let { withContext(Dispatchers.IO) { CalendarWriter.delete(ctx, it) } }
            t.copy(calendarEventId = null)
        }
        store.upsertTask(updated)
        ReminderScheduler.schedule(ctx, updated)
        return updated
    }

    suspend fun setDone(ctx: Context, id: String, done: Boolean) {
        val before = store.task(id) ?: return
        if (before.done == done) return
        store.setDone(id, done)
        Notifier.cancel(ctx, Notifier.taskNotifId(id))
        val t = store.task(id) ?: return
        if (done) ReminderScheduler.cancel(ctx, id) else ReminderScheduler.schedule(ctx, t)
        // Las que se repiten: al hacerla nace la siguiente; al deshacerlo, se quita.
        val next = nextOf(t) ?: return
        if (done) {
            if (store.task(next.id) == null) { store.upsertTask(next); ReminderScheduler.schedule(ctx, next) }
        } else store.task(next.id)?.takeIf { !it.done }?.let {
            ReminderScheduler.cancel(ctx, it.id)
            store.deleteTask(it.id)
        }
    }

    /** La próxima vez que toca una tarea que se repite (siempre a partir de hoy, aunque fuera atrasada). */
    private fun nextOf(t: Task): Task? {
        val rep = t.repeat ?: return null
        val due = t.dueAt ?: return null
        val zone = ZoneId.systemDefault()
        val at = java.time.Instant.ofEpochMilli(due).atZone(zone)
        val today = LocalDate.now(zone)
        var d = rep.next(at.toLocalDate())
        while (d.isBefore(today) || (d == today && !t.noTime && at.toLocalTime().isBefore(java.time.LocalTime.now(zone)))) d = rep.next(d)
        return t.copy(
            id = "${t.id.substringBefore('~')}~${d.toEpochDay()}",
            dueAt = d.atTime(at.toLocalTime()).atZone(zone).toInstant().toEpochMilli(),
            done = false, doneAt = null, snoozedUntil = null, createdAt = System.currentTimeMillis(),
        )
    }

    suspend fun snooze(ctx: Context, id: String) {
        val minutes = store.current.settings.snoozeMinutes
        val t = store.task(id) ?: return
        val updated = t.copy(snoozedUntil = System.currentTimeMillis() + minutes * 60_000L)
        store.upsertTask(updated)
        Notifier.cancel(ctx, Notifier.taskNotifId(id))
        ReminderScheduler.schedule(ctx, updated)
    }

    /** Mueve la tarea: "15m" o "1h" desde ahora (o desde su hora si aún no ha llegado), "tomorrow" a mañana a la misma hora. */
    suspend fun postpone(ctx: Context, id: String, how: String) {
        val t = store.task(id) ?: return
        val now = System.currentTimeMillis()
        // Sin hora, «+1 h» cuenta desde ahora mismo.
        val base = maxOf(t.dueAt?.takeIf { !t.noTime } ?: now, now)
        val zone = ZoneId.systemDefault()
        val updated = when (how) {
            "15m" -> t.copy(dueAt = base + 15 * 60_000L, noTime = false)
            "1h" -> t.copy(dueAt = base + 60 * 60_000L, noTime = false)
            else -> {
                val day = LocalDate.now(zone).plusDays(1)
                if (t.dueAt == null || t.noTime) t.copy(dueAt = Fmt.endOfDay(day), noTime = true)
                else {
                    val time = java.time.Instant.ofEpochMilli(t.dueAt).atZone(zone).toLocalTime()
                    t.copy(dueAt = day.atTime(time).atZone(zone).toInstant().toEpochMilli())
                }
            }
        }
        Notifier.cancel(ctx, Notifier.taskNotifId(id))
        save(ctx, updated.copy(snoozedUntil = null))
    }

    /** Borra la tarea. Si estaba pendiente y en el calendario, también su evento. */
    suspend fun delete(ctx: Context, id: String) {
        ReminderScheduler.cancel(ctx, id)
        Notifier.cancel(ctx, Notifier.taskNotifId(id))
        store.task(id)?.takeIf { !it.done }?.calendarEventId?.let { withContext(Dispatchers.IO) { CalendarWriter.delete(ctx, it) } }
        store.deleteTask(id)
    }

    /** Borra de golpe: completadas (done = true), pendientes (false) o todas (null). Devuelve cuántas. */
    suspend fun deleteMany(ctx: Context, done: Boolean?): Int {
        val victims = store.current.tasks.filter { done == null || it.done == done }
        victims.forEach { delete(ctx, it.id) }
        return victims.size
    }
}
