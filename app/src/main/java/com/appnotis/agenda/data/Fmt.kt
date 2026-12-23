package com.appnotis.agenda.data

import java.time.temporal.ChronoUnit
import java.text.Normalizer
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

object Fmt {
    private val es = Locale.forLanguageTag("es-ES")
    private val zone get() = ZoneId.systemDefault()
    private val hm = DateTimeFormatter.ofPattern("HH:mm")

    fun date(ms: Long): LocalDate = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()

    fun time(ms: Long): String = Instant.ofEpochMilli(ms).atZone(zone).format(hm)

    fun isToday(ms: Long?) = ms != null && date(ms) == LocalDate.now(zone)

    /** "Hoy", "Mañana", "Viernes", "12 mar" */
    fun day(ms: Long): String {
        val d = date(ms)
        val today = LocalDate.now(zone)
        return when (d) {
            today -> "Hoy"
            today.plusDays(1) -> "Mañana"
            today.minusDays(1) -> "Ayer"
            else -> if (d.isAfter(today) && d.isBefore(today.plusDays(7)))
                d.dayOfWeek.getDisplayName(TextStyle.FULL, es).replaceFirstChar { it.uppercase() }
            else d.format(DateTimeFormatter.ofPattern("d MMM", es))
        }
    }

    fun dayTime(ms: Long) = "${day(ms)} · ${time(ms)}"

    /** Final del día (23:59): el momento de una tarea que tiene día pero no hora. */
    fun endOfDay(d: LocalDate): Long = d.atTime(23, 59).atZone(zone).toInstant().toEpochMilli()

    /** Cuándo es una tarea: "19:00", "Mañana · 19:00" o "Mañana" si no tiene hora. null si no hay nada que decir. */
    fun due(t: Task, withDay: Boolean): String? = t.dueAt?.let {
        if (t.noTime) (if (withDay) day(it) else null) else if (withDay) dayTime(it) else time(it)
    }

    /** «Es mañana», «Faltan 12 días». */
    fun left(ms: Long, today: LocalDate = LocalDate.now(zone)): String =
        ChronoUnit.DAYS.between(today, date(ms)).let { if (it <= 0) "Es hoy" else if (it == 1L) "Es mañana" else "Faltan $it días" }

    /** En minúsculas y sin tildes (la ñ se queda): para comparar textos. */
    fun plain(s: String): String =
        Normalizer.normalize(s.lowercase(es).replace('ñ', '\u0001'), Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "").replace('\u0001', 'ñ')

    fun longDate(d: LocalDate = LocalDate.now(zone)): String =
        d.format(DateTimeFormatter.ofPattern("EEEE, d 'de' MMMM", es)).replaceFirstChar { it.uppercase() }

}
