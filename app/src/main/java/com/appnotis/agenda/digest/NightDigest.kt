package com.appnotis.agenda.digest

import android.content.Context
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File

/** Una notificación que llegó con la pantalla apagada (solo texto, sin adjuntos). */
@Serializable
data class NightNote(
    val app: String,
    val pkg: String,
    /** Remitente o asunto ("Marta", "Pádel jueves", "Tu pedido"). */
    val title: String?,
    val text: String,
    val at: Long,
    /** Mensaje de una persona (estilo conversación). */
    val isMessage: Boolean = false,
    /** Llamada perdida. */
    val isCall: Boolean = false,
)

/** Un punto del resumen; [weight] 3 = importante, 2 = normal, 1 = de pasada. */
@Serializable
data class DigestPoint(
    val app: String,
    val text: String,
    val weight: Int = 2,
    /** De qué app y conversación viene, para abrirla desde «Tu noche». */
    val pkg: String? = null,
    val title: String? = null,
) {
    val initial: String get() = app.trim().take(1).uppercase().ifEmpty { "·" }
}

/** El resumen de la noche. Lo hacen primero las reglas locales y luego Gemini Nano. */
@Serializable
data class Digest(
    val since: Long,
    val until: Long,
    val headline: String,
    val points: List<DigestPoint>,
    /** "23 avisos de 6 apps · WhatsApp 12, Gmail 5". */
    val footer: String,
    val total: Int,
    val byNano: Boolean = false,
    val notes: List<NightNote> = emptyList(),
    val createdAt: Long = System.currentTimeMillis(),
    /** Resumen de cada chat (nombre del chat → qué se dijo), hecho por Gemini Nano. */
    val chats: Map<String, String> = emptyMap(),
)

/**
 * Notificaciones nocturnas y su resumen. Todo vive en ficheros privados de la app y caduca
 * a las [KEEP_MS]: nada sale del móvil.
 */
object NightDigest {
    private const val TAG = "NightDigest"
    private const val MAX_NOTES = 300
    private const val KEEP_MS = 36 * 3_600_000L

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val lock = Mutex()

    private val _digest = MutableStateFlow<Digest?>(null)
    /** Resumen vigente (null si no hay o ya caducó). */
    val digest: StateFlow<Digest?> = _digest.asStateFlow()
    private var loaded = false

    private fun inboxFile(ctx: Context) = File(ctx.filesDir, "night_inbox.json")
    private fun digestFile(ctx: Context) = File(ctx.filesDir, "night_digest.json")

    // ---------------------------------------------------------------- buzón

    suspend fun add(ctx: Context, note: NightNote) = lock.withLock {
        val now = System.currentTimeMillis()
        val list = readInbox(ctx).filter { now - it.at < KEEP_MS }.toMutableList()
        // La misma notificación se repite al actualizarse (contadores, "3 mensajes nuevos"): se queda la última.
        list.removeAll { it.pkg == note.pkg && it.title == note.title && it.text == note.text }
        list += note
        writeInbox(ctx, list.takeLast(MAX_NOTES))
    }

    suspend fun inbox(ctx: Context, since: Long): List<NightNote> = lock.withLock {
        readInbox(ctx).filter { it.at >= since }
    }

    suspend fun clearInbox(ctx: Context) = lock.withLock { inboxFile(ctx).delete() }

    private fun readInbox(ctx: Context): List<NightNote> = runCatching {
        val f = inboxFile(ctx)
        if (f.exists()) json.decodeFromString(ListSerializer(NightNote.serializer()), f.readText()) else emptyList()
    }.getOrElse { Log.w(TAG, "Buzón ilegible", it); emptyList() }

    private fun writeInbox(ctx: Context, list: List<NightNote>) {
        // Se escribe aparte y se cambia de nombre: si el proceso muere a medias, el buzón no queda roto.
        runCatching {
            val tmp = File(ctx.filesDir, "night_inbox.json.tmp")
            tmp.writeText(json.encodeToString(ListSerializer(NightNote.serializer()), list))
            if (!tmp.renameTo(inboxFile(ctx))) error("rename")
        }.onFailure { Log.w(TAG, "No pude guardar el buzón", it) }
    }

    // ---------------------------------------------------------------- resumen

    fun current(ctx: Context): Digest? {
        if (!loaded) {
            loaded = true
            _digest.value = runCatching {
                val f = digestFile(ctx)
                if (f.exists()) json.decodeFromString(Digest.serializer(), f.readText()) else null
            }.getOrNull()
        }
        val d = _digest.value ?: return null
        if (System.currentTimeMillis() - d.until > KEEP_MS) { save(ctx, null); return null }
        return d
    }

    fun save(ctx: Context, d: Digest?) {
        loaded = true
        _digest.value = d
        runCatching {
            if (d == null) digestFile(ctx).delete()
            else digestFile(ctx).writeText(json.encodeToString(Digest.serializer(), d))
        }.onFailure { Log.w(TAG, "No pude guardar el resumen", it) }
    }
}
