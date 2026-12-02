package com.appnotis.agenda.data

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

    fun longDate(d: LocalDate = LocalDate.now(zone)): String =
        d.format(DateTimeFormatter.ofPattern("EEEE, d 'de' MMMM", es)).replaceFirstChar { it.uppercase() }

    fun greeting(): String {
        val h = java.time.LocalTime.now(zone).hour
        return when (h) {
            in 6..12 -> "Buenos días"
            in 13..20 -> "Buenas tardes"
            else -> "Buenas noches"
        }
    }
}
