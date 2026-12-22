package com.appnotis.agenda.weather

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.double
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

/** El tiempo de tu zona tal como lo guarda Ango: ahora, las próximas horas y hoy y mañana. */
@Serializable
data class Forecast(val at: Long, val temp: Int, val code: Int, val isDay: Boolean, val hours: List<Hour>, val days: List<Day>) {
    @Serializable
    data class Hour(val at: Long, val prob: Int, val mm: Double, val code: Int) {
        val wet get() = mm >= 0.2 && prob >= 50
    }

    @Serializable
    data class Day(val min: Int, val max: Int, val prob: Int, val code: Int)

    /** Un aviso de lluvia o nieve: qué y qué hacer. */
    data class Rain(val title: String, val detail: String, val snow: Boolean)

    /** Con más de tres horas ya no se fía uno de la temperatura. */
    fun fresh(now: Long) = now - at < 3 * HOUR

    /** ¿Va a llover en las próximas horas? ¿Y cuándo para, si ya llueve? null si no hay nada que avisar. */
    fun rain(now: Long): Rain? {
        if (!fresh(now)) return null
        val ahead = hours.filter { it.at + HOUR > now && it.at < now + 8 * HOUR }.sortedBy { it.at }
        val current = ahead.firstOrNull() ?: return null
        val wetNow = isWet(code) && now - at < HOUR
        if (wetNow) {
            val snow = isSnow(code)
            val dry = ahead.drop(1).firstOrNull { !it.wet }
            return Rain(if (snow) "Está nevando" else "Está lloviendo", dry?.let { "Parará hacia las ${time(it.at)}" } ?: "Seguirá unas horas", snow)
        }
        val first = (if (current.wet) current else ahead.drop(1).firstOrNull { it.wet }) ?: return null
        val snow = isSnow(first.code)
        val start = if (first.at <= now) "Va a ${if (snow) "nevar" else "llover"} pronto" else "${if (snow) "Nieve" else "Lluvia"} hacia las ${time(first.at)}"
        return Rain(start, if (snow) "${first.prob} % · Abrígate" else "${first.prob} % · Coge el paraguas", snow)
    }

    /** "5° / 12°, lluvia" para mañana. */
    fun tomorrow(): String? = days.getOrNull(1)?.let { "${it.min}° / ${it.max}°, ${describe(it.code)}" }

    companion object {
        private const val HOUR = 3_600_000L
        private val hm = DateTimeFormatter.ofPattern("HH:mm")
        private fun time(ms: Long) = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).format(hm)

        fun isSnow(code: Int) = code in 71..77 || code == 85 || code == 86
        fun isWet(code: Int) = code in 51..67 || code in 80..82 || code >= 95 || isSnow(code)

        /** Los códigos de tiempo de la OMM, en palabras. */
        fun describe(code: Int) = when {
            code <= 1 -> "despejado"
            code == 2 -> "nubes y claros"
            code == 3 -> "nublado"
            code in 45..48 -> "niebla"
            code >= 95 -> "tormenta"
            isSnow(code) -> "nieve"
            code in 51..57 -> "llovizna"
            else -> "lluvia"
        }

        /** Lee la respuesta de Open-Meteo (con las horas en segundos). */
        fun parse(json: String, now: Long): Forecast {
            val o = Json.parseToJsonElement(json).jsonObject
            fun JsonObject.list(k: String): JsonArray = getValue(k).jsonArray
            fun JsonArray.num(i: Int) = this[i].jsonPrimitive.doubleOrNull ?: 0.0
            val c = o.getValue("current").jsonObject
            val h = o.getValue("hourly").jsonObject
            val d = o.getValue("daily").jsonObject
            return Forecast(
                at = now,
                temp = c.getValue("temperature_2m").jsonPrimitive.double.roundToInt(),
                code = c.getValue("weather_code").jsonPrimitive.double.toInt(),
                isDay = c.getValue("is_day").jsonPrimitive.double > 0,
                hours = h.list("time").indices.map { i ->
                    Hour(h.list("time")[i].jsonPrimitive.long * 1000, h.list("precipitation_probability").num(i).toInt(), h.list("precipitation").num(i), h.list("weather_code").num(i).toInt())
                },
                days = d.list("time").indices.map { i ->
                    Day(d.list("temperature_2m_min").num(i).roundToInt(), d.list("temperature_2m_max").num(i).roundToInt(), d.list("precipitation_probability_max").num(i).toInt(), d.list("weather_code").num(i).toInt())
                },
            )
        }
    }
}
