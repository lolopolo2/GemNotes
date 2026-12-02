package com.appnotis.agenda.ai

import java.text.Normalizer
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

/**
 * Plan B sin IA: reglas en español para fechas, horas y verbos típicos de planes.
 * Se usa cuando Nano no puede ejecutarse (app en segundo plano) y como prefiltro
 * barato para no despertar al modelo con cada "jajaja".
 */
object HeuristicParser {

    private val zone: ZoneId get() = ZoneId.systemDefault()

    private val strongCues = listOf(
        "recuerdame", "recuerda", "recordad", "no te olvides", "no olvides", "acuerdate", "apunta",
        "tienes que", "tengo que", "hay que", "tenemos que", "teneis que", "debes", "no se te olvide",
    )
    private val planCues = listOf(
        "quedamos", "quedar", "quedada", "nos vemos", "te veo", "os veo", "vemos", "cita", "reunion", "llamada",
        "examen", "entrega", "entregar", "pagar", "pago", "comprar", "trae", "traer", "llevar", "lleva",
        "recoger", "recoge", "llamar", "llama", "dentista", "medico", "cumple", "cumpleanos", "cena", "comida",
        "comer", "cenar", "partido", "clase", "vuelo", "tren", "reserva", "evento", "fiesta", "turno",
        "plazo", "fecha limite", "vence", "antes del", "antes de las", "estudiar", "repasar", "entreno",
    )

    private val weekdays = mapOf(
        "lunes" to DayOfWeek.MONDAY, "martes" to DayOfWeek.TUESDAY, "miercoles" to DayOfWeek.WEDNESDAY,
        "jueves" to DayOfWeek.THURSDAY, "viernes" to DayOfWeek.FRIDAY, "sabado" to DayOfWeek.SATURDAY,
        "domingo" to DayOfWeek.SUNDAY,
    )
    private val months = mapOf(
        "enero" to 1, "febrero" to 2, "marzo" to 3, "abril" to 4, "mayo" to 5, "junio" to 6, "julio" to 7,
        "agosto" to 8, "septiembre" to 9, "setiembre" to 9, "octubre" to 10, "noviembre" to 11, "diciembre" to 12,
    )
    private val numberWords = mapOf(
        "una" to 1, "un" to 1, "dos" to 2, "tres" to 3, "cuatro" to 4, "cinco" to 5, "seis" to 6, "siete" to 7,
        "ocho" to 8, "nueve" to 9, "diez" to 10, "once" to 11, "doce" to 12,
    )

    fun norm(s: String): String =
        Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "")

    data class When(val date: LocalDate?, val time: LocalTime?) {
        val isEmpty get() = date == null && time == null
    }

    /** ¿Merece la pena gastar a Nano en este texto? */
    fun mightBeActionable(text: String): Boolean {
        val n = norm(text)
        if (n.length < 6) return false
        val w = parseWhen(text, LocalDateTime.now(zone))
        val strong = strongCues.any { n.contains(it) }
        val plan = planCues.any { Regex("\\b$it\\b").containsMatchIn(n) }
        return strong || (plan && !w.isEmpty) || (w.time != null && w.date != null)
    }

    /**
     * Tiempo relativo: "en 5 minutos", "dentro de media hora", "en 2 horas", "en hora y media".
     * Devuelve los minutos a sumar a la hora actual.
     */
    fun relativeMinutes(text: String): Int? {
        val n = norm(text)
        val num = "(\\d{1,3}|una?|dos|tres|cuatro|cinco|seis|siete|ocho|nueve|diez|once|doce|quince|veinte|treinta|cuarenta y cinco|cuarenta)"
        fun value(s: String): Int? = s.toIntOrNull() ?: numberWords[s] ?: mapOf(
            "quince" to 15, "veinte" to 20, "treinta" to 30, "cuarenta" to 40, "cuarenta y cinco" to 45,
        )[s]
        val pre = "(?:en|dentro de|de aqui a)"
        Regex("\\b$pre (?:una? )?hora y media\\b").find(n)?.let { return 90 }
        Regex("\\b$pre media hora\\b").find(n)?.let { return 30 }
        Regex("\\b$pre (?:un )?cuarto de hora\\b").find(n)?.let { return 15 }
        Regex("\\b$pre (?:tres )?cuartos de hora\\b").find(n)?.let { return 45 }
        Regex("\\b$pre $num ?(minutos|minuto|mins|min)\\b").find(n)?.let { m -> return value(m.groupValues[1]) }
        Regex("\\b$pre $num ?(horas|hora|h)( y media)?\\b").find(n)?.let { m ->
            val h = value(m.groupValues[1]) ?: return null
            return h * 60 + if (m.groupValues[3].isNotEmpty()) 30 else 0
        }
        return null
    }

    /** Hora exacta de "en X minutos" (redondeada al minuto). */
    fun relativeEpoch(text: String, now: LocalDateTime): Long? {
        val m = relativeMinutes(text) ?: return null
        if (m <= 0 || m > 7 * 24 * 60) return null
        val t = now.plusMinutes(m.toLong()).withSecond(0).withNano(0)
        return t.atZone(zone).toInstant().toEpochMilli()
    }

    fun parseWhen(text: String, now: LocalDateTime): When {
        relativeMinutes(text)?.takeIf { it in 1..(7 * 24 * 60) }?.let { m ->
            val t = now.plusMinutes(m.toLong())
            return When(t.toLocalDate(), t.toLocalTime().withSecond(0).withNano(0))
        }
        val n = norm(text)
        val today = now.toLocalDate()
        var date: LocalDate? = null

        // dd/mm(/aaaa)
        Regex("\\b(\\d{1,2})[/.-](\\d{1,2})(?:[/.-](\\d{2,4}))?\\b").find(n)?.let { m ->
            val d = m.groupValues[1].toInt(); val mo = m.groupValues[2].toInt()
            val yRaw = m.groupValues[3]
            val y = when { yRaw.isEmpty() -> today.year; yRaw.length == 2 -> 2000 + yRaw.toInt(); else -> yRaw.toInt() }
            runCatching { LocalDate.of(y, mo, d) }.getOrNull()?.let {
                date = if (yRaw.isEmpty() && it.isBefore(today)) it.plusYears(1) else it
            }
        }
        // "el 12 de marzo", "12 de marzo"
        if (date == null) Regex("\\b(\\d{1,2}) de (${months.keys.joinToString("|")})\\b").find(n)?.let { m ->
            val d = m.groupValues[1].toInt(); val mo = months.getValue(m.groupValues[2])
            runCatching { LocalDate.of(today.year, mo, d) }.getOrNull()?.let {
                date = if (it.isBefore(today)) it.plusYears(1) else it
            }
        }
        // "el dia 12"
        if (date == null) Regex("\\bel dia (\\d{1,2})\\b").find(n)?.let { m ->
            val d = m.groupValues[1].toInt()
            runCatching { today.withDayOfMonth(d) }.getOrNull()?.let {
                date = if (it.isBefore(today)) it.plusMonths(1) else it
            }
        }
        if (date == null) {
            date = when {
                n.contains("pasado manana") -> today.plusDays(2)
                Regex("(?<!por la |de la |esta |la )\\bmanana\\b").containsMatchIn(n) -> today.plusDays(1)
                Regex("\\b(hoy|esta tarde|esta noche|esta manana)\\b").containsMatchIn(n) -> today
                n.contains("la semana que viene") || n.contains("la proxima semana") -> today.plusWeeks(1)
                else -> null
            }
        }
        if (date == null) {
            for ((name, dow) in weekdays) {
                if (Regex("\\b$name\\b").containsMatchIn(n)) {
                    var d = today
                    do { d = d.plusDays(1) } while (d.dayOfWeek != dow)
                    if (dow == today.dayOfWeek && Regex("\\beste $name\\b").containsMatchIn(n)) d = today
                    date = d
                    break
                }
            }
        }

        val time = parseTime(n)
        return When(date, time)
    }

    private fun parseTime(n: String): LocalTime? {
        val afternoon = Regex("\\b(de la tarde|de la noche|por la tarde|por la noche|esta tarde|esta noche|pm)\\b").containsMatchIn(n)
        val morning = Regex("\\b(de la manana|por la manana|esta manana|madrugada|am|a\\.m\\.)\\b").containsMatchIn(n)
        val eveningPlan = Regex("\\b(cena|cenar|cenamos|copas|copa|fiesta|concierto|discoteca|noche|cine|peli|pelicula|teatro|partido|botellon|bar)\\b").containsMatchIn(n)

        fun adjust(h: Int, m: Int): LocalTime? {
            var hour = h
            if (hour > 23 || m > 59) return null
            if (afternoon && hour < 12) hour += 12
            else if (!morning && hour in 1..7) hour += 12 // "a las 6" casi siempre es por la tarde
            else if (!morning && hour in 8..11 && eveningPlan) hour += 12 // "cenamos a las 9"
            return LocalTime.of(hour % 24, m)
        }

        Regex("\\b(\\d{1,2})[:.h](\\d{2})\\b").find(n)?.let { return adjust(it.groupValues[1].toInt(), it.groupValues[2].toInt()) }
        if (n.contains("mediodia")) return LocalTime.NOON
        val numAlt = (numberWords.keys + listOf("\\d{1,2}")).joinToString("|")
        Regex("\\b(?:a las|a la|sobre las|hacia las|desde las|a partir de las|para las|de las|hasta las) ($numAlt)(?: (y media|y cuarto|menos cuarto))?\\b")
            .find(n)?.let { m ->
                val raw = m.groupValues[1]
                val h = raw.toIntOrNull() ?: numberWords[raw] ?: return null
                return when (m.groupValues[2]) {
                    "y media" -> adjust(h, 30)
                    "y cuarto" -> adjust(h, 15)
                    "menos cuarto" -> adjust(h - 1, 45)
                    else -> adjust(h, 0)
                }
            }
        Regex("\\b(\\d{1,2}) ?(h|hrs|horas)\\b").find(n)?.let { return adjust(it.groupValues[1].toInt(), 0) }
        return null
    }

    fun toEpoch(w: When, now: LocalDateTime): Long? {
        if (w.isEmpty) return null
        val date = w.date ?: now.toLocalDate().let { d ->
            // solo hora: hoy si aún no ha pasado; si no, mañana
            if (w.time != null && w.time.isBefore(now.toLocalTime())) d.plusDays(1) else d
        }
        val time = w.time ?: LocalTime.of(9, 0)
        return date.atTime(time).atZone(zone).toInstant().toEpochMilli()
    }

    fun location(text: String): String? {
        // Artículo sin distinguir mayúsculas; segunda palabra del lugar solo si va en mayúscula ("Plaza Mayor").
        val m = Regex("(?i:\\ben (el|la|los|las|casa de|mi casa|tu casa))\\s*(\\p{L}+(?: \\p{Lu}\\p{L}+)?)")
            .find(text) ?: return null
        val art = m.groupValues[1].lowercase()
        val place = m.groupValues[2]
        if (norm(place).split(" ").first() in setOf("manana", "tarde", "noche", "semana", "que", "para", "hora", "medio")) return null
        return when (art) {
            "mi casa", "tu casa" -> art.replaceFirstChar { it.uppercase() }
            "casa de" -> "Casa de $place"
            else -> place.replaceFirstChar { it.uppercase() }
        }
    }

    private val leadingFillers = Regex(
        "^(oye|eh|hola|buenas|vale|ok|porfa|por favor|recuerdame que|recuerdame|recuerda que|recuerda|no te olvides de|no olvides|acuerdate de|apunta que|apunta|tengo que|tienes que|hay que|tenemos que|debo|debes)[,\\s]+",
        RegexOption.IGNORE_CASE,
    )

    /** Título corto a partir de una frase dicha/escrita por el usuario. */
    fun titleFromCommand(text: String): String {
        var t = text.trim().trim('"', '“', '”', '¿', '?', '¡', '!', '.')
        t = stripWhen(t)
        repeat(3) { t = t.replace(leadingFillers, "").trim(' ', ',') }
        // Quédate con la primera cláusula: "entregar el trabajo, no te olvides" → "entregar el trabajo"
        t = t.split(Regex("[,;.!?]")).firstOrNull { it.isNotBlank() }?.trim() ?: t
        t = t.replace(Regex("^(a |que |de )", RegexOption.IGNORE_CASE), "")
        t = t.replace(Regex("^(ponerme a|ponerse a|me toca|toca)\\s+", RegexOption.IGNORE_CASE), "")
        return capitalize(t.split(" ").filter { it.isNotBlank() }.take(7).joinToString(" ").ifBlank { text.take(40) })
    }

    /** Título corto para algo detectado en un mensaje de otra persona. */
    fun titleFromMessage(text: String, sender: String?): String {
        val n = norm(text)
        val who = sender?.takeIf { it.isNotBlank() && it.length < 30 }
        val loc = location(text)
        // Planes típicos: "¿cenamos el jueves…?" → "Cenar con Pablo"
        val activity = PLAN_VERBS.firstOrNull { (re, _) -> Regex(re).containsMatchIn(n) }?.second
        if (activity != null) {
            val place = loc?.let { l -> " · $l" }.orEmpty()
            return listOfNotNull(activity, who?.let { "con $it" }).joinToString(" ") + place
        }
        return when {
            Regex("\\b(quedamos|quedar|nos vemos|vemos)\\b").containsMatchIn(n) ->
                listOfNotNull(loc ?: "Quedar", who?.let { "con $it" }).joinToString(" ")
            Regex("\\b(cita|dentista|medico)\\b").containsMatchIn(n) -> loc?.let { "Cita · $it" } ?: "Cita"
            Regex("\\b(examen)\\b").containsMatchIn(n) -> "Examen"
            Regex("\\b(reunion|llamada)\\b").containsMatchIn(n) -> listOfNotNull("Reunión", who?.let { "con $it" }).joinToString(" ")
            else -> titleFromCommand(text)
        }
    }

    private val PLAN_VERBS = listOf(
        "\\b(cenamos|cenar|cena)\\b" to "Cenar",
        "\\b(comemos|comer|comida)\\b" to "Comer",
        "\\b(desayunamos|desayunar|desayuno)\\b" to "Desayunar",
        "\\b(tomamos algo|tomar algo|unas cañas|unas canas|un cafe|un café|cafe|café)\\b" to "Tomar algo",
        "\\b(cine|peli|pelicula)\\b" to "Cine",
        "\\b(gimnasio|gym|entrenar|entreno)\\b" to "Ir al gimnasio",
        "\\b(partido|futbol|padel|pádel)\\b" to "Deporte",
        "\\b(concierto)\\b" to "Concierto",
        "\\b(cumple|cumpleanos|cumpleaños)\\b" to "Cumpleaños",
        "\\b(estudiamos|estudiar|biblioteca)\\b" to "Estudiar",
    )

    private fun stripWhen(t: String): String {
        var s = t
        val patterns = listOf(
            "(en|dentro de|de aqu[ií] a) (una? )?(media hora|hora y media|cuartos? de hora)",
            "(en|dentro de|de aqu[ií] a) \\S+ ?(minutos|minuto|mins|min|horas|hora|h)( y media)?\\b",
            "(antes de|despues de|después de|hasta) las? \\S+( y media| y cuarto| menos cuarto)?",
            "(a partir de|desde|sobre|hacia|para) las? \\S+( y media| y cuarto| menos cuarto)?",
            "a las? \\S+( y media| y cuarto| menos cuarto)?",
            "\\d{1,2}[:.]\\d{2}",
            "(de|por) la (manana|mañana|tarde|noche)",
            "pasado (manana|mañana)", "\\b(manana|mañana|hoy|esta tarde|esta noche)\\b",
            "(el |este )?(lunes|martes|miercoles|miércoles|jueves|viernes|sabado|sábado|domingo)",
            "el \\d{1,2} de \\w+", "\\d{1,2}/\\d{1,2}(/\\d{2,4})?",
        )
        patterns.forEach { s = s.replace(Regex(it, RegexOption.IGNORE_CASE), " ") }
        return s.replace(Regex("\\s+"), " ").trim(' ', ',', '.')
    }

    private fun capitalize(s: String) = s.replaceFirstChar { it.titlecase() }

    /** Línea que es solo una hora ("14:06", "9:41 p. m."): relojes y horas de mensajes. */
    fun isClockOnly(line: String): Boolean =
        Regex("""^\s*\d{1,2}[:.]\d{2}(\s?[ap]\.?\s?m\.?)?\s*$""", RegexOption.IGNORE_CASE).matches(line)

    /** En capturas sin Nano: fecha u hora + algo que suene a plan o pendiente. */
    fun captureActionable(text: String): Boolean {
        val n = norm(text)
        val w = parseWhen(text, LocalDateTime.now(zone))
        if (w.date == null) return false
        val plan = planCues.any { Regex("\\b$it\\b").containsMatchIn(n) } ||
            Regex("\\b(entrada|vuelo|embarque|reserva|cita|evento|plazo|vencimiento|recogida|entrega)\\b").containsMatchIn(n)
        return plan || strongCues.any { n.contains(it) }
    }

    /** Extracción completa sin IA. */
    fun extract(text: String, sender: String?, fromUser: Boolean, now: LocalDateTime): TaskDraft? {
        val w = parseWhen(text, now)
        if (!fromUser && !mightBeActionable(text)) return null
        val title = if (fromUser) titleFromCommand(text) else titleFromMessage(text, sender)
        return TaskDraft(
            title = title,
            dueAt = toEpoch(w, now),
            remindBeforeMin = if (fromUser || relativeMinutes(text) != null) 0 else 15,
            location = location(text),
        )
    }
}
