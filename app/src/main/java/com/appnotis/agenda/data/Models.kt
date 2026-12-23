package com.appnotis.agenda.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.util.UUID

/** De dónde salió una tarea. (NOTIFICATION y SCREENSHOT solo quedan en tareas antiguas.) */
@Serializable
enum class Origin(val label: String) {
    MANUAL("Escrito por ti"),
    VOICE("Dictado por ti"),
    SHARE("Compartido contigo"),
    NOTIFICATION("De un mensaje"),
    SCREENSHOT("De una captura"),
}

/** Cada cuánto se repite una tarea. Al marcarla como hecha se crea sola la siguiente. */
@Serializable
enum class Repeat(val label: String) {
    DAILY("Cada día"),
    WEEKDAYS("De lunes a viernes"),
    WEEKLY("Cada semana"),
    MONTHLY("Cada mes"),
    YEARLY("Cada año");

    /** El primer día después de [d] en que vuelve a tocar. */
    fun next(d: LocalDate): LocalDate = when (this) {
        DAILY -> d.plusDays(1)
        WEEKDAYS -> firstWeekday(d.plusDays(1))
        WEEKLY -> d.plusWeeks(1)
        MONTHLY -> d.plusMonths(1)
        YEARLY -> d.plusYears(1)
    }

    companion object {
        fun firstWeekday(d: LocalDate): LocalDate = when (d.dayOfWeek) {
            DayOfWeek.SATURDAY -> d.plusDays(2)
            DayOfWeek.SUNDAY -> d.plusDays(1)
            else -> d
        }
    }
}

@Serializable
data class Task(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val note: String? = null,
    /** Momento de la tarea (epoch ms). null = sin fecha: sale siempre hasta que la hagas. */
    val dueAt: Long? = null,
    /** Tiene día pero no hora: [dueAt] es el final de ese día (así no cuenta como atrasada hasta mañana). */
    val noTime: Boolean = false,
    /** Minutos de antelación con los que avisar. */
    val remindBeforeMin: Int = 0,
    val location: String? = null,
    val origin: Origin = Origin.MANUAL,
    val sourceApp: String? = null,
    val sourceText: String? = null,
    val done: Boolean = false,
    val doneAt: Long? = null,
    val snoozedUntil: Long? = null,
    /** true = alarma a pantalla completa; false = notificación; null = lo que digan los ajustes. */
    val alarm: Boolean? = null,
    val repeat: Repeat? = null,
    /** El evento de Google Calendar que Ango creó para esta tarea (null = no está en el calendario). */
    val calendarEventId: Long? = null,
    /** Cuenta atrás: Hoy y el widget dicen cuántos días faltan. */
    val countdown: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
) {
    /** Instante en el que debe sonar el aviso. Sin hora: a las 9:00 de su día. */
    val remindAt: Long?
        get() = snoozedUntil ?: dueAt?.let {
            if (noTime) Fmt.date(it).atTime(MORNING).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
            else it - remindBeforeMin * 60_000L
        }

    companion object {
        val MORNING: LocalTime = LocalTime.of(9, 0)
    }
}

@Serializable
data class Settings(
    /** Si tienes algo sin hacer y no has usado la app en estas horas, te lo recuerda (0 = nunca). */
    @SerialName("liveEveryHours") val nudgeEveryHours: Int = 2,
    val snoozeMinutes: Int = 10,
    /** Si quitas un aviso sin marcar «Hecho», vuelve a avisar pasados estos minutos (0 = nunca; hasta 3 veces). */
    val renotifyMin: Int = 30,
    /** Paleta de acento: "system" (Material You), "azul", "lavanda", "verde", "rosa", "ambar". */
    val themeColor: String = "system",
    /** Avisar como alarma a pantalla completa en lugar de notificación (por defecto en tareas nuevas). */
    val alarmByDefault: Boolean = false,
    /** Enseñar en el widget los códigos de verificación del correo y del banco (solo en memoria, caducan solos). */
    val codesInWidget: Boolean = true,
    /** También los códigos que llegan por SMS. Apagado: la app de mensajes no se lee. */
    val smsCodes: Boolean = false,
    /** Enseñar en el widget avisos importantes: llamadas perdidas, el banco, la linterna encendida, batería muy baja. */
    val alertsInWidget: Boolean = true,
    /** Diseño del widget: "pildora", "an" u "hoja" (ver WidgetStyle). */
    val widgetStyle: String = "pildora",
    /** Las tarjetas del widget se estiran y rebotan (Remote Compose, en pruebas). */
    val widgetElastic: Boolean = false,
    /** Leer en local los eventos del calendario del móvil. Necesita READ_CALENDAR. */
    val calendar: Boolean = false,
    /** Apuntar también en Google Calendar todo lo nuevo que tenga fecha. Necesita WRITE_CALENDAR. */
    val calendarAlways: Boolean = false,
    /** Enseñar el tiempo en el widget. Usa internet: apagado hasta que lo activas y eliges tu zona. */
    val weather: Boolean = false,
    val weatherPlace: String? = null,
    val weatherLat: Double? = null,
    val weatherLon: Double? = null,
    /** Enseñar en el widget los paquetes que dicen los avisos de tiendas y empresas de reparto. */
    val parcels: Boolean = true,
    /** Enseñar en el widget los cumpleaños y festivos de tu calendario. */
    val celebrations: Boolean = true,
    /** En qué calendario se apunta (null = el principal de tu cuenta de Google). */
    val calendarId: Long? = null,
)

@Serializable
data class AppState(
    val tasks: List<Task> = emptyList(),
    val settings: Settings = Settings(),
)

/** Los grupos en que se reparten las tareas: hoy, atrasadas y sin fecha. */
object Agenda {
    /** Lo de hoy (hecho o no), por hora; lo que no tiene hora, al final. */
    fun today(tasks: List<Task>): List<Task> =
        tasks.filter { Fmt.isToday(it.dueAt) || (it.dueAt == null && it.done && Fmt.isToday(it.doneAt)) }
            .sortedWith(compareBy<Task>({ it.dueAt ?: Long.MAX_VALUE }, { it.createdAt }))

    /** Lo que se quedó sin hacer en días anteriores. */
    fun overdue(tasks: List<Task>): List<Task> {
        val today = LocalDate.now()
        return tasks.filter { !it.done && it.dueAt != null && Fmt.date(it.dueAt).isBefore(today) }.sortedBy { it.dueAt }
    }

    fun undated(tasks: List<Task>): List<Task> =
        tasks.filter { !it.done && it.dueAt == null }.sortedByDescending { it.createdAt }

    /** Las tareas de un día cualquiera, por hora; las que no tienen hora, al final. */
    fun onDay(tasks: List<Task>, day: LocalDate): List<Task> =
        if (day == LocalDate.now()) today(tasks)
        else tasks.filter { it.dueAt != null && Fmt.date(it.dueAt) == day }.sortedWith(compareBy({ it.dueAt }, { it.createdAt }))

    /**
     * Las próximas veces de las tareas que se repiten: aún no existen (nacen al hacer la anterior), pero la
     * agenda las enseña en su día. Las que están en Google Calendar ya las trae el calendario.
     */
    fun repeatsOn(tasks: List<Task>, day: LocalDate): List<Task> = tasks.filter { t ->
        val first = t.dueAt?.let(Fmt::date)
        t.repeat != null && !t.done && t.calendarEventId == null && first != null && day > first && when (t.repeat) {
            Repeat.DAILY -> true
            Repeat.WEEKDAYS -> day.dayOfWeek < DayOfWeek.SATURDAY
            Repeat.WEEKLY -> day.dayOfWeek == first.dayOfWeek
            Repeat.MONTHLY -> day.dayOfMonth == minOf(first.dayOfMonth, day.lengthOfMonth())
            Repeat.YEARLY -> day.month == first.month && day.dayOfMonth == minOf(first.dayOfMonth, day.lengthOfMonth())
        }
    }

    /** Lo que tiene cuenta atrás y aún no ha llegado, lo más cercano primero. */
    fun countdowns(tasks: List<Task>, today: LocalDate = LocalDate.now()): List<Task> =
        tasks.filter { it.countdown && !it.done && it.dueAt != null && Fmt.date(it.dueAt).isAfter(today) }.sortedBy { it.dueAt }

    /**
     * Busca por título, nota, lugar o texto original, sin mirar mayúsculas ni tildes. Tienen que estar todas las
     * palabras, en cualquier orden. Primero lo pendiente (lo más cercano antes) y luego lo hecho (lo último antes).
     */
    fun search(tasks: List<Task>, query: String): List<Task> {
        val words = Fmt.plain(query).split(' ').filter { it.isNotBlank() }
        if (words.isEmpty()) return emptyList()
        val (done, open) = tasks.filter { t ->
            val text = Fmt.plain(listOfNotNull(t.title, t.note, t.location, t.sourceText).joinToString(" "))
            words.all { it in text }
        }.partition { it.done }
        return open.sortedBy { it.dueAt ?: Long.MAX_VALUE } + done.sortedByDescending { it.doneAt ?: it.dueAt ?: 0 }
    }

    /** Todo lo que espera algo de ti ahora: atrasado, de hoy y sin fecha. */
    fun open(tasks: List<Task>): List<Task> = overdue(tasks) + today(tasks).filter { !it.done } + undated(tasks)
}
