package com.appnotis.agenda

import com.appnotis.agenda.data.AppState
import com.appnotis.agenda.data.Fmt
import com.appnotis.agenda.data.Task
import com.appnotis.agenda.weather.Forecast
import com.appnotis.agenda.widget.OtpDetector
import com.appnotis.agenda.widget.ParcelDetector
import com.appnotis.agenda.widget.ParcelDetector.State
import com.appnotis.agenda.widget.Signals
import com.appnotis.agenda.widget.WidgetButton
import com.appnotis.agenda.widget.WidgetModel
import com.appnotis.agenda.widget.widgetContent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

/** El widget en situaciones reales: avisos tal como los mandan las apps, y qué enseña en cada caso. */
class WidgetTest {
    @Test fun paquetes() {
        val cases = mapOf(
            "Tu pedido llega hoy. Entrega entre las 14:00 y las 18:00" to State.TODAY,
            "En reparto. Tu paquete está en camino" to State.TODAY,
            "Correos. Tu envío será entregado hoy" to State.TODAY,
            "SEUR. Entregaremos tu paquete mañana entre 9 y 13 h" to State.TOMORROW,
            "Llega mañana: Auriculares" to State.TOMORROW,
            "Tu paquete está listo para recoger en la oficina de Correos" to State.PICKUP,
            "Ya puedes recoger tu pedido en el punto de recogida" to State.PICKUP,
            "Entregado: tu paquete se ha dejado en el buzón" to State.DELIVERED,
            "Tu pedido ha sido entregado" to State.DELIVERED,
            "Ofertas de hoy: hasta un 40 % en auriculares" to null,
            "Tu pedido se ha enviado" to null,
            "Valora tu compra" to null,
        )
        cases.forEach { (t, s) -> assertEquals(t, s, ParcelDetector.state(t)) }
        assertTrue(ParcelDetector.isShop("com.amazon.mShop.android.shopping"))
        assertTrue(!ParcelDetector.isShop("com.whatsapp") && !ParcelDetector.isShop("com.instagram.android"))
    }

    @Test fun codigos() {
        assertEquals("482 913", OtpDetector.find("Tu código de verificación es 482913")?.code)
        assertEquals("7391", OtpDetector.find("BBVA: clave 7391 para confirmar tu compra. Caduca en 5 minutos")?.code)
        assertNull(OtpDetector.find("Tu pedido 40281123 ha salido"))
        assertNull(OtpDetector.find("Factura de 2026 disponible"))
    }

    @Test fun banco() {
        val f = com.appnotis.agenda.widget.AlertDetector::short
        assertEquals("23,50 € en MERCADONA", f("Has pagado 23,50 EUR con tu tarjeta en MERCADONA"))
        assertEquals("54,90 € en NETFLIX.COM", f("Cargo de 54,90 € en NETFLIX.COM"))
        assertEquals("+20 € de Marta López", f("Has recibido un Bizum de 20 € de Marta López"))
        assertEquals("Transferencia de 300 € realizada", f("Transferencia de 300 € realizada"))
    }

    private val hour = 3_600_000L
    private val zone = ZoneId.systemDefault()
    private val noon = LocalDate.now().atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
    private fun sky(code: Int, vararg wet: Int) = Forecast(
        noon, 14, code, true, (0..12).map { Forecast.Hour(noon + it * hour, if (it in wet) 80 else 5, if (it in wet) 1.0 else 0.0, if (it in wet) 61 else 2) },
        listOf(Forecast.Day(7, 16, 80, 61), Forecast.Day(5, 12, 10, 3)),
    )

    @Test fun lluvia() {
        assertNull(sky(2).rain(noon))
        assertEquals("Lluvia hacia las 16:00", sky(2, 4, 5).rain(noon)?.title)
        assertEquals("Parará hacia las 14:00", sky(61, 0, 1).rain(noon)?.detail)
        assertNull("con datos viejos no se avisa", sky(2, 4).rain(noon + 4 * hour))
        assertNull("mañana no es ahora", sky(2, 11).rain(noon))
    }

    @Test fun leeLaRespuestaDelTiempo() {
        val f = Forecast.parse(
            """{"current":{"time":1,"temperature_2m":13.6,"weather_code":3,"is_day":1},
            "hourly":{"time":[1798000000,1798003600],"precipitation_probability":[10,null],"precipitation":[0.0,0.4],"weather_code":[3,61]},
            "daily":{"time":[1,2],"temperature_2m_min":[4.4,5.5],"temperature_2m_max":[12.0,15.2],"precipitation_probability_max":[10,60],"weather_code":[3,61]}}""",
            noon,
        )
        assertEquals(14, f.temp); assertEquals(2, f.hours.size); assertEquals("6° / 15°, lluvia", f.tomorrow())
    }

    private fun at(h: Int, plus: Long = 0) = LocalDate.now().plusDays(plus).atTime(h, 0).atZone(zone).toInstant().toEpochMilli()
    private fun show(tasks: List<Task>, now: Long = noon, code: Signals.Code? = null, alerts: List<Signals.Alert> = emptyList(), forecast: Forecast? = null, parcels: List<Signals.Alert> = emptyList(), h: Int = 12) =
        widgetContent(WidgetModel.from(AppState(tasks), now, code, alerts), now, forecast = forecast, parcels = parcels, hour = h)

    @Test fun primeroLoDeHoy() {
        val c = show(
            listOf(
                Task(id = "a", title = "Pagar la luz", dueAt = at(18, -2)), Task(id = "b", title = "Comprar pan", dueAt = at(19)),
                Task(id = "c", title = "Mandarle un audio a Marta", dueAt = Fmt.endOfDay(LocalDate.now()), noTime = true), Task(id = "d", title = "Renovar el pasaporte"),
            ),
            forecast = sky(2, 4),
        )
        assertEquals(listOf("19:00   Comprar pan", "Lluvia hacia las 16:00", "Mandarle un audio a Marta", "Pagar la luz", "Renovar el pasaporte"), c.cards.map { listOfNotNull(it.time, it.title).joinToString("   ") })
        assertEquals("Lo siguiente", c.cards[0].sub); assertEquals(3, c.cards[0].more)
        assertEquals(listOf("b", null, "c", "a", "d"), c.cards.map { it.task })
        assertEquals(WidgetButton.ADD, c.button)
    }

    @Test fun elCodigoVaSolo() {
        val c = show(listOf(Task(title = "Comprar pan", dueAt = at(19))), code = Signals.Code("482 913", "", "Gmail", noon, noon + 300_000))
        assertEquals(listOf("482 913", "19:00   Comprar pan"), c.cards.map { listOfNotNull(it.time, it.title).joinToString("   ") }); assertEquals(WidgetButton.COPY, c.button); assertTrue(c.solo)
    }

    @Test fun sinNada() {
        assertEquals("Nada para hoy", show(emptyList()).cards.single().title)
        val c = show(listOf(Task(title = "Pan", dueAt = at(9), done = true, doneAt = noon), Task(id = "m", title = "Dentista", dueAt = at(17, 1))))
        assertEquals(listOf("Todo listo por hoy", "17:00   Dentista"), c.cards.map { listOfNotNull(it.time, it.title).joinToString("   ") }); assertEquals("Mañana", c.cards[1].sub)
    }

    @Test fun paqueteDetrasDeLaTarea() {
        val p = Signals.Alert(Signals.Alert.Kind.PARCEL, "Llega hoy", "Paquete de Amazon", null, "Amazon", null, noon, noon + hour)
        assertEquals(listOf("19:00   Comprar pan", "Paquete de Amazon"), show(listOf(Task(title = "Comprar pan", dueAt = at(19))), parcels = listOf(p)).cards.map { listOfNotNull(it.time, it.title).joinToString("   ") })
    }
}
