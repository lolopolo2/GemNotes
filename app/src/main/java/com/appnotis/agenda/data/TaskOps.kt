package com.appnotis.agenda.data

import android.content.Context
import com.appnotis.agenda.AppNotisApp
import com.appnotis.agenda.ai.TaskDraft
import com.appnotis.agenda.notify.LiveProgress
import com.appnotis.agenda.notify.Notifier
import com.appnotis.agenda.notify.ReminderScheduler

/**
 * "La IA propone; el código ejecuta": todas las acciones reales (guardar, programar
 * alarmas, Live Update) pasan por aquí.
 */
object TaskOps {
    private val store get() = AppNotisApp.store

    suspend fun create(ctx: Context, draft: TaskDraft, origin: Origin, sourceApp: String? = null, sourceText: String? = null): Task {
        val task = Task(
            title = draft.title,
            dueAt = draft.dueAt,
            remindBeforeMin = draft.remindBeforeMin,
            location = draft.location,
            alarm = draft.alarm,
            origin = origin,
            sourceApp = sourceApp,
            sourceText = sourceText,
        )
        store.upsertTask(task)
        ReminderScheduler.schedule(ctx, task)
        return task
    }

    suspend fun save(ctx: Context, task: Task) {
        store.upsertTask(task)
        ReminderScheduler.schedule(ctx, task)
    }

    suspend fun setDone(ctx: Context, id: String, done: Boolean) {
        store.setDone(id, done)
        Notifier.cancel(ctx, Notifier.taskNotifId(id))
        val t = store.task(id) ?: return
        if (done) ReminderScheduler.cancel(ctx, id) else ReminderScheduler.schedule(ctx, t)
        // Cada vez que completas algo, la barra en vivo enseña lo que queda.
        if (Fmt.isToday(t.dueAt) || t.dueAt == null) LiveProgress.show(ctx, focusTaskId = if (done) id else null)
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
        val base = maxOf(t.dueAt ?: now, now)
        val zone = java.time.ZoneId.systemDefault()
        val to = when (how) {
            "15m" -> base + 15 * 60_000L
            "1h" -> base + 60 * 60_000L
            else -> {
                val time = t.dueAt?.let { java.time.Instant.ofEpochMilli(it).atZone(zone).toLocalTime() } ?: java.time.LocalTime.of(9, 0)
                java.time.LocalDate.now(zone).plusDays(1).atTime(time).atZone(zone).toInstant().toEpochMilli()
            }
        }
        val updated = t.copy(dueAt = to, snoozedUntil = null)
        store.upsertTask(updated)
        Notifier.cancel(ctx, Notifier.taskNotifId(id))
        ReminderScheduler.schedule(ctx, updated)
        if (Fmt.isToday(t.dueAt) || Fmt.isToday(to)) LiveProgress.show(ctx)
    }

    suspend fun delete(ctx: Context, id: String) {
        ReminderScheduler.cancel(ctx, id)
        Notifier.cancel(ctx, Notifier.taskNotifId(id))
        store.deleteTask(id)
    }

    /** Borra de golpe: completadas (done = true), pendientes (false) o todas (null). Devuelve cuántas. */
    suspend fun deleteMany(ctx: Context, done: Boolean?): Int {
        val victims = store.current.tasks.filter { done == null || it.done == done }
        victims.forEach {
            ReminderScheduler.cancel(ctx, it.id)
            Notifier.cancel(ctx, Notifier.taskNotifId(it.id))
        }
        val ids = victims.map { it.id }.toSet()
        store.update { st -> st.copy(tasks = st.tasks.filterNot { it.id in ids }) }
        return ids.size
    }

    suspend fun acceptSuggestion(ctx: Context, id: String, fromNotification: Boolean = false, edited: TaskDraft? = null): Task? {
        val s = store.suggestion(id) ?: return null
        if (s.status == SuggestionStatus.ACCEPTED) return null
        val draft = edited ?: TaskDraft(s.title, s.dueAt, s.remindBeforeMin, s.location)
        val task = create(ctx, draft, s.origin, s.sourceApp, s.originalText)
        store.setSuggestionStatus(id, SuggestionStatus.ACCEPTED)
        if (fromNotification) Notifier.showCreated(ctx, s, task) else Notifier.cancel(ctx, Notifier.suggestionNotifId(id))
        return task
    }

    suspend fun dismissSuggestion(ctx: Context, id: String) {
        store.setSuggestionStatus(id, SuggestionStatus.DISMISSED)
        Notifier.cancel(ctx, Notifier.suggestionNotifId(id))
    }
}
