package com.appnotis.agenda.widget

/**
 * Busca el código de verificación en el texto completo de un aviso (solo reglas, en local).
 *
 * No vale el primer número que aparezca: un correo trae también tu usuario, teléfonos, direcciones o
 * pedidos. Se miran todos los candidatos (cifras, letras o mezcla) y gana el que el propio texto
 * presenta como código. Si ninguno lo parece de verdad, mejor no enseñar nada que enseñar otro.
 */
object OtpDetector {
    data class Found(val code: String, val purpose: String, val validMs: Long)

    private fun rx(s: String) = Regex(s, RegexOption.IGNORE_CASE)

    private const val WORD = "(?:c[oó]digos?|codice|\\bcodi\\b|\\bcode\\b|passcode|\\bclave|\\bpin\\b|\\botp\\b|\\btoken\\b|contrase[nñ]a|password)"
    private val word = rx(WORD)
    private val intent = rx(
        "verific|verify|autentic|authentic|inici\\w* (?:de )?sesi[oó]n|log ?in\\b|sign ?in\\b|\\bacceso|\\bacceder|seguridad|security|" +
            "identidad|identity|un solo uso|one[- ]time|\\botp\\b|2fa|dos pasos|two[- ]step|confirm",
    )
    private val login = rx("sesi[oó]n|log ?in\\b|sign ?in\\b|acceso|acceder")
    private val promo = rx("descuento|promoci|cup[oó]n|discount|promo\\b|voucher|\\bdto\\b|rebaja|oferta")
    private val minutes = rx("(\\d{1,2})\\s*(?:min|minutos|minutes)\\b")

    // Fuera antes de buscar: enlaces, correos y «de 6 dígitos».
    private val noise = rx("https?://\\S+|www\\.\\S+|\\S+@\\S+\\.\\w+|\\b(?:de |of )?\\d{1,2}[- ](?:d[ií]gitos?|cifras|caracteres|digits?|characters?)\\b")
    private val stars = Regex("\\*+([A-Za-z0-9][A-Za-z0-9 -]{2,10}[A-Za-z0-9])\\*+")

    private val token = rx(
        // Ni usuarios (#12345), ni tarjetas (*1234), ni importes, fechas o trozos de un teléfono.
        "(?<![\\p{L}\\p{N}#@_*+&€$£/-])(?<!\\p{N}[.,:])(?<!\\d\\d )(?:[A-Z]-)?(" +
            "\\d{3,4}[ -]\\d{3,4}|\\d{2}[ -]\\d{2}[ -]\\d{2}|\\d(?: \\d){3,7}|" +
            "[A-Z0-9]{3,8}(?:-[A-Z0-9]{3,8}){1,3}|[A-Z0-9]{4,10})" +
            "(?![\\p{L}\\p{N}_@/]|[.,:-]\\p{N}| \\d\\d|\\s?(?:%|€|\\$|£|eur|h\\b|horas?\\b|hours?\\b|min|d[ií]as\\b|days\\b))",
    )

    // «Tu código para entrar es: …» y «código …»
    private val introEnd = rx("$WORD[^.!?\\d]{0,60}(?::|=|\\bes\\b|\\bis\\b|\\bson\\b)\\s*[\"'«“(]*$")
    private val introWord = rx("$WORD\\s+[\"'«“(]*$")
    // «… es tu código de Uber»
    private val after = rx("^[\"'»”)]*\\s*(?:es|is)\\s[^.!?\\d]{0,40}?$WORD")
    // «Usa … para verificar tu cuenta»
    private val useIt = rx("\\b(?:usa|use|utiliza|introduce|introduzca|ingresa|escribe|enter|type)\\s+[\"'«“(]*$")
    private val useFor = rx("^[\"'»”)]*\\s+(?:para|to)\\s+(?:verif|confirm|inici|acced|entrar|log|sign)")

    // Un código, pero de otra cosa.
    private val otherCode = rx("$WORD\\s+(?:de |del |de la |de tu |de su )?(?:postal|cliente|pedido|seguimiento|env[ií]o|descuento|promo\\w*|referencia|producto|art[ií]culo|swift|bic\\b|iban)[^.!?]{0,20}$")
    // Un número que ya tiene dueño.
    private val owned = rx(
        "(?:pedido|order|factura|invoice|referencia|\\bref|ticket|\\bcaso|\\bcase|tel[eé]fono|\\btel|tfno|llama al|postal|seguimiento|tracking|" +
            "tarjeta|\\bcard|terminad[ao]|acabad[ao]|ending|cuenta|account|cliente|customer|usuario|\\buser|\\bid|versi[oó]n|calle|avda)" +
            "\\s*(?:n[ºo°]\\.?|number|en|in|#|[.:])*\\s*$",
    )
    private val shout = setOf(
        "HOLA", "HELLO", "VERIFICAR", "VERIFY", "CONFIRMAR", "CONFIRM", "GRACIAS", "THANKS", "IMPORTANTE", "IMPORTANT", "SECRETO", "PERSONAL", "UNICO",
        "SEGURIDAD", "SECURITY", "CUENTA", "ACCOUNT", "ACCEDER", "ACCESO", "LOGIN", "ENTRAR", "CONTINUAR", "CONTINUE", "COPIAR", "COPY", "AQUI", "HERE",
        "AVISO", "NUNCA", "NEVER", "VALIDO", "VALID", "PARA", "ESTE", "THIS", "CODIGO", "CODE", "AYUDA", "HELP", "NUEVO",
    )

    fun find(text: String): Found? {
        if (!word.containsMatchIn(text) && !intent.containsMatchIn(text)) return null
        if (promo.containsMatchIn(text) && !intent.containsMatchIn(text)) return null
        val lines = text.replace(noise, " ").replace(stars, "$1").lines()
            .map { it.replace(Regex("[\\p{Z}\\t\\u200B-\\u200F\\uFEFF]+"), " ").trim() }.filter { it.isNotEmpty() }
        val subject = lines.firstOrNull()?.let { word.containsMatchIn(it) || intent.containsMatchIn(it) } == true

        var best: String? = null
        var top = MIN - 1
        lines.forEachIndexed { i, line ->
            token.findAll(line).forEach { m ->
                val s = score(m, line, lines.getOrNull(i - 1), lines.getOrNull(i + 1), subject)
                if (s > top) { top = s; best = m.groupValues[1] }
            }
        }
        val code = best?.let(::pretty) ?: return null
        val purpose = if (login.containsMatchIn(text)) "Para iniciar sesión" else "Código de verificación"
        val mins = minutes.find(text)?.groupValues?.get(1)?.toIntOrNull()?.coerceIn(1, 30) ?: 5
        return Found(code, purpose, mins * 60_000L)
    }

    private const val MIN = 5

    /** Cuánto dice el texto que este candidato es el código. 0 = ni hablar. */
    private fun score(m: MatchResult, line: String, prev: String?, next: String?, subject: Boolean): Int {
        val raw = m.groupValues[1]
        val solid = raw.filter { it.isLetterOrDigit() }
        val digits = solid.count { it.isDigit() }
        val lower = solid.any { it.isLowerCase() }
        val alone = line.trim('"', '\'', '«', '»', '“', '”', '(', ')', '.', ':', ' ') == m.value
        val before = line.substring(0, m.range.first).split(Regex("[.!?] ")).last()
        val behind = line.substring(m.range.last + 1).split(Regex("[.!?](?: |$)")).first()

        if (otherCode.containsMatchIn(before) || (alone && prev != null && otherCode.containsMatchIn(prev))) return 0
        val toldHere = introEnd.containsMatchIn(before)
        val toldAbove = alone && prev != null && word.containsMatchIn(prev)
        val told = toldHere || toldAbove || after.containsMatchIn(behind)
        val direct = told || introWord.containsMatchIn(before) || (useIt.containsMatchIn(before) && useFor.containsMatchIn(behind))
        if (!direct && owned.containsMatchIn(before)) return 0

        when {
            digits == solid.length -> {
                if (digits !in 4..8) return 0
                // Un año suelto ("2026") no es un código, salvo que lo digan claramente.
                if (digits == 4 && raw.length == 4 && raw.toInt() in 1990..2099 && !told) return 0
            }
            // Solo letras: en mayúsculas ("KXQTRM") o en grupos ("sparo-mivak-lumi"), y presentadas como código.
            digits == 0 -> if (!told || solid.uppercase() in shout || (lower && (!alone || raw.count { it == '-' } < 2))) return 0
            // Con minúsculas puede ser cualquier cosa ("iPhone15"): solo si lo presentan como código.
            lower -> if (!direct) return 0
        }

        var s = 0
        if (direct) s += 8
        else if (word.containsMatchIn(before) || word.containsMatchIn(behind)) s += 4
        if (alone) s += 2
        if (alone && next != null && word.containsMatchIn(next)) s += 3
        if (toldAbove && prev!!.endsWith(":")) s += 2
        if (subject) s += 2
        if (solid.length >= 6) s += 1
        return s
    }

    /** Las cifras se leen mejor en grupos; al copiar se quitan los espacios. */
    private fun pretty(raw: String): String {
        if (raw.any { it.isLetter() }) return raw
        val d = raw.filter { it.isDigit() }
        return when (d.length) { 6 -> "${d.take(3)} ${d.drop(3)}"; 8 -> "${d.take(4)} ${d.drop(4)}"; else -> d }
    }
}
