package com.appnotis.agenda

import com.appnotis.agenda.data.Agenda
import com.appnotis.agenda.data.AppState
import com.appnotis.agenda.data.Fmt
import com.appnotis.agenda.data.Task
import com.appnotis.agenda.widget.WidgetModel
import com.appnotis.agenda.widget.widgetContent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** Buscar y la cuenta atrás. */
class AgendaTest {
    private val today = LocalDate.now()
    private fun day(plus: Long) = Fmt.endOfDay(today.plusDays(plus))
    private val tasks = listOf(
        Task(id = "sin", title = "Renovar el pasaporte"),
        Task(id = "lejos", title = "Viaje a París", dueAt = day(12), noTime = true, countdown = true),
        Task(id = "cerca", title = "Examen de inglés", location = "Aula de París", dueAt = day(1), noTime = true, countdown = true),
        Task(id = "hecha", title = "Billetes para paris", done = true, doneAt = 5),
        Task(id = "ultima", title = "Comprar guía", note = "la de PARÍS", done = true, doneAt = 9),
        Task(id = "moño", title = "Recoger el moño"),
    )

    @Test fun buscaSinTildesNiMayusculas() {
        assertEquals(listOf("cerca", "lejos", "ultima", "hecha"), Agenda.search(tasks, "paris").map { it.id })
        assertEquals(listOf("lejos"), Agenda.search(tasks, " PARIS viaje ").map { it.id })
        assertEquals("la ñ no es una n", emptyList<String>(), Agenda.search(tasks, "mono").map { it.id })
        assertEquals(listOf("moño"), Agenda.search(tasks, "Moño").map { it.id })
        assertTrue(Agenda.search(tasks, "  ").isEmpty())
    }

    @Test fun cuentaAtras() {
        assertEquals(listOf("cerca", "lejos"), Agenda.countdowns(tasks).map { it.id })
        assertEquals("Es mañana", Fmt.left(day(1))); assertEquals("Faltan 12 días", Fmt.left(day(12))); assertEquals("Es hoy", Fmt.left(day(0)))
        val past = Task(title = "Ayer", dueAt = day(-1), countdown = true); val now = Task(title = "Hoy", dueAt = day(0), countdown = true)
        assertTrue(Agenda.countdowns(listOf(past, now, tasks[1].copy(done = true), tasks[1].copy(countdown = false))).isEmpty())
    }

    @Test fun laCuentaAtrasSaleEnElWidgetUnaSolaVez() {
        for (h in listOf(12, 21)) {
            val c = widgetContent(WidgetModel.from(AppState(tasks)), System.currentTimeMillis(), hour = h).cards
            assertEquals(listOf("Es mañana"), c.filter { it.title == "Examen de inglés" }.map { it.sub })
            assertEquals(listOf("Faltan 12 días"), c.filter { it.title == "Viaje a París" }.map { it.sub })
        }
    }
}
