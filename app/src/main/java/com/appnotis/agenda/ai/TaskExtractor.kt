package com.appnotis.agenda.ai

import android.graphics.Bitmap
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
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
    val remindBeforeMin: Int = 0,
    val location: String? = null,
    val alarm: Boolean? = null,
)

data class Extraction(
    val actionable: Boolean,
    val drafts: List<TaskDraft>,
    val byNano: Boolean,
    /** Para capturas: título, resumen y categoría. */
    val title: String? = null,
    val summary: String? = null,
    val category: String? = null,
    /** Por qué no se usó Nano (si no se usó). */
    val nanoFailure: NanoEngine.Failure? = null,
)

/**
 * Convierte texto libre (lo que escribes, un mensaje o una captura) en tareas.
 * Primero Gemini Nano; si no se puede, reglas locales.
 */
object TaskExtractor {

    private val es = Locale.forLanguageTag("es-ES")
    private val json = Json { isLenient = true; ignoreUnknownKeys = true }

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
{"apuntar": true, "tareas": [{"titulo": "...", "fecha": "AAAA-MM-DD", "hora": "HH:MM", "aviso_min": 15, "lugar": "..."}]}
- "titulo": corto y claro (máx. 6 palabras), en español, empezando con mayúscula. Si es un plan con alguien, inclúyelo ("Biblioteca con Lucía").
- "fecha": calcula las fechas relativas (mañana, el viernes, la semana que viene) a partir de hoy. null si no se dice.
- "hora": formato 24 h. null si no se dice. Si dice "en X minutos", "dentro de media hora" o "en 2 horas", súmalo a la hora actual ("en 5 minutos" a las 10:03 = 10:08, fecha de hoy). Si la hora es de 1 a 7 y no dice "de la mañana", es de tarde ("a las 6" = 18:00, "el dentista a las 5" = 17:00); "de la tarde" o "de la noche" suman 12.
- "aviso_min": minutos de antelación para avisar (0 si es algo que hacer a esa hora, 15 para planes, 60 para viajes o citas médicas).
- "lugar": null si no se menciona."""

    private fun commandPrompt(text: String, now: LocalDateTime) = """Eres el asistente de agenda de un móvil Pixel. ${header(now)}
El usuario ha escrito lo siguiente para que lo apuntes. Puede contener una o varias tareas o recordatorios; sepáralos.
$FORMAT

Ejemplo: "recuérdame llamar al dentista el lunes y comprar pan a las 7"
{"apuntar": true, "tareas": [{"titulo": "Llamar al dentista", "fecha": "<lunes>", "hora": null, "aviso_min": 0, "lugar": null}, {"titulo": "Comprar pan", "fecha": "<hoy>", "hora": "19:00", "aviso_min": 0, "lugar": null}]}

Texto del usuario: "${text.trim()}"
JSON:"""

    private fun messagePrompt(text: String, sender: String?, app: String?, now: LocalDateTime) = """Eres el asistente de agenda de un móvil Pixel. ${header(now)}
Te llega un mensaje. Decide si contiene algo que el usuario debería apuntar para no olvidarlo: un plan o quedada, una cita, un examen, una entrega, un pago, un encargo, algo que traer o comprar, con o sin fecha. Saludos, bromas, noticias, promociones, códigos y conversación normal NO se apuntan ("apuntar": false, "tareas": []).
$FORMAT

Ejemplo: mensaje de Lucía "¿Quedamos mañana a las 5 en la biblioteca para repasar?"
{"apuntar": true, "tareas": [{"titulo": "Biblioteca con Lucía", "fecha": "<mañana>", "hora": "17:00", "aviso_min": 15, "lugar": "Biblioteca"}]}

Mensaje de ${sender ?: "alguien"}${app?.let { " ($it)" } ?: ""}: "${text.trim().take(1500)}"
JSON:"""

    private fun capturePrompt(ocr: String, now: LocalDateTime) = """Eres el asistente de un móvil Pixel que organiza capturas de pantalla. ${header(now)}
Analiza la captura (imagen y texto reconocido) y responde SOLO con JSON:
{"titulo": "título corto de la captura", "resumen": "una frase con lo importante", "categoria": "una de: Evento, Compra, Viaje, Receta, Lugar, Conversación, Documento, Entrada, Otro", "apuntar": true/false, "tareas": [{"titulo": "...", "fecha": "AAAA-MM-DD", "hora": "HH:MM", "aviso_min": 15, "lugar": "..."}]}
"apuntar" es true solo si la captura muestra un evento, entrada, cita, plazo, envío, reserva o un plan con fecha u hora concretas.
IGNORA las horas que no son planes: el reloj del móvil, la hora en que se envió un mensaje, horas de publicaciones o notificaciones. Una captura de una app cualquiera, una web, una foto o un chat sin plan → "apuntar": false. En la duda, false.
Fechas relativas a partir de hoy. Horas en 24 h. null cuando no se sepa.

Texto reconocido en la captura:
\"\"\"${ocr.take(2500)}\"\"\"
JSON:"""

    suspend fun fromUserText(text: String, now: LocalDateTime = LocalDateTime.now()): Extraction {
        val nano = runNano(commandPrompt(text, now), now, null, text, defaultRemind = 0)
        if (nano is Result.Ok && nano.value.drafts.isNotEmpty()) return nano.value
        val h = HeuristicParser.extract(text, null, fromUser = true, now = now)
        return Extraction(true, listOfNotNull(h), byNano = false, nanoFailure = (nano as? Result.Fail)?.failure)
    }

    suspend fun fromMessage(text: String, sender: String?, app: String?, now: LocalDateTime = LocalDateTime.now()): Extraction {
        val nano = runNano(messagePrompt(text, sender, app, now), now, null, text)
        if (nano is Result.Ok) return nano.value
        val h = HeuristicParser.extract(text, sender, fromUser = false, now = now)
        return Extraction(h != null, listOfNotNull(h), byNano = false, nanoFailure = (nano as Result.Fail).failure)
    }

    suspend fun fromCapture(ocr: String, image: Bitmap?, now: LocalDateTime = LocalDateTime.now()): Extraction {
        // Primero con imagen (multimodal); si el modelo no acepta imagen, solo texto.
        var nano = runNano(capturePrompt(ocr, now), now, image, ocr)
        if (nano is Result.Fail && image != null && nano.failure !is NanoEngine.Failure.Background) {
            nano = runNano(capturePrompt(ocr, now), now, null, ocr)
        }
        if (nano is Result.Ok) return nano.value
        val firstLine = ocr.lines().map { it.trim() }.firstOrNull { it.length in 4..60 }
        // Sin Nano somos estrictos: hace falta una fecha y una pista de plan (cita, entrada, reunión…),
        // no basta con ver una hora suelta (relojes, horas de mensajes).
        val clean = ocr.lines().filterNot { HeuristicParser.isClockOnly(it) }.joinToString("\n")
        val h = if (HeuristicParser.captureActionable(clean)) HeuristicParser.extract(clean, null, fromUser = false, now = now) else null
        return Extraction(
            actionable = h != null && h.dueAt != null,
            drafts = listOfNotNull(h?.takeIf { it.dueAt != null }),
            byNano = false,
            title = firstLine,
            category = guessCategory(ocr),
            nanoFailure = (nano as Result.Fail).failure,
        )
    }

    private fun guessCategory(ocr: String): String {
        val n = HeuristicParser.norm(ocr)
        return when {
            Regex("\\b(vuelo|embarque|tren|renfe|puerta|asiento|reserva de hotel|check-in)\\b").containsMatchIn(n) -> "Viaje"
            Regex("\\b(entrada|concierto|evento|festival)\\b").containsMatchIn(n) -> "Entrada"
            Regex("\\b(ingredientes|receta|horno|minutos de coccion)\\b").containsMatchIn(n) -> "Receta"
            Regex("(€|eur\\b|precio|anadir al carrito|comprar|envio)").containsMatchIn(n) -> "Compra"
            Regex("\\b(calle|avda|avenida|plaza|c/)\\b").containsMatchIn(n) -> "Lugar"
            else -> "Otro"
        }
    }

    // ---------------------------------------------------------------------------------------

    private sealed interface Result {
        data class Ok(val value: Extraction) : Result
        data class Fail(val failure: NanoEngine.Failure) : Result
    }

    private suspend fun runNano(prompt: String, now: LocalDateTime, image: Bitmap?, source: String, defaultRemind: Int = 30): Result = try {
        val raw = NanoEngine.generate(prompt, image, what = if (image != null) "Leyendo la captura…" else "Entendiendo el mensaje…")
        parse(raw, now, source, defaultRemind)?.let { Result.Ok(it) } ?: Result.Fail(NanoEngine.Failure.Error("Respuesta no válida"))
    } catch (e: NanoEngine.NanoException) {
        Result.Fail(e.failure)
    }

    private val morningCue = Regex("\\b(de la manana|por la manana|esta manana|madrugada|am|a\\.m\\.)\\b")

    /**
     * Varias tareas en una frase ("ir al gimnasio en 20 minutos y llamar a mamá a las 7"):
     * se trocea el texto y cada trozo con hora relativa o ambigua corrige a la tarea que más
     * se le parece por palabras del título.
     */
    private fun fixPerSegment(tareas: List<TaskDraft>, source: String, now: LocalDateTime): List<TaskDraft> {
        val out = tareas.toMutableList()
        val segments = source.split(Regex("(?i)\\s+y\\s+|[,;.\\n]+")).map { it.trim() }.filter { it.length > 3 }
        for (seg in segments) {
            val normSeg = HeuristicParser.norm(seg)
            val best = out.indices.maxByOrNull { i ->
                HeuristicParser.norm(out[i].title).split(' ').count { w -> w.length >= 4 && normSeg.contains(w) }
            } ?: continue
            val score = HeuristicParser.norm(out[best].title).split(' ').count { w -> w.length >= 4 && normSeg.contains(w) }
            if (score == 0) continue
            val t = out[best]
            val rel = HeuristicParser.relativeEpoch(seg, now)
            if (rel != null) { out[best] = t.copy(dueAt = rel, remindBeforeMin = 0); continue }
            val ruleTime = HeuristicParser.parseWhen(seg, now).time ?: continue
            val at = t.dueAt?.let { java.time.Instant.ofEpochMilli(it).atZone(zone) } ?: continue
            if (at.toLocalTime() != ruleTime) {
                out[best] = t.copy(dueAt = at.toLocalDate().atTime(ruleTime).atZone(zone).toInstant().toEpochMilli())
            }
        }
        return out
    }

    private fun parse(raw: String, now: LocalDateTime, source: String, defaultRemind: Int): Extraction? {
        val morning = morningCue.containsMatchIn(HeuristicParser.norm(source))
        val start = raw.indexOf('{')
        val end = raw.lastIndexOf('}')
        if (start < 0 || end <= start) return null
        val obj = runCatching { json.parseToJsonElement(raw.substring(start, end + 1)).jsonObject }.getOrNull() ?: return null
        var tareas = (obj["tareas"] as? JsonArray)?.mapNotNull { (it as? JsonObject)?.let { t -> draft(t, now, morning, defaultRemind) } }.orEmpty()
        // Si solo hay una tarea y el texto dice claramente el día ("el sábado", "mañana", "12/03"),
        // las reglas locales son infalibles con el calendario: corrigen la fecha de Nano si no coincide.
        val ruleDate = HeuristicParser.parseWhen(source, now).date
        if (tareas.size == 1 && ruleDate != null) {
            val t = tareas[0]
            val nanoDate = t.dueAt?.let { java.time.Instant.ofEpochMilli(it).atZone(zone).toLocalDate() }
            if (nanoDate != ruleDate) {
                val time = t.dueAt?.let { java.time.Instant.ofEpochMilli(it).atZone(zone).toLocalTime() }
                    ?: HeuristicParser.parseWhen(source, now).time ?: LocalTime.of(9, 0)
                tareas = listOf(t.copy(dueAt = ruleDate.atTime(time).atZone(zone).toInstant().toEpochMilli()))
            }
        }
        // "en 5 minutos", "dentro de media hora": hora actual + lo que diga, y aviso a esa hora.
        val relative = HeuristicParser.relativeEpoch(source, now)
        if (relative != null && tareas.size == 1) {
            tareas = listOf(tareas[0].copy(dueAt = relative, remindBeforeMin = 0))
        } else if (tareas.size == 1) {
            // Horas ambiguas ("a las 6"): las reglas aplican siempre el mismo criterio
            // (1–7 → tarde salvo "de la mañana"; "de la tarde/noche" → +12).
            val ruleTime = HeuristicParser.parseWhen(source, now).time
            val t = tareas[0]
            val at = t.dueAt?.let { java.time.Instant.ofEpochMilli(it).atZone(zone) }
            if (ruleTime != null && at != null && at.toLocalTime() != ruleTime) {
                tareas = listOf(t.copy(dueAt = at.toLocalDate().atTime(ruleTime).atZone(zone).toInstant().toEpochMilli()))
            }
        } else if (tareas.size > 1) {
            tareas = fixPerSegment(tareas, source, now)
        }
        // Nunca un aviso en el pasado: si no da tiempo a avisar antes, avisa a la hora.
        val nowMs = now.atZone(zone).toInstant().toEpochMilli()
        tareas = tareas.map { t ->
            val due = t.dueAt
            if (due != null && t.remindBeforeMin > 0 && due - t.remindBeforeMin * 60_000L < nowMs) t.copy(remindBeforeMin = 0) else t
        }
        val apuntar = obj.bool("apuntar") ?: tareas.isNotEmpty()
        return Extraction(
            actionable = apuntar && tareas.isNotEmpty(),
            drafts = if (apuntar) tareas else emptyList(),
            byNano = true,
            title = obj.str("titulo"),
            summary = obj.str("resumen"),
            category = obj.str("categoria"),
        )
    }

    private fun draft(t: JsonObject, now: LocalDateTime, morningMentioned: Boolean, defaultRemind: Int): TaskDraft? {
        val title = t.str("titulo")?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val date = t.str("fecha")?.let { runCatching { LocalDate.parse(it.take(10)) }.getOrNull() }
        var time = t.str("hora")?.let { s ->
            Regex("(\\d{1,2})[:.](\\d{2})").find(s)?.let { m ->
                runCatching { LocalTime.of(m.groupValues[1].toInt(), m.groupValues[2].toInt()) }.getOrNull()
            }
        }
        // Nadie queda a las 3 de la madrugada: horas de 1 a 5 sin "de la mañana" son de tarde.
        if (time != null && time.hour in 1..7 && !morningMentioned) time = time.plusHours(12)
        val w = HeuristicParser.When(date, time)
        return TaskDraft(
            title = title.replaceFirstChar { it.titlecase() },
            dueAt = HeuristicParser.toEpoch(w, now),
            // Sin antelación indicada: a la hora si lo dices tú; 30 min antes si es un plan o evento detectado.
            remindBeforeMin = (t["aviso_min"] as? JsonPrimitive)?.intOrNull?.coerceIn(0, 24 * 60) ?: defaultRemind,
            location = t.str("lugar"),
        )
    }

    private fun JsonObject.str(key: String): String? {
        val e: JsonElement = this[key] ?: return null
        if (e is JsonNull) return null
        val c = (e as? JsonPrimitive)?.content?.trim() ?: return null
        return c.takeUnless { it.isEmpty() || it.equals("null", true) }
    }

    private fun JsonObject.bool(key: String): Boolean? = (this[key] as? JsonPrimitive)?.booleanOrNull

    private val zone: ZoneId get() = ZoneId.systemDefault()
}
