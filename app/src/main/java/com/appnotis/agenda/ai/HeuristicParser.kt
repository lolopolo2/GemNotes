package com.appnotis.agenda.ai

import com.appnotis.agenda.data.Repeat
import java.text.Normalizer
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

/**
 * Reglas en español para fechas, horas, repeticiones y títulos. Mandan sobre lo que diga Nano cuando
 * el texto lo dice claro, y hacen todo el trabajo cuando Nano no está.
 */
object HeuristicParser {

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
    private val bigNumbers = mapOf(
        "quince" to 15, "veinte" to 20, "treinta" to 30, "cuarenta" to 40, "cuarenta y cinco" to 45,
    )
    private const val NUM = "(\\d{1,3}|una?|dos|tres|cuatro|cinco|seis|siete|ocho|nueve|diez|once|doce|quince|veinte|treinta|cuarenta y cinco|cuarenta)"
    private const val WEEKDAY = "(?:lunes|martes|miercoles|jueves|viernes|sabados?|domingos?)"

    fun norm(s: String): String =
        Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "")

    private fun has(n: String, re: String) = Regex(re).containsMatchIn(n)
    private fun value(s: String): Int? = s.toIntOrNull() ?: numberWords[s] ?: bigNumbers[s]

    data class When(val date: LocalDate?, val time: LocalTime?) {
        val isEmpty get() = date == null && time == null
    }

    /** ¿Tiene pinta de plan o de encargo? (Para los textos compartidos.) */
    fun mightBeActionable(text: String): Boolean {
        val n = norm(text)
        if (n.length < 6) return false
        val w = parseWhen(text, LocalDateTime.now())
        val strong = strongCues.any { n.contains(it) }
        val plan = planCues.any { has(n, "\\b$it\\b") }
        return strong || (plan && !w.isEmpty) || (w.time != null && w.date != null)
    }

    // ---- Lo que pide el usuario además de cuándo ----

    /** "cada día", "todos los lunes", "de lunes a viernes", "cada mes"… */
    fun repeat(text: String): Repeat? {
        val n = norm(text)
        return when {
            has(n, "\\b(cada ano|todos los anos|anualmente)\\b") -> Repeat.YEARLY
            has(n, "\\b(cada mes|todos los meses|mensualmente|cada dia \\d{1,2})\\b") -> Repeat.MONTHLY
            has(n, "\\b(entre semana|de lunes a viernes|(cada|todos los) dias? laborables?)\\b") -> Repeat.WEEKDAYS
            has(n, "\\b(cada|todos los) $WEEKDAY\\b|\\b(cada semana|todas las semanas|semanalmente)\\b") -> Repeat.WEEKLY
            has(n, "\\b(cada dia|todos los dias|a diario|diariamente|cada (noche|manana|tarde)|todas las (noches|mananas|tardes))\\b") -> Repeat.DAILY
            else -> null
        }
    }

    /** "ponme una alarma", "despiértame"… */
    fun wantsAlarm(text: String) = has(norm(text), "\\b(alarma|despiertame|despertarme|despertador)\\b")

    /** "apúntalo en el calendario", "en Google Calendar"… */
    fun wantsCalendar(text: String) = has(norm(text), "\\ben (el |mi )?(google )?(calendario|calendar)\\b")

    /** "sin fecha", "cuando pueda", "algún día"…: se queda sin día. */
    fun wantsNoDate(text: String) =
        has(norm(text), "\\b(sin fecha|sin prisas?|algun dia|cuando (pueda|puedas|tenga tiempo|tenga un rato))\\b")

    /** Antelación del aviso: "avísame media hora antes", "10 minutos antes", "un día antes". */
    fun leadMinutes(text: String): Int? {
        val n = norm(text)
        if (has(n, "\\bmedia hora antes\\b")) return 30
        if (has(n, "\\b(un )?cuarto de hora antes\\b")) return 15
        val m = Regex("\\b$NUM ?(minutos?|min|horas?|h|dias?) antes\\b").find(n) ?: return null
        val v = value(m.groupValues[1]) ?: return null
        val u = m.groupValues[2]
        return (when { u.startsWith("m") -> v; u.startsWith("h") -> v * 60; else -> v * 24 * 60 }).coerceAtMost(7 * 24 * 60)
    }

    fun saysMorning(text: String) = has(norm(text), MORNING)

    fun mentionsNumber(text: String): Boolean {
        val n = norm(text)
        return n.any { it.isDigit() } || has(n, "\\b(mediodia|medianoche)\\b") ||
            has(n, "\\b(las?|sobre|hacia) (${(numberWords.keys - "un").joinToString("|")})\\b")
    }

    // ---- Cuándo ----

    /**
     * Tiempo relativo: "en 5 minutos", "dentro de media hora", "en 2 horas", "en un rato".
     * Devuelve los minutos a sumar a la hora actual.
     */
    fun relativeMinutes(text: String): Int? {
        val n = norm(text)
        val pre = "(?:en|dentro de|de aqui a)"
        if (has(n, "\\b$pre un rat(o|ito)\\b")) return 60
        if (has(n, "\\b$pre (?:una? )?hora y media\\b")) return 90
        if (has(n, "\\b$pre media hora\\b")) return 30
        if (has(n, "\\b$pre tres cuartos de hora\\b")) return 45
        if (has(n, "\\b$pre (?:un )?cuarto de hora\\b")) return 15
        Regex("\\b$pre $NUM ?(minutos|minuto|mins|min)\\b").find(n)?.let { return value(it.groupValues[1]) }
        Regex("\\b$pre $NUM ?(horas|hora|h)( y media)?\\b").find(n)?.let { m ->
            val h = value(m.groupValues[1]) ?: return null
            return h * 60 + if (m.groupValues[3].isNotEmpty()) 30 else 0
        }
        return null
    }

    fun parseWhen(text: String, now: LocalDateTime): When {
        relativeMinutes(text)?.takeIf { it in 1..(7 * 24 * 60) }?.let { m ->
            val t = now.plusMinutes(m.toLong())
            return When(t.toLocalDate(), t.toLocalTime().withSecond(0).withNano(0))
        }
        val n = norm(text)
        return When(parseDate(n, now.toLocalDate()), parseTime(n) ?: partOfDay(n))
    }

    private fun parseDate(n: String, today: LocalDate): LocalDate? {
        // dd/mm(/aaaa)
        Regex("\\b(\\d{1,2})[/-](\\d{1,2})(?:[/-](\\d{2,4}))?\\b").find(n)?.let { m ->
            val yRaw = m.groupValues[3]
            val y = when { yRaw.isEmpty() -> today.year; yRaw.length == 2 -> 2000 + yRaw.toInt(); else -> yRaw.toInt() }
            runCatching { LocalDate.of(y, m.groupValues[2].toInt(), m.groupValues[1].toInt()) }.getOrNull()?.let {
                return if (yRaw.isEmpty() && it.isBefore(today)) it.plusYears(1) else it
            }
        }
        // "el 12 de marzo", "12 de marzo"
        Regex("\\b(\\d{1,2}|uno|primero) de (${months.keys.joinToString("|")})\\b").find(n)?.let { m ->
            val d = m.groupValues[1].toIntOrNull() ?: 1
            runCatching { LocalDate.of(today.year, months.getValue(m.groupValues[2]), d) }.getOrNull()?.let {
                return if (it.isBefore(today)) it.plusYears(1) else it
            }
        }
        // "el día 12", "cada día 5"
        Regex("\\b(?:el|cada) dia (\\d{1,2})\\b").find(n)?.let { m ->
            runCatching { today.withDayOfMonth(m.groupValues[1].toInt()) }.getOrNull()?.let {
                return if (it.isBefore(today)) it.plusMonths(1) else it
            }
        }
        // "en 3 días", "dentro de dos semanas"
        Regex("\\b(?:en|dentro de|de aqui a) $NUM (dias?|semanas?)\\b").find(n)?.let { m ->
            value(m.groupValues[1])?.let { v -> return today.plusDays(v.toLong() * if (m.groupValues[2].startsWith("s")) 7 else 1) }
        }
        if (n.contains("pasado manana")) return today.plusDays(2)
        if (has(n, "(?<!por la |de la |esta |la |cada )\\bmanana\\b")) return today.plusDays(1)
        if (has(n, "\\b(hoy|esta tarde|esta noche|esta manana)\\b")) return today
        for ((name, dow) in weekdays) {
            if (!has(n, "\\b${name}s?\\b")) continue
            var d = today
            do { d = d.plusDays(1) } while (d.dayOfWeek != dow)
            if (dow == today.dayOfWeek && has(n, "\\beste $name\\b")) d = today
            return d
        }
        if (n.contains("fin de semana") || has(n, "\\bel finde\\b")) {
            var d = today
            while (d.dayOfWeek != DayOfWeek.SATURDAY) d = d.plusDays(1)
            return d
        }
        if (n.contains("la semana que viene") || n.contains("la proxima semana")) return today.plusWeeks(1)
        return null
    }

    private const val AFTERNOON = "\\b(de la tarde|de la noche|por la tarde|por la noche|esta tarde|esta noche|pm|cada (tarde|noche)|todas las (tardes|noches))\\b"
    private const val MORNING = "\\b(de la manana|por la manana|esta manana|madrugada|am|a\\.m\\.|cada manana|todas las mananas|despiertame|despertarme|despertador)\\b"
    private const val EVENING_PLAN = "\\b(cena|cenar|cenamos|copas|copa|fiesta|concierto|discoteca|noche|cine|peli|pelicula|teatro|partido|botellon|bar)\\b"

    private fun parseTime(n: String): LocalTime? {
        val afternoon = has(n, AFTERNOON)
        val morning = has(n, MORNING)
        val evening = has(n, EVENING_PLAN)

        fun adjust(h: Int, m: Int): LocalTime? {
            var hour = h
            if (hour > 23 || m > 59 || hour < 0) return null
            if (hour == 12 && has(n, "\\bde la noche\\b")) return LocalTime.of(23, 59)
            if (afternoon && hour < 12) hour += 12
            else if (!morning && hour in 1..7) hour += 12 // "a las 6" casi siempre es por la tarde
            else if (!morning && hour in 8..11 && evening) hour += 12 // "cenamos a las 9"
            return LocalTime.of(hour % 24, m)
        }

        Regex("\\b(\\d{1,2})[:.h](\\d{2})\\b").find(n)?.let { return adjust(it.groupValues[1].toInt(), it.groupValues[2].toInt()) }
        val numAlt = (numberWords.keys + listOf("\\d{1,2}")).joinToString("|")
        Regex("\\b(?:a las|a la|sobre las|hacia las|desde las|a partir de las|para las|de las|antes de las|hasta las) ($numAlt)(?: (y media|y cuarto|menos cuarto|y diez|y veinte|menos diez|menos veinte))?\\b")
            .find(n)?.let { m ->
                val raw = m.groupValues[1]
                val h = raw.toIntOrNull() ?: numberWords[raw] ?: return null
                return when (m.groupValues[2]) {
                    "y media" -> adjust(h, 30)
                    "y cuarto" -> adjust(h, 15)
                    "y diez" -> adjust(h, 10)
                    "y veinte" -> adjust(h, 20)
                    "menos cuarto" -> adjust(h - 1, 45)
                    "menos diez" -> adjust(h - 1, 50)
                    "menos veinte" -> adjust(h - 1, 40)
                    else -> adjust(h, 0)
                }
            }
        Regex("(?<!en |dentro de )\\b(\\d{1,2}) ?(h|hrs|horas)\\b(?! antes)").find(n)?.let { return adjust(it.groupValues[1].toInt(), 0) }
        if (has(n, "\\b(al|a) mediodia\\b")) return LocalTime.of(14, 0)
        return null
    }

    /** Sin hora exacta pero con el momento del día: "esta noche" → 21:00, "por la tarde" → 18:00. */
    private fun partOfDay(n: String): LocalTime? = when {
        has(n, "\\b(esta noche|por la noche|cada noche|todas las noches)\\b") -> LocalTime.of(21, 0)
        has(n, "\\b(esta tarde|por la tarde|cada tarde|todas las tardes)\\b") -> LocalTime.of(18, 0)
        has(n, "\\b(esta manana|por la manana|cada manana|todas las mananas)\\b") -> LocalTime.of(9, 0)
        else -> null
    }

    /** ¿La hora sale solo del momento del día («esta tarde») y no de una hora dicha? */
    fun isGuessedTime(text: String): Boolean = norm(text).let { relativeMinutes(text) == null && parseTime(it) == null && partOfDay(it) != null }

    /** Si la frase empieza por el día («mañana llamar a Ana y comprar pan»), vale para todo lo que sigue. */
    fun leadingDate(text: String, now: LocalDateTime): LocalDate? {
        val n = norm(text).trimStart()
        val head = Regex("^(pasado manana|manana|hoy|(el |este )?(lunes|martes|miercoles|jueves|viernes|sabado|domingo)|el \\d{1,2} de \\w+|el dia \\d{1,2})\\b").find(n) ?: return null
        return parseDate(head.value, now.toLocalDate())
    }

    fun location(text: String): String? {
        // Artículo sin distinguir mayúsculas; segunda palabra del lugar solo si va en mayúscula ("Plaza Mayor").
        val m = Regex("(?i:\\ben (el|la|los|las|casa de|mi casa|tu casa))\\s*(\\p{L}+(?: \\p{Lu}\\p{L}+)?)")
            .find(text) ?: return null
        val art = m.groupValues[1].lowercase()
        val place = m.groupValues[2]
        if (norm(place).split(" ").first() in setOf("manana", "tarde", "noche", "semana", "que", "para", "hora", "medio", "calendario", "calendar", "google", "movil", "finde", "fin")) return null
        return when (art) {
            "mi casa", "tu casa" -> art.replaceFirstChar { it.uppercase() }
            "casa de" -> "Casa de $place"
            else -> place.replaceFirstChar { it.uppercase() }
        }
    }

    // ---- Separar y titular ----

    private val infinitive = Regex("^[a-z]{1,}(ar|er|ir)(me|te|le|les|lo|la|los|las|se|nos|selo|sela|melo|mela)?$")
    private val notVerbs = setOf("ayer", "mar", "bar", "mujer", "taller", "lugar", "hogar", "par", "azucar", "collar", "militar", "escolar")

    /** ¿Este trozo es una tarea por sí solo? ("comprar pan" sí; "leche" o "media" no). */
    private fun startsTask(part: String): Boolean {
        val clean = part.trim().replace(leadingFillers, "").trim()
        val first = clean.substringBefore(' ')
        val n = norm(part.trim())
        if (first.isNotEmpty() && first[0].isLowerCase() && norm(first).let { infinitive.matches(it) && it !in notVerbs }) return true
        if (strongCues.any { n.startsWith(it) } || has(n, "^(tambien|ponme|pon|avisame|despiertame|quedar|crea|anade)\\b")) return true
        // "…y mañana a las 5 el dentista": empieza por el día y dice algo más.
        return leadingDate(part, LocalDateTime.now()) != null && stripWhen(part).length >= 4
    }

    /** Parte "llamar a Ana a las 5 y comprar pan" en sus tareas, sin romper "comprar pan y leche". */
    fun splitCommand(text: String): List<String> {
        val pieces = text.trim().split(Regex("(?i)\\s+y\\s+|\\s*[,;\\n]+\\s*(?:y\\s+)?|\\.\\s+")).filter { it.isNotBlank() }
        if (pieces.size < 2) return listOf(text.trim())
        val out = mutableListOf<String>()
        var from = 0
        for (p in pieces) {
            val at = text.indexOf(p, from).coerceAtLeast(0)
            from = at + p.length
            // «…y avísame media hora antes» habla de la tarea anterior.
            val aboutPrevious = leadMinutes(p) != null
            if (out.isEmpty() || (startsTask(p) && !aboutPrevious)) out += p
            else {
                // Se pega al anterior tal como estaba escrito, con su «y» o su coma.
                val prev = out.removeAt(out.lastIndex)
                val start = text.lastIndexOf(prev, at).coerceAtLeast(0)
                out += text.substring(start, from)
            }
        }
        return out.map { it.trim(' ', ',', ';') }.filter { it.isNotBlank() }
    }

    private val leadingFillers = Regex(
        "^(oye|eh|hola|buenas|vale|ok|porfa|por favor|tambi[eé]n|luego|despu[eé]s|y|" +
            "recu[eé]rdame que|recu[eé]rdame|recuerda que|recuerda|no te olvides de|no olvides|acu[eé]rdate de|av[ií]same de que|av[ií]same de|av[ií]same para|av[ií]same|" +
            "ap[uú]ntame que|ap[uú]ntame|apunta que|apunta|an[oó]tame|anota|a[nñ][aá]de|guarda|" +
            "(?:ponme|pon|crea|cr[eé]ame|hazme|programa)(?: una?)? (?:recordatorio|alarma|tarea|aviso|nota)(?: (?:para|de|que))?|" +
            "tengo que|tienes que|hay que|tenemos que|debo|debes)(?=[,\\s]|$)[,\\s]*",
        RegexOption.IGNORE_CASE,
    )

    /** Título corto a partir de una frase dicha o escrita. */
    fun titleFromCommand(text: String): String {
        var t = text.trim().trim('"', '“', '”', '¿', '?', '¡', '!', '.')
        t = stripWhen(t)
        repeat(4) { t = t.replace(leadingFillers, "").trim(' ', ',', '.') }
        // Quédate con la primera cláusula: "entregar el trabajo, no te olvides" → "entregar el trabajo"
        t = t.split(Regex("[,;.!?]")).firstOrNull { it.isNotBlank() }?.trim() ?: t
        t = t.replace(Regex("^(a|que|de|para|el|la|los|las) (?=\\S)", RegexOption.IGNORE_CASE), "")
        t = t.replace(Regex("^(ponerme a|ponerse a|me toca|toca)\\s+", RegexOption.IGNORE_CASE), "")
        t = t.replace(Regex("^despi[eé]rtame", RegexOption.IGNORE_CASE), "Despertarme")
        t = t.replace(Regex("\\s+(y|a|de|para|en|que)$", RegexOption.IGNORE_CASE), "")
        val words = t.split(" ").filter { it.isNotBlank() }.take(12).joinToString(" ")
        return capitalize(words.ifBlank { if (wantsAlarm(text)) "Alarma" else text.trim().take(60) })
    }

    /** Título corto para un texto compartido. */
    fun titleFromMessage(text: String): String {
        val n = norm(text)
        val loc = location(text)
        val activity = PLAN_VERBS.firstOrNull { (re, _) -> has(n, re) }?.second
        if (activity != null) return activity + loc?.let { " · $it" }.orEmpty()
        return when {
            has(n, "\\b(quedamos|quedar|nos vemos|vemos)\\b") -> listOfNotNull("Quedar", loc).joinToString(" · ")
            has(n, "\\b(cita|dentista|medico)\\b") -> listOfNotNull("Cita", loc).joinToString(" · ")
            has(n, "\\bexamen\\b") -> "Examen"
            has(n, "\\b(reunion|llamada)\\b") -> "Reunión"
            else -> titleFromCommand(text)
        }
    }

    private val PLAN_VERBS = listOf(
        "\\b(cenamos|cenar|cena)\\b" to "Cenar",
        "\\b(comemos|comer|comida)\\b" to "Comer",
        "\\b(desayunamos|desayunar|desayuno)\\b" to "Desayunar",
        "\\b(tomamos algo|tomar algo|unas canas|un cafe|cafe)\\b" to "Tomar algo",
        "\\b(cine|peli|pelicula)\\b" to "Cine",
        "\\b(gimnasio|gym|entrenar|entreno)\\b" to "Ir al gimnasio",
        "\\b(partido|futbol|padel)\\b" to "Deporte",
        "\\bconcierto\\b" to "Concierto",
        "\\b(cumple|cumpleanos)\\b" to "Cumpleaños",
        "\\b(estudiamos|estudiar|biblioteca)\\b" to "Estudiar",
    )

    private val whenPatterns: List<Regex> = run {
        val day = "(?:lunes|martes|mi[eé]rcoles|jueves|viernes|s[aá]bados?|domingos?)"
        val tail = "(?: y media| y cuarto| menos cuarto| y diez| y veinte| menos diez| menos veinte)?"
        listOf(
            "(?:y )?(?:av[ií]same|recu[eé]rdamelo|recu[eé]rdame)? ?(?:media hora|(?:un )?cuarto de hora|\\S+ ?(?:minutos?|min|horas?|d[ií]as?)) antes",
            "(?:ap[uú]ntalo |gu[aá]rdalo |ponlo )?(?:tambi[eé]n )?en (?:el |mi )?(?:google )?(?:calendario|calendar)",
            "\\b(?:cada|todos los) d[ií]as? laborables?", "\\bentre semana\\b", "\\bde lunes a viernes\\b",
            "\\bcada d[ií]a \\d{1,2}\\b", "\\bcada (?:d[ií]a|semana|mes|a[nñ]o|noche|ma[nñ]ana|tarde|$day)",
            "\\btodos los (?:d[ií]as|meses|a[nñ]os|$day)", "\\btodas las (?:semanas|noches|ma[nñ]anas|tardes)", "\\ba diario\\b",
            "\\b(?:sin fecha|sin prisas?|alg[uú]n d[ií]a|cuando (?:pueda|puedas|tenga tiempo|tenga un rato))",
            "\\b(?:en|dentro de|de aqu[ií] a) un rat(?:o|ito)\\b",
            "\\b(?:en|dentro de|de aqu[ií] a) (?:una? |tres )?(?:media hora|hora y media|cuartos? de hora)",
            "\\b(?:en|dentro de|de aqu[ií] a) \\S+ ?(?:minutos?|mins|min|horas?|h|d[ií]as?|semanas?)\\b(?: y media)?",
            "\\b(?:antes de|despu[eé]s de|hasta|a partir de|desde|sobre|hacia|para) las? (?:\\d\\S*|${numberWords.keys.joinToString("|")})\\b$tail",
            "\\ba las? (?:\\d\\S*|${numberWords.keys.joinToString("|")})\\b$tail",
            "\\b\\d{1,2}[:.]\\d{2}\\b", "\\bal mediod[ií]a\\b",
            "\\b(?:de|por) la (?:ma[nñ]ana|tarde|noche)\\b",
            "\\bpasado ma[nñ]ana\\b", "\\b(?:hoy|esta tarde|esta noche|esta ma[nñ]ana)\\b", "(?<!la )\\bma[nñ]ana\\b",
            "\\b(?:el |este |para el )?pr[oó]ximo $day", "\\b(?:para )?(?:el |este |los )?$day\\b(?: que viene)?",
            "\\b(?:para )?(?:el|este) (?:finde|fin de semana)", "\\bla (?:semana que viene|pr[oó]xima semana)",
            "\\b(?:para )?el d[ií]a \\d{1,2}\\b", "\\b(?:para )?(?:el )?(?:\\d{1,2}|uno|primero) de (?:${months.keys.joinToString("|")})\\b(?: de \\d{4})?",
            "\\b\\d{1,2}/\\d{1,2}(?:/\\d{2,4})?\\b",
        ).map { Regex(it, RegexOption.IGNORE_CASE) }
    }

    private fun stripWhen(t: String): String {
        var s = t
        whenPatterns.forEach { s = s.replace(it, " ") }
        return s.replace(Regex("\\s+"), " ").replace(" ,", ",").trim(' ', ',', '.')
    }

    private fun capitalize(s: String) = s.replaceFirstChar { it.titlecase() }
}
