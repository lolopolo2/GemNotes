package com.appnotis.agenda.widget

import com.appnotis.agenda.data.AppState
import com.appnotis.agenda.data.Fmt
import com.appnotis.agenda.data.SuggestionStatus
import com.appnotis.agenda.data.Task
import com.appnotis.agenda.notify.LiveProgress

/**
 * Qué enseña el widget y con qué importancia. Solo lógica: no sabe nada de cómo se dibuja,
 * así se puede cambiar Glance por RemoteCompose sin tocar esto.
 */
data class WidgetModel(
    val dateLabel: String,
    val done: Int,
    val total: Int,
    /** Lo que toca ahora o lo siguiente (puede ser de otro día si hoy no queda nada). */
    val focus: Item?,
    /** Lo que viene después del foco (hoy y, si sobra sitio, sin fecha). */
    val next: List<Item>,
    val pendingPlans: Int,
    val level: Level,
    /** Lo ya hecho hoy (por hora), para la línea del día. */
    val doneToday: List<Item> = emptyList(),
) {
    data class Item(
        val id: String,
        val title: String,
        /** "18:30", "Mañana · 09:00" o null si no tiene hora. */
        val whenLabel: String?,
        val location: String?,
        val isToday: Boolean,
        /** Ya ha pasado la hora y sigue sin hacer. */
        val overdue: Boolean,
        val done: Boolean = false,
    )

    /** Cuánto debe destacar el widget. Más adelante se suman las menciones, los códigos, etc. */
    enum class Level { CALM, NORMAL, SOON, CRITICAL }

    val allDoneToday get() = total > 0 && done == total

    companion object {
        /** Una tarea "es inminente" si empieza en menos de esto. */
        private const val SOON_MS = 30 * 60_000L

        fun from(state: AppState, now: Long = System.currentTimeMillis()): WidgetModel {
            val today = LiveProgress.todayTasks(state.tasks)
            val pendingToday = today.filter { !it.done }
            val done = today.count { it.done }

            // Primero lo de hoy con hora (por hora), luego lo de hoy sin hora.
            val timedToday = pendingToday.filter { it.dueAt != null }.sortedBy { it.dueAt }
            val untimedToday = pendingToday.filter { it.dueAt == null }
            // Si hoy no queda nada con hora, lo próximo de los siguientes días.
            val upcoming = state.tasks
                .filter { !it.done && it.dueAt != null && it.dueAt > now && !Fmt.isToday(it.dueAt) }
                .sortedBy { it.dueAt }
            val undated = state.tasks.filter { !it.done && it.dueAt == null && it !in untimedToday }

            val ordered = timedToday + untimedToday + upcoming.take(3) + undated
            val focusTask = ordered.firstOrNull()
            val focus = focusTask?.let { item(it, now) }
            val next = ordered.drop(1).take(4).map { item(it, now) }

            val due = focusTask?.dueAt
            val level = when {
                pendingToday.isEmpty() -> Level.CALM
                due != null && Fmt.isToday(due) && due <= now + SOON_MS -> Level.SOON
                else -> Level.NORMAL
            }

            return WidgetModel(
                dateLabel = Fmt.longDate(),
                done = done,
                total = today.size,
                focus = focus,
                next = next,
                pendingPlans = state.suggestions.count { it.status == SuggestionStatus.PENDING },
                level = level,
                doneToday = today.filter { it.done }.sortedBy { it.dueAt ?: Long.MAX_VALUE }.map { item(it, now) },
            )
        }

        private fun item(t: Task, now: Long) = Item(
            id = t.id,
            title = t.title,
            whenLabel = t.dueAt?.let { if (Fmt.isToday(it)) Fmt.time(it) else Fmt.dayTime(it) },
            location = t.location,
            isToday = Fmt.isToday(t.dueAt),
            overdue = !t.done && t.dueAt != null && t.dueAt < now,
            done = t.done,
        )

        /** Próximo momento en que el widget cambia solo (empieza o pasa una tarea, o cambia el día). */
        fun nextBoundary(state: AppState, now: Long = System.currentTimeMillis()): Long {
            val zone = java.time.ZoneId.systemDefault()
            val midnight = java.time.LocalDate.now(zone).plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
            val times = state.tasks.filter { !it.done && it.dueAt != null }
                .flatMap { listOf(it.dueAt!! - SOON_MS, it.dueAt) }
                .filter { it > now + 30_000 }
            return (times + midnight).min()
        }
    }
}
