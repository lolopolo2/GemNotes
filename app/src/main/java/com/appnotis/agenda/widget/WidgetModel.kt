package com.appnotis.agenda.widget

import com.appnotis.agenda.data.AppState
import com.appnotis.agenda.data.Fmt
import com.appnotis.agenda.data.Origin
import com.appnotis.agenda.data.SuggestionStatus
import com.appnotis.agenda.data.Task
import com.appnotis.agenda.notify.LiveProgress
import com.appnotis.agenda.calendar.CalendarRepo
import java.time.LocalDate
import java.time.ZoneId

/**
 * Qué enseña el widget y con qué importancia. Solo lógica: no sabe nada de cómo se dibuja,
 * así los dos estilos (Refinado y Expressive) comparten lo mismo.
 *
 * En cada momento hay un único [mode], por prioridad (docs/widget/README.md):
 * código urgente > aviso importante (linterna, llamada perdida, banco, batería) > al despertar >
 * lo siguiente (tareas y eventos del calendario, por hora) > día cerrado.
 */
data class WidgetModel(
    val dateLabel: String,
    val shortDate: String,
    val done: Int,
    val total: Int,
    /** Lo que toca ahora o lo siguiente (puede ser de otro día si hoy no queda nada). */
    val focus: Item?,
    /** Lo que viene después del foco. */
    val next: List<Item>,
    val pendingPlans: Int,
    val level: Level,
    /** Lo ya hecho hoy (por hora), para la línea del día. */
    val doneToday: List<Item> = emptyList(),
    val mode: Mode = Mode.CLOSED,
    val code: Signals.Code? = null,
    /** Avisos importantes, el más urgente primero (la linterna, luego lo más reciente). */
    val alerts: List<Signals.Alert> = emptyList(),
    val morning: List<Line> = emptyList(),
    /** Resumen de la noche (al despertar). */
    val digest: com.appnotis.agenda.digest.Digest? = null,
    /** Cuánto ha estado el móvil sin usarse ("7 h"). */
    val slept: String? = null,
    /** Lo de mañana (para el día cerrado). */
    val tomorrow: List<Item> = emptyList(),
    /** Línea de contexto bajo la tarea ("Cierra a las 20:00…"): la nota de la tarea o su origen. */
    val context: String? = null,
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
        /** "en 25 min", "ahora", "hace 10 min" (solo hoy y con hora). */
        val relative: String? = null,
        /** Solo la hora ("09:00") si la tiene. */
        val time: String? = null,
        /** Si es un evento del calendario (solo lectura: sin "Hecho" ni posponer). */
        val eventId: Long? = null,
        /** Cuándo empieza (para ordenar y para saber si ya toca). */
        val at: Long? = null,
    ) {
        val isEvent get() = eventId != null
    }

    /** Una línea del resumen "Mientras dormías": inicial de la app y texto. */
    data class Line(val initial: String, val text: String)

    enum class Mode { CODE, ALERT, MORNING, NEXT, CLOSED }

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
            morning: Signals.Morning? = null,
            digest: com.appnotis.agenda.digest.Digest? = null,
            alerts: List<Signals.Alert> = emptyList(),
            torchOn: Boolean = false,
            batteryLow: Int? = null,
            events: List<CalendarRepo.Event> = emptyList(),
        ): WidgetModel {
            val zone = ZoneId.systemDefault()
            val todayDate = LocalDate.now(zone)
            val tomorrowDate = todayDate.plusDays(1)
            val today = LiveProgress.todayTasks(state.tasks)
            val pendingToday = today.filter { !it.done }
            val done = today.count { it.done }

            // Eventos del calendario: los de hoy que no han terminado (con hora) y los de todo el día.
            val timedEvents = events.filter { it.date == todayDate && !it.allDay && it.end > now }
            val allDayEvents = events.filter { it.date == todayDate && it.allDay }
            val tomorrowEvents = events.filter { it.date == tomorrowDate }

            // Primero lo de hoy con hora (tareas y eventos, por hora), luego lo de hoy sin hora.
            val timedToday = pendingToday.filter { it.dueAt != null }
            val untimedToday = pendingToday.filter { it.dueAt == null }
            // Si hoy no queda nada con hora, lo próximo de los siguientes días.
            val upcoming = state.tasks
                .filter { !it.done && it.dueAt != null && it.dueAt > now && !Fmt.isToday(it.dueAt) }
                .sortedBy { it.dueAt }
            val undated = state.tasks.filter { !it.done && it.dueAt == null && it !in untimedToday }

            val timedItems = (timedToday.map { item(it, now) } + timedEvents.map { eventItem(it, now) }).sortedBy { it.at }
            val untimedItems = untimedToday.map { item(it, now) } + allDayEvents.map { eventItem(it, now) }
            val upcomingItems = (upcoming.take(3).map { item(it, now) } + tomorrowEvents.filter { !it.allDay }.map { eventItem(it, now) })
                .sortedBy { it.at }.take(3)
            val ordered = timedItems + untimedItems + upcomingItems + undated.map { item(it, now) }
            val focus = ordered.firstOrNull()
            val focusTask = focus?.takeIf { !it.isEvent }?.let { f -> state.tasks.firstOrNull { it.id == f.id } }
            val next = ordered.drop(1).take(4)

            val due = focus?.at
            val dayIsEmpty = pendingToday.isEmpty() && timedEvents.isEmpty() && allDayEvents.isEmpty()

            // Avisos importantes: la linterna primero; luego llamadas y banco (lo de la noche ya va en el
            // resumen al despertar, así que solo lo nuevo); la batería casi agotada al final.
            val alertList = buildList {
                if (torchOn) add(Signals.Alert(Signals.Alert.Kind.TORCH, "Linterna", "La linterna está encendida", "Toca para apagarla", null, null, now, Long.MAX_VALUE))
                addAll(alerts.filter { morning == null || it.at >= morning.woke })
                batteryLow?.let {
                    add(Signals.Alert(Signals.Alert.Kind.BATTERY, "Batería al $it %", "Queda muy poca batería", "Conéctalo o activa el ahorro", null, null, now, Long.MAX_VALUE))
                }
            }

            val level = when {
                code != null || alertList.isNotEmpty() -> Level.CRITICAL
                dayIsEmpty -> Level.CALM
                due != null && Fmt.isToday(due) && due <= now + SOON_MS -> Level.SOON
                else -> Level.NORMAL
            }

            val pendingPlans = state.suggestions.filter { it.status == SuggestionStatus.PENDING }

            // Al despertar: lo que llegó mientras dormías (planes detectados) y lo primero de hoy.
            val morningLines = morning?.let { m ->
                state.suggestions
                    .filter { it.createdAt >= m.since && it.status != SuggestionStatus.DISMISSED }
                    .sortedByDescending { it.createdAt }
                    .take(3)
                    .map { Line((it.sourceApp ?: it.origin.label).take(1).uppercase(), it.summary ?: it.title) }
                    .ifEmpty {
                        listOf(Line("✓", if (pendingToday.isEmpty()) "Nada nuevo y nada pendiente hoy" else "Nada nuevo en tus mensajes")) +
                            (if (pendingToday.isNotEmpty()) listOf(Line("${pendingToday.size}", if (pendingToday.size == 1) "tarea para hoy" else "tareas para hoy")) else emptyList())
                    }
            }.orEmpty()

            val tomorrowTasks = state.tasks
                .filter { !it.done && it.dueAt != null && Fmt.date(it.dueAt) == tomorrowDate }
                .map { item(it, now) }
            val tomorrow = (tomorrowTasks + tomorrowEvents.map { eventItem(it, now) })
                .sortedBy { it.at ?: 0L }
                .take(3)
                .ifEmpty { undated.take(2).map { item(it, now) } }

            val mode = when {
                code != null -> Mode.CODE
                alertList.isNotEmpty() -> Mode.ALERT
                morning != null -> Mode.MORNING
                !dayIsEmpty -> Mode.NEXT
                else -> Mode.CLOSED
            }

            return WidgetModel(
                dateLabel = Fmt.longDate(),
                shortDate = "${weekdayShort(todayDate)} ${todayDate.dayOfMonth}",
                done = done,
                total = today.size,
                focus = focus,
                next = next,
                pendingPlans = pendingPlans.size,
                level = level,
                doneToday = today.filter { it.done }.sortedBy { it.dueAt ?: Long.MAX_VALUE }.map { item(it, now) },
                mode = mode,
                code = code,
                alerts = alertList,
                morning = morningLines,
                digest = digest?.takeIf { morning != null },
                slept = morning?.let { m -> "${(((digest?.until ?: now) - m.since) + 1_800_000) / 3_600_000} h" },
                tomorrow = tomorrow,
                context = focusTask?.let { t ->
                    t.note?.takeIf { it.isNotBlank() }
                        ?: t.sourceApp?.takeIf { t.origin == Origin.NOTIFICATION }?.let { "De un mensaje de $it" }
                },
            )
        }

        private fun weekdayShort(d: LocalDate): String =
            d.dayOfWeek.getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.forLanguageTag("es-ES"))
                .trimEnd('.').replaceFirstChar { it.uppercase() }

        /** "en 25 min", "ahora", "hace 10 min" (solo hoy y con hora). */
        private fun relative(at: Long, now: Long): String? {
            val min = (at - now) / 60_000
            return when {
                min in 0..0 -> "ahora"
                min in 1..59 -> "en $min min"
                min in 60..179 -> "en ${min / 60} h ${(min % 60).toString().padStart(2, '0')}"
                min < 0 && min > -60 -> "hace ${-min} min"
                else -> null
            }
        }

        private fun item(t: Task, now: Long) = Item(
            id = t.id,
            title = t.title,
            whenLabel = t.dueAt?.let { if (Fmt.isToday(it)) Fmt.time(it) else Fmt.dayTime(it) },
            location = t.location,
            isToday = Fmt.isToday(t.dueAt),
            overdue = !t.done && t.dueAt != null && t.dueAt < now,
            done = t.done,
            relative = t.dueAt?.takeIf { !t.done && Fmt.isToday(it) }?.let { relative(it, now) },
            time = t.dueAt?.let { Fmt.time(it) },
            at = t.dueAt,
        )

        /** Un evento del calendario como una línea más del día (nunca "se te pasó": solo deja de salir al terminar). */
        private fun eventItem(e: CalendarRepo.Event, now: Long): Item {
            val isToday = e.date == LocalDate.now(ZoneId.systemDefault())
            val running = !e.allDay && e.begin <= now && now < e.end
            return Item(
                id = "cal:${e.id}:${e.begin}",
                title = e.title,
                whenLabel = when {
                    e.allDay -> if (isToday) "Todo el día" else "Mañana · todo el día"
                    isToday -> Fmt.time(e.begin)
                    else -> Fmt.dayTime(e.begin)
                },
                location = e.location,
                isToday = isToday,
                overdue = false,
                relative = when {
                    running -> "ahora · hasta ${Fmt.time(e.end)}"
                    isToday && !e.allDay -> relative(e.begin, now)
                    else -> null
                },
                time = if (e.allDay) null else Fmt.time(e.begin),
                eventId = e.id,
                at = if (e.allDay) e.date.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli() else e.begin,
            )
        }

        /** Próximo momento en que el widget cambia solo (empieza o pasa una tarea o un evento, o cambia el día). */
        fun nextBoundary(state: AppState, now: Long = System.currentTimeMillis(), events: List<CalendarRepo.Event> = CalendarRepo.events.value): Long {
            val zone = ZoneId.systemDefault()
            val midnight = LocalDate.now(zone).plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
            val times = state.tasks.filter { !it.done && it.dueAt != null }
                .flatMap { listOf(it.dueAt!! - SOON_MS, it.dueAt) }
            val eventTimes = events.filter { !it.allDay }.flatMap { listOf(it.begin - SOON_MS, it.begin, it.end) }
            return ((times + eventTimes).filter { it > now + 30_000 } + midnight).min()
        }
    }
}
