package com.appnotis.agenda.ai

import com.appnotis.agenda.data.Repeat
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

/** Frases reales, como se escriben o se dictan, y lo que Ango debe apuntar sin ayuda de Nano. */
class ParserTest {
    /** Martes 22 de diciembre de 2026, 12:40. */
    private val now: LocalDateTime = LocalDateTime.of(2026, 12, 22, 12, 40)

    /** "título | cuándo | extras" de cada tarea entendida. */
    private fun read(text: String, at: LocalDateTime = now): List<String> =
        TaskExtractor.byRules(HeuristicParser.splitCommand(text), at).map { d ->
            val whenTxt = d.dueAt?.let {
                val z = Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault())
                "${z.dayOfMonth}/${z.monthValue}" + if (d.noTime) "" else " " + z.toLocalTime()
            } ?: "sin fecha"
            listOfNotNull(
                d.title, whenTxt,
                d.repeat?.name, "alarma".takeIf { d.alarm == true }, "calendario".takeIf { d.calendar },
                "-${d.remindBeforeMin}".takeIf { d.remindBeforeMin > 0 },
            ).joinToString(" | ")
        }

    private fun check(text: String, vararg expected: String) = assertEquals(text, expected.toList(), read(text))

    @Test fun sinHoraEsHoy() {
        check("Recuérdame que tengo que mandarle un audio a Marta", "Mandarle un audio a Marta | 22/12")
        check("comprar pan y leche", "Comprar pan y leche | 22/12")
        check("Tengo que llamar a mi madre", "Llamar a mi madre | 22/12")
    }

    @Test fun enUnRato() {
        check("Recuérdame mandarle un audio a Marta en un rato", "Mandarle un audio a Marta | 22/12 13:40")
        check("avísame en 20 minutos de sacar la pizza", "Sacar la pizza | 22/12 13:00")
        check("dentro de media hora poner la lavadora", "Poner la lavadora | 22/12 13:10")
    }

    @Test fun sinFecha() {
        check("ver la serie de los dragones cuando pueda", "Ver la serie de los dragones | sin fecha")
        check("Apunta sin fecha renovar el pasaporte", "Renovar el pasaporte | sin fecha")
    }

    @Test fun diasYHoras() {
        check("mañana a las 5 dentista", "Dentista | 23/12 17:00")
        check("El viernes entregar el trabajo de historia", "Entregar el trabajo de historia | 25/12")
        check("cenamos el sábado a las 9 y media", "Cenamos | 26/12 21:30")
        check("esta noche sacar la basura", "Sacar la basura | 22/12 21:00")
        check("comprar pan a las 7", "Comprar pan | 22/12 19:00")
        check("reunión a las 10 de la mañana", "Reunión | 23/12 10:00")
        check("el 5 de enero comprar los regalos", "Comprar los regalos | 5/1")
        check("en 3 días regar las plantas", "Regar las plantas | 25/12")
        check("pasado mañana por la mañana ir al banco", "Ir al banco | 24/12 09:00")
    }

    @Test fun variasTareas() {
        check(
            "Recuérdame mandarle un audio a Marta y mañana a las 5 el dentista",
            "Mandarle un audio a Marta | 22/12", "Dentista | 23/12 17:00",
        )
        check("mañana llamar al dentista a las 17:30 y comprar pan a las 7", "Llamar al dentista | 23/12 17:30", "Comprar pan | 23/12 19:00")
        check("ir al gimnasio en 20 minutos, llamar a mamá a las 8 de la tarde", "Ir al gimnasio | 22/12 13:00", "Llamar a mamá | 22/12 20:00")
    }

    @Test fun repeticiones() {
        check("tomar la pastilla cada día a las 9 de la noche", "Tomar la pastilla | 22/12 21:00 | DAILY")
        check("todos los lunes sacar el reciclaje", "Sacar el reciclaje | 28/12 | WEEKLY")
        check("de lunes a viernes repasar inglés a las 8 de la tarde", "Repasar inglés | 22/12 20:00 | WEEKDAYS")
        check("pagar el alquiler cada mes", "Pagar el alquiler | 22/12 | MONTHLY")
        check("cada día 5 pagar el gimnasio", "Pagar el gimnasio | 5/1 | MONTHLY")
    }

    @Test fun alarmaAntelacionYCalendario() {
        check("ponme una alarma mañana a las 7 de la mañana", "Alarma | 23/12 07:00 | alarma")
        check("despiértame a las 7", "Despertarme | 23/12 07:00 | alarma")
        check("médico el jueves a las 11 y avísame una hora antes", "Médico | 24/12 11:00 | -60")
        check("comida con Ana el domingo a las 2 en Google Calendar", "Comida con Ana | 27/12 14:00 | calendario")
    }

    @Test fun siYaHaPasado() {
        assertEquals(listOf("Pasear al perro | 22/12"), read("esta tarde pasear al perro", now.withHour(20)))
        assertEquals(listOf("Comprar pan | 23/12 19:00"), read("comprar pan a las 7", now.withHour(20)))
    }

    @Test fun nadaDeVerbosFalsos() {
        check("quedar con Ana y Omar mañana", "Quedar con Ana y Omar | 23/12")
        assertEquals(Repeat.WEEKLY, HeuristicParser.repeat("cada semana"))
    }
}
