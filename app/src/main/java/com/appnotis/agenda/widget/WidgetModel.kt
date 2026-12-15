package com.appnotis.agenda.widget

import com.appnotis.agenda.data.AppState
import com.appnotis.agenda.data.Fmt
import com.appnotis.agenda.data.Origin
import com.appnotis.agenda.data.SuggestionStatus
import com.appnotis.agenda.data.Task
import com.appnotis.agenda.notify.LiveProgress
import java.time.LocalDate
import java.time.ZoneId

/**
 * Qué enseña el widget y con qué importancia. Solo lógica: no sabe nada de cómo se dibuja,
 * así los dos estilos (Refinado y Expressive) comparten lo mismo.
 *
 * En cada momento hay un único [mode], por prioridad (docs/widget/README.md):
 * código urgente > mención o plan > al despertar > lo siguiente > día cerrado.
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
    val mention: Mention? = null,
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
    )

    /** Mención o plan detectado en un mensaje reciente. */
    data class Mention(
        val suggestionId: String,
        /** "Te han mencionado" si el mensaje te nombra con @; si no, "Plan en un mensaje". */
        val isMention: Boolean,
        val app: String,
        val appPackage: String?,
        val from: String?,
        val text: String,
        /** "jueves 19:30" o null. */
        val plan: String?,
        val ago: String,
    )

    /** Una línea del resumen "Mientras dormías": inicial de la app y texto. */
    data class Line(val initial: String, val text: String)

    enum class Mode { CODE, MENTION, MORNING, NEXT, CLOSED }

    /** Cuánto debe destacar el widget. */
    enum class Level { CALM, NORMAL, SOON, CRITICAL }

    val allDoneToday get() = total > 0 && done == total

    companion object {
        /** Una tarea "es inminente" si empieza en menos de esto. */
        private const val SOON_MS = 30 * 60_000L
        /** Una mención o plan cuenta como reciente durante este tiempo. */
        private const val MENTION_MS = 2 * 3_600_000L

        fun from(
            state: AppState,
            now: Long = System.currentTimeMillis(),
            code: Signals.Code? = null,
            morning: Signals.Morning? = null,
            digest: com.appnotis.agenda.digest.Digest? = null,
            labelOf: (String?) -> String? = { it },
        ): WidgetModel {
            val zone = ZoneId.systemDefault()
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
                code != null -> Level.CRITICAL
                pendingToday.isEmpty() -> Level.CALM
                due != null && Fmt.isToday(due) && due <= now + SOON_MS -> Level.SOON
                else -> Level.NORMAL
            }

            val pendingPlans = state.suggestions.filter { it.status == SuggestionStatus.PENDING }

            // Mención o plan: lo más reciente que llegó por un mensaje y sigue sin revisar.
            val mention = pendingPlans
                .filter { it.origin == Origin.NOTIFICATION && now - it.createdAt in 0..MENTION_MS }
                // Al despertar, lo que llegó de noche ya sale en el resumen: solo cuenta lo nuevo.
                .filter { morning == null || it.createdAt >= morning.woke }
                .maxByOrNull { it.createdAt }
                ?.let { s ->
                    Mention(
                        suggestionId = s.id,
                        isMention = s.originalText.contains('@'),
                        app = s.sourceApp ?: "Mensaje",
                        appPackage = null,
                        from = s.sender,
                        text = s.originalText.trim().take(160),
                        plan = s.dueAt?.let { "${Fmt.day(it).lowercase()} ${Fmt.time(it)}" } ?: s.title,
                        ago = ago(now - s.createdAt),
                    )
                }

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

            val tomorrowDate = LocalDate.now(zone).plusDays(1)
            val tomorrow = state.tasks
                .filter { !it.done && it.dueAt != null && Fmt.date(it.dueAt) == tomorrowDate }
                .sortedBy { it.dueAt }
                .take(3)
                .map { item(it, now) }
                .ifEmpty { undated.take(2).map { item(it, now) } }

            val mode = when {
                code != null -> Mode.CODE
                mention != null -> Mode.MENTION
                morning != null -> Mode.MORNING
                pendingToday.isNotEmpty() -> Mode.NEXT
                else -> Mode.CLOSED
            }

            return WidgetModel(
                dateLabel = Fmt.longDate(),
                shortDate = LocalDate.now(zone).let { "${weekdayShort(it)} ${it.dayOfMonth}" },
                done = done,
                total = today.size,
                focus = focus,
                next = next,
                pendingPlans = pendingPlans.size,
                level = level,
                doneToday = today.filter { it.done }.sortedBy { it.dueAt ?: Long.MAX_VALUE }.map { item(it, now) },
                mode = mode,
                code = code,
                mention = mention,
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

        private fun ago(ms: Long): String = when {
            ms < 60_000 -> "ahora"
            ms < 3_600_000 -> "hace ${ms / 60_000} min"
            else -> "hace ${ms / 3_600_000} h"
        }

        private fun item(t: Task, now: Long) = Item(
            id = t.id,
            title = t.title,
            whenLabel = t.dueAt?.let { if (Fmt.isToday(it)) Fmt.time(it) else Fmt.dayTime(it) },
            location = t.location,
            isToday = Fmt.isToday(t.dueAt),
            overdue = !t.done && t.dueAt != null && t.dueAt < now,
            done = t.done,
            relative = t.dueAt?.takeIf { !t.done && Fmt.isToday(it) }?.let { at ->
                val min = (at - now) / 60_000
                when {
                    min in 0..0 -> "ahora"
                    min in 1..59 -> "en $min min"
                    min in 60..179 -> "en ${min / 60} h ${(min % 60).toString().padStart(2, '0')}"
                    min < 0 && min > -60 -> "hace ${-min} min"
                    else -> null
                }
            },
            time = t.dueAt?.let { Fmt.time(it) },
        )

        /** Próximo momento en que el widget cambia solo (empieza o pasa una tarea, o cambia el día). */
        fun nextBoundary(state: AppState, now: Long = System.currentTimeMillis()): Long {
            val zone = ZoneId.systemDefault()
            val midnight = LocalDate.now(zone).plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
            val times = state.tasks.filter { !it.done && it.dueAt != null }
                .flatMap { listOf(it.dueAt!! - SOON_MS, it.dueAt) }
                .filter { it > now + 30_000 }
            // Las menciones dejan de ser recientes a las 2 h.
            val mentions = state.suggestions.filter { it.status == SuggestionStatus.PENDING && it.origin == Origin.NOTIFICATION }
                .map { it.createdAt + MENTION_MS }.filter { it > now + 30_000 }
            return (times + mentions + midnight).min()
        }
    }
}
