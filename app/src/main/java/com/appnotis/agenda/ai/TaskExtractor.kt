package com.appnotis.agenda.ai

import com.appnotis.agenda.data.Fmt
import com.appnotis.agenda.data.Repeat
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

/** Tarea propuesta, antes de guardarla. */
data class TaskDraft(
    val title: String,
    val dueAt: Long? = null,
    /** Tiene día pero no hora. */
    val noTime: Boolean = false,
    val remindBeforeMin: Int = 0,
    val location: String? = null,
    val alarm: Boolean? = null,
    val repeat: Repeat? = null,
    /** Apuntarla también en Google Calendar. */
    val calendar: Boolean = false,
    /** Enseñar cuántos días faltan. */
    val countdown: Boolean = false,
)

data class Extraction(
    val drafts: List<TaskDraft>,
    val byNano: Boolean,
    /** Por qué no se usó Nano (si no se usó). */
    val nanoFailure: NanoEngine.Failure? = null,
)

/**
 * Convierte texto libre (lo que escribes, dictas o compartes) en tareas.
 *
 * Gemini Nano separa las tareas y les pone título; las fechas, horas y repeticiones las deciden las
 * reglas de [HeuristicParser] siempre que el texto las diga, porque los modelos pequeños fallan
 * contando días y a veces se inventan una hora. Sin Nano, las reglas lo hacen todo.
 */
object TaskExtractor {

    private val es = Locale.forLanguageTag("es-ES")
    private val json = Json { isLenient = true; ignoreUnknownKeys = true }
    private val zone: ZoneId get() = ZoneId.systemDefault()

    private fun header(now: LocalDateTime): String {
        val day = now.dayOfWeek.getDisplayName(TextStyle.FULL, es)
        val date = now.format(DateTimeFormatter.ofPattern("d 'de' MMMM 'de' yyyy", es))
        val iso = now.toLocalDate().toString()
        val time = now.format(DateTimeFormatter.ofPattern("HH:mm"))
        // Calendario explícito: los modelos pequeños fallan contando días de la semana.
        val cal = (1..8).joinToString(", ") { i ->
            val d = now.toLocalDate().plusDays(i.toLong())
            val name = if (i == 1) "mañana" else d.dayOfWeek.getDisplayName(TextStyle.FULL, es)
            "$name = $d"
        }
        return "Hoy es $day, $date ($iso) y son las $time.\nCalendario de los próximos días: $cal."
    }

    private const val FORMAT = """Responde SOLO con un objeto JSON válido, sin explicaciones ni ``` , con esta forma exacta:
{"apuntar": true, "tareas": [{"titulo": "...", "fecha": "AAAA-MM-DD", "hora": "HH:MM", "aviso_min": 0, "lugar": "..."}]}
- "titulo": corto y claro (máx. 8 palabras), en español, empezando con mayúscula. Conserva los nombres de personas ("Mandarle un audio a Marta"). Sin la fecha ni la hora.
- "fecha": calcula las fechas relativas (mañana, el viernes, la semana que viene) a partir de hoy. null si no se dice.
- "hora": formato 24 h. null si no se dice ninguna hora: no te la inventes. Si la hora es de 1 a 7 y no dice "de la mañana", es de tarde ("a las 6" = 18:00).
- "aviso_min": minutos de antelación para avisar (0 si es algo que hacer a esa hora, 15 para planes, 60 para viajes o citas médicas).
- "lugar": null si no se menciona."""

    private fun commandPrompt(text: String, now: LocalDateTime) = """Eres el asistente de agenda de un móvil Pixel. ${header(now)}
El usuario te pide que apuntes lo siguiente. Puede contener una o varias tareas; sepáralas.
$FORMAT

Ejemplo: "recuérdame que tengo que llamar al dentista el lunes y comprar pan a las 7"
{"apuntar": true, "tareas": [{"titulo": "Llamar al dentista", "fecha": "<lunes>", "hora": null, "aviso_min": 0, "lugar": null}, {"titulo": "Comprar pan", "fecha": null, "hora": "19:00", "aviso_min": 0, "lugar": null}]}

Texto del usuario: "${text.trim().take(1500)}"
JSON:"""

    private fun sharedPrompt(text: String, now: LocalDateTime) = """Eres el asistente de agenda de un móvil Pixel. ${header(now)}
El usuario comparte contigo un texto (un mensaje, una web, un correo). Saca lo que debería apuntar: un plan, una cita, una entrega, un pago, un encargo. Si no hay nada, "apuntar": false y "tareas": [].
$FORMAT

Ejemplo: "¿Quedamos mañana a las 5 en la biblioteca para repasar?"
{"apuntar": true, "tareas": [{"titulo": "Quedar para repasar", "fecha": "<mañana>", "hora": "17:00", "aviso_min": 15, "lugar": "Biblioteca"}]}

Texto: "${text.trim().take(1500)}"
JSON:"""

    /** Lo que escribes o dictas: siempre sale al menos una tarea. */
    suspend fun fromUserText(text: String, now: LocalDateTime = LocalDateTime.now()): Extraction {
        val parts = HeuristicParser.splitCommand(text)
        return runCatching { askNano(commandPrompt(text, now)) }.fold(
            onSuccess = { raws ->
                if (raws.isNullOrEmpty()) Extraction(byRules(parts, now), byNano = false)
                else Extraction(merge(raws, parts, text, now), byNano = true)
            },
            onFailure = {
                if (it !is NanoEngine.NanoException) throw it
                Extraction(byRules(parts, now), byNano = false, nanoFailure = it.failure)
            },
        )
    }

    /** Un texto compartido desde otra app: puede no tener nada que apuntar. */
    suspend fun fromShared(text: String, now: LocalDateTime = LocalDateTime.now()): Extraction =
        runCatching { askNano(sharedPrompt(text, now)) }.fold(
            onSuccess = { raws ->
                if (raws == null) Extraction(sharedByRules(text, now), byNano = false)
                else Extraction(merge(raws, listOf(text), text, now), byNano = true)
            },
            onFailure = {
                if (it !is NanoEngine.NanoException) throw it
                Extraction(sharedByRules(text, now), byNano = false, nanoFailure = it.failure)
            },
        )

    // ---------------------------------------------------------------------------------------

    /** Una tarea tal como la da Nano, sin corregir. */
    private class Raw(val title: String, val date: LocalDate?, val time: LocalTime?, val remind: Int, val location: String?)

    private suspend fun askNano(prompt: String): List<Raw>? {
        val raw = NanoEngine.generate(prompt)
        val start = raw.indexOf('{')
        val end = raw.lastIndexOf('}')
        if (start < 0 || end <= start) return null
        val obj = runCatching { json.parseToJsonElement(raw.substring(start, end + 1)).jsonObject }.getOrNull() ?: return null
        if ((obj["apuntar"] as? JsonPrimitive)?.booleanOrNull == false) return emptyList()
        return (obj["tareas"] as? JsonArray)?.mapNotNull { e ->
            val t = e as? JsonObject ?: return@mapNotNull null
            val title = t.str("titulo") ?: return@mapNotNull null
            Raw(
                title = title,
                date = t.str("fecha")?.let { runCatching { LocalDate.parse(it.take(10)) }.getOrNull() },
                time = t.str("hora")?.let { s ->
                    Regex("(\\d{1,2})[:.](\\d{2})").find(s)?.let { m ->
                        runCatching { LocalTime.of(m.groupValues[1].toInt(), m.groupValues[2].toInt()) }.getOrNull()
                    }
                },
                remind = (t["aviso_min"] as? JsonPrimitive)?.intOrNull?.coerceIn(0, 24 * 60) ?: 0,
                location = t.str("lugar"),
            )
        }
    }

    /** Junta cada tarea de Nano con el trozo de texto del que sale, para corregirle la fecha y la hora. */
    private fun merge(raws: List<Raw>, parts: List<String>, whole: String, now: LocalDateTime): List<TaskDraft> {
        val shared = HeuristicParser.leadingDate(whole, now)
        return raws.mapIndexed { i, r ->
            val part = when {
                raws.size == 1 -> whole
                raws.size == parts.size -> parts[i]
                else -> parts.maxByOrNull { score(r.title, it) }?.takeIf { score(r.title, it) > 0 }
            }
            if (part == null) {
                draft(r.title, "", r.date?.takeIf { it != now.toLocalDate() }, r.time?.let { pm(it, whole) }, r.remind, r.location, now)
            } else {
                val w = HeuristicParser.parseWhen(part, now)
                draft(
                    r.title, part,
                    // Nano pone «hoy» cuando no se dice el día: eso no cuenta como fecha.
                    date = w.date ?: r.date?.takeIf { it != now.toLocalDate() } ?: shared.takeIf { raws.size > 1 },
                    // Una hora de Nano solo vale si en el texto hay algún número: si no, se la ha inventado.
                    time = w.time ?: r.time?.takeIf { HeuristicParser.mentionsNumber(part) }?.let { pm(it, part) },
                    remind = r.remind, location = r.location, now = now,
                )
            }
        }
    }

    private fun score(title: String, part: String): Int {
        val p = HeuristicParser.norm(part)
        return HeuristicParser.norm(title).split(' ').count { it.length >= 4 && p.contains(it) }
    }

    /** Nadie queda a las 3 de la madrugada: de 1 a 7 sin «de la mañana» es por la tarde. */
    private fun pm(t: LocalTime, source: String): LocalTime =
        if (t.hour in 1..7 && !HeuristicParser.saysMorning(source)) t.plusHours(12) else t

    internal fun byRules(parts: List<String>, now: LocalDateTime): List<TaskDraft> {
        val shared = parts.firstOrNull()?.let { HeuristicParser.leadingDate(it, now) }
        return parts.map { p ->
            val w = HeuristicParser.parseWhen(p, now)
            draft(HeuristicParser.titleFromCommand(p), p, w.date ?: shared, w.time, 0, HeuristicParser.location(p), now)
        }
    }

    private fun sharedByRules(text: String, now: LocalDateTime): List<TaskDraft> {
        if (!HeuristicParser.mightBeActionable(text)) return emptyList()
        val w = HeuristicParser.parseWhen(text, now)
        return listOf(draft(HeuristicParser.titleFromMessage(text), text, w.date, w.time, 15, HeuristicParser.location(text), now))
    }

    /**
     * La tarea final. Sin fecha ni hora se queda en el día de hoy (sin hora); si el texto dice «sin
     * fecha», «cuando pueda»… se queda sin día y sale siempre hasta que la hagas.
     */
    private fun draft(title: String, part: String, date: LocalDate?, time: LocalTime?, remind: Int, location: String?, now: LocalDateTime): TaskDraft {
        val today = now.toLocalDate()
        val repeat = HeuristicParser.repeat(part)
        // «Cada día» o «de lunes a viernes»: empieza ya, aunque el texto nombre un día.
        var day = date.takeUnless { repeat == Repeat.DAILY || repeat == Repeat.WEEKDAYS }
        // «Esta tarde» dicho por la noche: la hora ya pasó, se queda para hoy sin hora.
        val guessed = time != null && HeuristicParser.isGuessedTime(part)
        val hour = time.takeUnless { guessed && (day ?: today) == today && it!!.isBefore(now.toLocalTime()) }

        val base = TaskDraft(
            title = title.trim().replaceFirstChar { it.titlecase() }, location = location,
            alarm = if (HeuristicParser.wantsAlarm(part)) true else null, repeat = repeat,
            calendar = HeuristicParser.wantsCalendar(part),
        )
        if (day == null && hour == null && repeat == null && HeuristicParser.wantsNoDate(part)) return base
        if (hour == null) {
            var d = day ?: today
            if (repeat == Repeat.WEEKDAYS) d = Repeat.firstWeekday(d)
            return base.copy(dueAt = Fmt.endOfDay(d), noTime = true)
        }
        // Solo la hora: hoy si aún no ha pasado; si no, mañana.
        if (day == null) day = if (hour.isBefore(now.toLocalTime().withSecond(0).withNano(0))) today.plusDays(1) else today
        if (repeat == Repeat.WEEKDAYS) day = Repeat.firstWeekday(day)
        val due = day.atTime(hour).atZone(zone).toInstant().toEpochMilli()
        val lead = HeuristicParser.leadMinutes(part) ?: if (HeuristicParser.relativeMinutes(part) != null || base.alarm == true) 0 else remind
        // Nunca un aviso en el pasado: si no da tiempo a avisar antes, avisa a la hora.
        val nowMs = now.atZone(zone).toInstant().toEpochMilli()
        return base.copy(dueAt = due, remindBeforeMin = if (due - lead * 60_000L < nowMs) 0 else lead)
    }

    private fun JsonObject.str(key: String): String? {
        val e: JsonElement = this[key] ?: return null
        if (e is JsonNull) return null
        val c = (e as? JsonPrimitive)?.content?.trim() ?: return null
        return c.takeUnless { it.isEmpty() || it.equals("null", true) }
    }
}
