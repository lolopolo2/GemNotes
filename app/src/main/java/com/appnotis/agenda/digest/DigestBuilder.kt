package com.appnotis.agenda.digest

import android.content.Context
import android.util.Log
import com.appnotis.agenda.ai.NanoEngine
import com.appnotis.agenda.data.Fmt

/**
 * Resume las notificaciones de la noche.
 *  - [heuristic]: al instante y sin IA (puntúa por palabras clave, personas y llamadas).
 *  - [withNano]: Gemini Nano en el móvil; solo funciona con la app en pantalla.
 */
object DigestBuilder {
    private const val TAG = "DigestBuilder"

    // ---------------------------------------------------------------- reglas locales

    private val urgent = Regex("urgente|importante|asap|cuanto antes|ll[aá]mame|responde|emergencia", RegexOption.IGNORE_CASE)
    private val logistics = Regex("paquete|pedido|env[ií]o|entrega|repartidor|recogida|amazon|correos", RegexOption.IGNORE_CASE)
    private val money = Regex("pago|cargo|transferencia|factura|bizum|recibo|saldo|cobro|tarjeta", RegexOption.IGNORE_CASE)
    private val travel = Regex("vuelo|embarque|puerta|tren|reserva|check-?in|retraso|cancelad", RegexOption.IGNORE_CASE)
    private val plan = Regex("\\b\\d{1,2}[:h.]\\d{2}\\b|\\bmañana\\b|\\bhoy\\b|\\bquedamos\\b|\\bcita\\b|\\breuni[oó]n\\b", RegexOption.IGNORE_CASE)
    private val promo = Regex("oferta|descuento|promo|rebajas|newsletter|suscr[ií]bete|cup[oó]n|\\d+ ?%|gratis|novedades", RegexOption.IGNORE_CASE)
    private val counter = Regex("^\\d+ (mensajes|mensaje|notificaciones|correos) ", RegexOption.IGNORE_CASE)

    private fun score(n: NightNote): Int {
        val t = "${n.title.orEmpty()} ${n.text}"
        var s = 0
        if (n.isCall) s += 4
        if (n.isMessage) s += 2
        if ('@' in n.text) s += 3
        if (urgent.containsMatchIn(t)) s += 3
        if (logistics.containsMatchIn(t)) s += 2
        if (money.containsMatchIn(t)) s += 2
        if (travel.containsMatchIn(t)) s += 3
        if (plan.containsMatchIn(t)) s += 1
        if (promo.containsMatchIn(t)) s -= 4
        return s
    }

    /** Agrupa por conversación (app + remitente) y se queda con lo más relevante. */
    fun heuristic(since: Long, until: Long, notes: List<NightNote>): Digest {
        val clean = notes.filterNot { counter.containsMatchIn(it.text) }
        val apps = clean.groupBy { it.app }.mapValues { it.value.size }.entries.sortedByDescending { it.value }
        val footer = buildString {
            append("${clean.size} ${if (clean.size == 1) "aviso" else "avisos"} de ${apps.size} ${if (apps.size == 1) "app" else "apps"}")
            if (apps.isNotEmpty()) append(" · " + apps.take(3).joinToString(", ") { "${it.key} ${it.value}" })
        }
        if (clean.isEmpty()) {
            return Digest(since, until, "Noche tranquila", emptyList(), "Sin avisos mientras dormías", 0, notes = notes)
        }

        data class Group(val app: String, val who: String?, val items: List<NightNote>) {
            val best = items.maxBy { score(it) * 10 + (it.at / 60_000 % 10).toInt() }
            val score = items.maxOf { score(it) } + (items.size - 1).coerceAtMost(3)
        }
        val groups = clean.groupBy { it.app to it.title }
            .map { (k, v) -> Group(k.first, k.second, v.sortedBy { it.at }) }
            .sortedWith(compareByDescending<Group> { it.score }.thenByDescending { it.items.last().at })

        fun line(g: Group): String {
            val n = g.best
            val text = n.text.replace('\n', ' ').trim().take(90)
            return when {
                n.isCall -> "Llamada perdida${g.who?.let { " de $it" } ?: ""}"
                g.items.size > 1 && n.isMessage && g.who != null -> "${g.who} (${g.items.size}): $text"
                g.who != null -> "${g.who}: $text"
                else -> text
            }
        }

        val top = groups.first()
        val headline = when {
            top.best.isCall -> line(top)
            top.items.size > 1 && top.who != null && top.best.isMessage -> "${top.who} te escribió ${top.items.size} veces"
            else -> line(top)
        }
        val points = buildList {
            // Si el titular resume a varios mensajes, el primer punto enseña el más relevante.
            if (top.items.size > 1 && top.best.isMessage && !top.best.isCall) add(DigestPoint(top.app, top.best.text.take(90), 3, top.best.pkg, top.best.title))
            // Solo lo de verdad urgente (llamadas, o lo primero si puntúa alto) va en grande.
            groups.drop(1).take(4).forEachIndexed { k, g ->
                val w = when {
                    g.best.isCall -> 3
                    k == 0 && isEmpty() && g.score >= 4 -> 3
                    else -> weightFor(g.score).coerceAtMost(2)
                }
                add(DigestPoint(g.app, line(g), w, g.best.pkg, g.best.title))
            }
        }.take(4)
        return Digest(since, until, headline, points, footer, clean.size, notes = notes)
    }

    private fun weightFor(score: Int) = when {
        score >= 4 -> 3
        score >= 1 -> 2
        else -> 1
    }

    // ---------------------------------------------------------------- Gemini Nano

    /** Rehace el resumen con Nano. Lanza [NanoEngine.NanoException] si no se puede. */
    suspend fun withNano(base: Digest): Digest {
        val notes = base.notes
        if (notes.isEmpty()) return base
        val lines = notes.sortedBy { it.at }.takeLast(60).joinToString("\n") { n ->
            val who = n.title?.let { " · $it" } ?: ""
            val kind = if (n.isCall) " (llamada perdida)" else ""
            "[${Fmt.time(n.at)}] ${n.app}$who$kind: ${n.text.replace('\n', ' ').take(160)}"
        }.take(5_000)
        val prompt = """
            Eres el asistente de un móvil. Estas son las notificaciones que llegaron mientras su dueño dormía.
            Resúmelas en español para que lo vea nada más despertar. Prioriza lo que requiere acción o es de personas
            (mensajes, llamadas, citas, pagos, envíos, viajes). Ignora publicidad, ofertas y avisos repetidos.
            No inventes nada que no esté en las notificaciones.

            Responde SOLO con este formato, sin nada más:
            TITULAR: <lo más importante, máximo 9 palabras>
            PUNTO: <app> | <frase corta, máximo 14 palabras> | <importancia 1-3>
            (entre 2 y 4 líneas PUNTO, de más a menos importante)

            Notificaciones:
            $lines
        """.trimIndent()
        val out = NanoEngine.generate(prompt, maxTokens = 260, what = "Resumiendo tu noche…")
        Log.d(TAG, "Nano: ${out.length} car.")
        val d = parse(out, base) ?: base
        return d.copy(chats = chatSummaries(notes))
    }

    /**
     * Un resumen corto por cada chat con varios mensajes (como mucho 4), cada uno en su propia
     * petición: a Nano le salen mucho mejor las tareas pequeñas que un formato largo con todo junto.
     */
    private suspend fun chatSummaries(notes: List<NightNote>): Map<String, String> {
        val chats = notes.filter { it.isMessage && it.title != null }
            .groupBy { it.title!! }
            .filterValues { it.size >= 2 }
            .entries.sortedByDescending { it.value.size }.take(4)
        val out = mutableMapOf<String, String>()
        for ((name, msgs) in chats) {
            val app = msgs.first().app
            val lines = msgs.sortedBy { it.at }.takeLast(20).joinToString("\n") { "[${Fmt.time(it.at)}] ${it.text.replace('\n', ' ').take(200)}" }
            val prompt = """
                Estos son mensajes de $app del chat «$name» que llegaron mientras su dueño dormía.
                Resume en español, en UNA sola frase de máximo 25 palabras, qué se dijo y si hay que responder o hacer algo.
                No inventes nada. Responde solo con la frase.

                $lines
            """.trimIndent()
            val r = runCatching { NanoEngine.generate(prompt, maxTokens = 90, what = "Resumiendo el chat de $name…") }
            if (r.exceptionOrNull() is NanoEngine.NanoException) break // Nano no responde: se queda lo que haya
            val s = r.getOrNull()?.lines()?.map { it.trim().trim('"', '*', '«', '»') }?.firstOrNull { it.isNotBlank() }
            if (!s.isNullOrBlank()) out[name] = s.take(220)
        }
        return out
    }

    private fun parse(out: String, base: Digest): Digest? {
        var headline: String? = null
        val points = mutableListOf<DigestPoint>()
        out.lines().map { it.trim().trimStart('-', '*', ' ') }.forEach { l ->
            when {
                l.startsWith("TITULAR:", ignoreCase = true) -> headline = l.substringAfter(':').trim().trim('"', '*')
                l.startsWith("PUNTO:", ignoreCase = true) -> {
                    val parts = l.substringAfter(':').split('|').map { it.trim().trim('"', '*') }
                    if (parts.size >= 2 && parts[1].isNotBlank()) {
                        val w = parts.getOrNull(2)?.filter { it.isDigit() }?.toIntOrNull()?.coerceIn(1, 3) ?: 2
                        val app = parts[0].ifBlank { "·" }
                        // Nano solo da el nombre de la app: se busca de qué aviso viene para poder abrirlo.
                        val src = base.notes.filter { it.app.equals(app, ignoreCase = true) }
                            .let { ns -> ns.firstOrNull { n -> n.title != null && parts[1].contains(n.title, ignoreCase = true) } ?: ns.lastOrNull() }
                        points += DigestPoint(app, parts[1].take(110), w, src?.pkg, src?.title)
                    }
                }
            }
        }
        val h = headline?.takeIf { it.isNotBlank() } ?: return null
        return base.copy(headline = h.take(90), points = points.take(4).ifEmpty { base.points }, byNano = true)
    }
}
