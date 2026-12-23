package com.appnotis.agenda.widget

import com.appnotis.agenda.calendar.CalendarRepo
import com.appnotis.agenda.data.Agenda
import com.appnotis.agenda.data.AppState
import com.appnotis.agenda.data.Fmt
import com.appnotis.agenda.data.Task
import java.time.LocalDate
import java.time.ZoneId

/**
 * Qué enseña el widget y con qué importancia. Solo lógica: no sabe nada de cómo se dibuja.
 *
 * En cada momento hay un único [mode], por prioridad: código urgente > aviso importante (linterna,
 * llamada perdida, banco, batería) > lo siguiente (tareas y eventos del calendario) > día cerrado.
 */
data class WidgetModel(
    val done: Int,
    val total: Int,
    /** Lo que toca ahora o lo siguiente (puede ser de otro día si hoy no queda nada). */
    val focus: Item?,
    /** Lo que viene después del foco. */
    val next: List<Item>,
    val level: Level,
    val mode: Mode = Mode.CLOSED,
    val code: Signals.Code? = null,
    /** Avisos importantes, el más urgente primero (la linterna, luego lo más reciente). */
    val alerts: List<Signals.Alert> = emptyList(),
    /** Lo de mañana (para el día cerrado). */
    val tomorrow: List<Item> = emptyList(),
    /** Lo que tiene cuenta atrás: qué es y cuánto falta. */
    val countdowns: List<Pair<String, String>> = emptyList(),
    /** La nota de la tarea que toca. */
    val context: String? = null,
) {
    data class Item(
        val id: String,
        val title: String,
        val location: String?,
        val isToday: Boolean,
        /** Ya ha pasado su hora (o su día) y sigue sin hacer. */
        val overdue: Boolean,
        /** "en 25 min", "ahora", "hace 10 min" (solo hoy y con hora). */
        val relative: String? = null,
        /** Solo la hora ("09:00") si la tiene. */
        val time: String? = null,
        /** El día («Mañana», «Viernes») si no es hoy. */
        val day: String? = null,
        /** Si es un evento del calendario (solo lectura: sin "Hecho" ni posponer). */
        val eventId: Long? = null,
        /** Cuándo empieza (para ordenar y para saber si ya toca). null = sin fecha. */
        val at: Long? = null,
    ) {
        val isEvent get() = eventId != null
    }

    enum class Mode { CODE, ALERT, NEXT, CLOSED }

    /** Cuánto debe destacar el widget. */
    enum class Level { CALM, NORMAL, SOON, CRITICAL }

    val allDoneToday get() = total > 0 && done == total

    companion object {
        /** Una tarea "es inminente" si empieza en menos de esto. */
        private const val SOON_MS = 30 * 60_000L

        fun from(
            state: AppState,
            now: Long = System.currentTimeMillis(),
            code: Signals.Code? = null,
            alerts: List<Signals.Alert> = emptyList(),
            torchOn: Boolean = false,
            batteryLow: Int? = null,
            events: List<CalendarRepo.Event> = emptyList(),
        ): WidgetModel {
            val todayDate = LocalDate.now()
            val tomorrowDate = todayDate.plusDays(1)
            val today = Agenda.today(state.tasks)
            val pendingToday = today.filter { !it.done }
            val done = today.count { it.done }

            // Los eventos con hora de hoy que no han terminado (los de todo el día van aparte).
            val timedEvents = events.filter { it.date == todayDate && !it.allDay && it.end > now }
            val tomorrowEvents = events.filter { it.date == tomorrowDate }

            // Primero lo de hoy con hora, luego lo de hoy sin hora, lo atrasado, lo que no tiene fecha y lo de otros días.
            val timed = (pendingToday.filter { !it.noTime }.map { item(it, now) } + timedEvents.map { eventItem(it, now) }).sortedBy { it.at }
            val untimed = pendingToday.filter { it.noTime }.map { item(it, now) }
            val overdue = Agenda.overdue(state.tasks).map { item(it, now) }
            val undated = Agenda.undated(state.tasks).map { item(it, now) }
            val upcoming = (
                state.tasks.filter { !it.done && it.dueAt != null && it.dueAt > now && !Fmt.isToday(it.dueAt) }.map { item(it, now) } +
                    tomorrowEvents.filter { !it.allDay }.map { eventItem(it, now) }
                ).sortedBy { it.at }.take(3)
            // Lo próximo delante: lo de hoy que se pasó hace más de una hora ya no tapa lo que viene.
            val (passed, coming) = timed.partition { it.overdue && it.at!! < now - 60 * 60_000L }
            val ordered = coming + passed + untimed + overdue + undated + upcoming
            val focus = ordered.firstOrNull()
            val nothingLeft = timed.isEmpty() && untimed.isEmpty() && overdue.isEmpty() && undated.isEmpty()

            // Avisos importantes: la linterna primero; luego llamadas y banco; la batería casi agotada al final.
            val alertList = buildList {
                if (torchOn) add(Signals.Alert(Signals.Alert.Kind.TORCH, "Linterna", "La linterna está encendida", "Toca para apagarla", null, null, now, Long.MAX_VALUE))
                addAll(alerts)
                batteryLow?.let {
                    add(Signals.Alert(Signals.Alert.Kind.BATTERY, "Batería al $it %", "Queda muy poca batería", "Conéctalo o activa el ahorro", null, null, now, Long.MAX_VALUE))
                }
            }

            val soon = focus != null && focus.isToday && focus.time != null && focus.at != null && focus.at <= now + SOON_MS
            return WidgetModel(
                done = done,
                total = today.size,
                focus = focus,
                next = ordered.drop(1).take(10),
                level = when {
                    code != null || alertList.isNotEmpty() -> Level.CRITICAL
                    nothingLeft -> Level.CALM
                    soon -> Level.SOON
                    else -> Level.NORMAL
                },
                mode = when {
                    code != null -> Mode.CODE
                    alertList.isNotEmpty() -> Mode.ALERT
                    !nothingLeft -> Mode.NEXT
                    else -> Mode.CLOSED
                },
                code = code,
                alerts = alertList,
                tomorrow = (
                    state.tasks.filter { !it.done && it.dueAt != null && Fmt.date(it.dueAt) == tomorrowDate }.map { item(it, now) } +
                        tomorrowEvents.filter { !it.allDay }.map { eventItem(it, now) }
                    ).sortedBy { it.at ?: 0L }.take(3),
                countdowns = Agenda.countdowns(state.tasks).take(2).map { it.title to Fmt.left(it.dueAt!!) },
                context = focus?.takeIf { !it.isEvent }?.let { f -> state.tasks.firstOrNull { it.id == f.id }?.note?.takeIf { it.isNotBlank() } },
            )
        }

        /** "en 25 min", "ahora", "hace 10 min". */
        private fun relative(at: Long, now: Long): String? {
            val min = Math.floorDiv(at - now, 60_000L)
            return when {
                min == 0L -> "ahora"
                min in 1..59 -> "en $min min"
                min in 60..179 -> "en ${min / 60} h ${(min % 60).toString().padStart(2, '0')}"
                min < 0 && min > -60 -> "hace ${-min} min"
                else -> null
            }
        }

        private fun item(t: Task, now: Long) = Item(
            id = t.id,
            title = t.title,
            location = t.location,
            isToday = Fmt.isToday(t.dueAt),
            overdue = !t.done && t.dueAt != null && t.dueAt < now,
            relative = t.dueAt?.takeIf { !t.noTime && Fmt.isToday(it) }?.let { relative(it, now) },
            time = t.dueAt?.takeIf { !t.noTime }?.let { Fmt.time(it) },
            day = t.dueAt?.takeIf { !Fmt.isToday(it) }?.let { Fmt.day(it) },
            at = t.dueAt,
        )

        /** Un evento del calendario como una línea más del día (nunca "se te pasó": solo deja de salir al terminar). */
        private fun eventItem(e: CalendarRepo.Event, now: Long): Item {
            val isToday = e.date == LocalDate.now()
            val running = !e.allDay && e.begin <= now && now < e.end
            return Item(
                id = "cal:${e.id}:${e.begin}",
                title = e.title,
                location = e.location,
                isToday = isToday,
                overdue = false,
                relative = when {
                    running -> "ahora · hasta ${Fmt.time(e.end)}"
                    isToday && !e.allDay -> relative(e.begin, now)
                    else -> null
                },
                time = if (e.allDay) null else Fmt.time(e.begin),
                day = if (isToday) null else Fmt.day(e.date.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()),
                eventId = e.id,
                at = if (e.allDay) e.date.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli() else e.begin,
            )
        }

        /** Próximo momento en que el widget cambia solo (empieza o pasa una tarea o un evento, o cambia el día). */
        fun nextBoundary(state: AppState, now: Long = System.currentTimeMillis(), events: List<CalendarRepo.Event> = CalendarRepo.events.value): Long {
            val midnight = LocalDate.now().plusDays(1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
            val times = state.tasks.filter { !it.done && it.dueAt != null && !it.noTime }.flatMap { listOf(it.dueAt!! - SOON_MS, it.dueAt) }
            val eventTimes = events.filter { !it.allDay }.flatMap { listOf(it.begin - SOON_MS, it.begin, it.end) }
            return ((times + eventTimes).filter { it > now + 30_000 } + midnight).min()
        }
    }
}
