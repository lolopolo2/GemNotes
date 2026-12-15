package com.appnotis.agenda.ai

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.util.Log
import com.appnotis.agenda.AppNotisApp
import com.appnotis.agenda.data.Capture
import com.appnotis.agenda.data.Origin
import com.appnotis.agenda.data.Suggestion
import com.appnotis.agenda.data.SuggestionStatus
import com.appnotis.agenda.notify.Notifier
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

/**
 * Orquesta el análisis de mensajes y capturas: decide, crea la propuesta y avisa.
 */
object Analyzer {
    private const val TAG = "Analyzer"
    private val store get() = AppNotisApp.store
    private val recognizer by lazy { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }

    /** Clave de "ya visto" solo por texto: así la notificación y la pantalla no lo analizan dos veces. */
    fun seenKey(text: String) = "msg|" + text.trim().lowercase().replace(Regex("\\s+"), " ").hashCode()

    /** Mensaje entrante (WhatsApp, Telegram, Mensajes…). */
    suspend fun analyzeMessage(ctx: Context, appLabel: String?, sender: String?, text: String): List<Suggestion> {
        if (!HeuristicParser.mightBeActionable(text)) return emptyList()
        Log.d(TAG, "Analizando mensaje (${text.length} car.)")
        val ex = TaskExtractor.fromMessage(text, sender, appLabel)
        Log.d(TAG, "Mensaje analizado (nano=${ex.byNano}, fallo=${ex.nanoFailure}, planes=${ex.drafts.size})")
        if (!ex.actionable) return emptyList()
        return ex.drafts.map { d ->
            val s = Suggestion(
                title = d.title,
                dueAt = d.dueAt,
                remindBeforeMin = if (d.dueAt != null) d.remindBeforeMin.coerceAtLeast(0) else 0,
                location = d.location,
                origin = Origin.NOTIFICATION,
                sourceApp = appLabel,
                sender = sender,
                originalText = text,
                byNano = ex.byNano,
            )
            store.upsertSuggestion(s)
            // Encima de lo que estés haciendo (píldora) si el servicio de accesibilidad está activo;
            // si no, la notificación de siempre.
            if (!com.appnotis.agenda.overlay.PlanOverlay.present(ctx, s)) Notifier.showSuggestion(ctx, s)
            s
        }
    }

    /** Captura nueva (o compartida): OCR local + Nano. */
    suspend fun analyzeCapture(ctx: Context, uri: Uri, takenAt: Long, notify: Boolean = true): Capture? {
        val existing = store.current.captures.firstOrNull { it.uri == uri.toString() }
        // Sin barra de estado ni barra de gestos: su hora ("14:06") no es un plan.
        val bmp = loadBitmap(ctx, uri)?.let(::cropChrome) ?: return null
        val ocr = existing?.ocrText?.takeIf { it.isNotBlank() } ?: runCatching {
            recognizer.process(InputImage.fromBitmap(bmp, 0)).await().text
        }.getOrDefault("")
        val ex = TaskExtractor.fromCapture(ocr, bmp)
        var capture = (existing ?: Capture(uri = uri.toString(), takenAt = takenAt)).copy(
            ocrText = ocr,
            title = ex.title ?: existing?.title,
            summary = ex.summary ?: existing?.summary,
            category = ex.category ?: existing?.category,
            byNano = ex.byNano,
        )
        val d = ex.drafts.firstOrNull()
        if (ex.actionable && d != null && capture.suggestionId == null) {
            val s = Suggestion(
                title = d.title,
                dueAt = d.dueAt,
                remindBeforeMin = d.remindBeforeMin,
                location = d.location,
                summary = ex.summary,
                origin = Origin.SCREENSHOT,
                originalText = ex.summary ?: ocr.take(200),
                imageUri = uri.toString(),
                byNano = ex.byNano,
            )
            store.upsertSuggestion(s)
            capture = capture.copy(suggestionId = s.id)
            if (notify) Notifier.showSuggestion(ctx, s)
        }
        store.upsertCapture(capture)
        return capture
    }

    /**
     * Al abrir la app (primer plano) Nano sí puede ejecutarse: repasamos lo que en
     * segundo plano solo pudieron analizar las reglas locales.
     */
    suspend fun refinePending(ctx: Context) {
        if (NanoEngine.refresh() != NanoEngine.Status.AVAILABLE) return
        val cutoff = System.currentTimeMillis() - 3 * 24 * 3600_000L
        val pending = store.current.suggestions.filter {
            it.status == SuggestionStatus.PENDING && !it.byNano && it.origin == Origin.NOTIFICATION && it.createdAt > cutoff
        }
        for (s in pending) {
            when (val r = refine(ctx, s.id)) {
                is Refined.Failed -> break // Nano no responde: lo dejamos para otro momento
                is Refined.NothingToDo -> {
                    store.setSuggestionStatus(s.id, SuggestionStatus.DISMISSED)
                    Notifier.cancel(ctx, Notifier.suggestionNotifId(s.id))
                }
                is Refined.Updated -> Unit
            }
        }
        // Capturas desactivadas: no se vuelve a leer ninguna imagen guardada.
        if (!store.current.settings.screenshotsEnabled) return
        val captures = store.current.captures.filter { !it.byNano }.take(10)
        for (c in captures) {
            val r = runCatching { analyzeCapture(ctx, Uri.parse(c.uri), c.takenAt, notify = false) }.getOrNull()
            if (r == null || !r.byNano) break
        }
    }

    sealed interface Refined {
        data class Updated(val suggestion: Suggestion) : Refined
        /** Nano cree que no hay nada que apuntar. */
        data class NothingToDo(val suggestion: Suggestion) : Refined
        data class Failed(val failure: NanoEngine.Failure?) : Refined
    }

    /** Vuelve a pasar una propuesta por Gemini Nano (requiere la app visible). */
    suspend fun refine(ctx: Context, id: String): Refined {
        val s = store.suggestion(id) ?: return Refined.Failed(null)
        val ex = when (s.origin) {
            Origin.SCREENSHOT -> {
                val cap = store.current.captures.firstOrNull { it.suggestionId == id }
                val bmp = s.imageUri?.let { loadBitmap(ctx, Uri.parse(it)) }?.let(::cropChrome)
                TaskExtractor.fromCapture(cap?.ocrText ?: s.originalText, bmp)
            }
            else -> TaskExtractor.fromMessage(s.originalText, s.sender, s.sourceApp)
        }
        if (!ex.byNano) return Refined.Failed(ex.nanoFailure)
        val d = ex.drafts.firstOrNull() ?: return Refined.NothingToDo(s)
        if (!ex.actionable) return Refined.NothingToDo(s)
        val updated = s.copy(
            title = d.title, dueAt = d.dueAt ?: s.dueAt, remindBeforeMin = d.remindBeforeMin,
            location = d.location ?: s.location, summary = ex.summary ?: s.summary, byNano = true,
        )
        store.upsertSuggestion(updated)
        if (s.origin == Origin.SCREENSHOT) {
            store.current.captures.firstOrNull { it.suggestionId == id }?.let { c ->
                store.upsertCapture(c.copy(title = ex.title ?: c.title, summary = ex.summary ?: c.summary, category = ex.category ?: c.category, byNano = true))
            }
        }
        return Refined.Updated(updated)
    }

    /** Recorta la barra de estado (arriba) y la de navegación (abajo) de una captura. */
    fun cropChrome(b: Bitmap): Bitmap {
        if (b.height < b.width) return b // apaisada: probablemente no es una captura de móvil
        val top = (b.height * 0.06f).toInt()
        val bottom = (b.height * 0.035f).toInt()
        return runCatching { Bitmap.createBitmap(b, 0, top, b.width, b.height - top - bottom) }.getOrDefault(b)
    }

    suspend fun loadBitmap(ctx: Context, uri: Uri): Bitmap? = withContext(Dispatchers.IO) {
        runCatching {
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(ctx.contentResolver, uri)) { dec, info, _ ->
                val max = 1600
                val w = info.size.width; val h = info.size.height
                val scale = maxOf(w, h).toFloat() / max
                if (scale > 1f) dec.setTargetSize((w / scale).toInt(), (h / scale).toInt())
                dec.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                dec.isMutableRequired = false
            }
        }.onFailure { Log.w(TAG, "No se pudo abrir $uri", it) }.getOrNull()
    }
}
