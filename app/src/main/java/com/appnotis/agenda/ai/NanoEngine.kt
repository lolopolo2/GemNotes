package com.appnotis.agenda.ai

import android.graphics.Bitmap
import android.util.Log
import com.google.mlkit.genai.common.DownloadStatus
import com.google.mlkit.genai.common.FeatureStatus
import com.google.mlkit.genai.common.GenAiException
import com.google.mlkit.genai.prompt.Generation
import com.google.mlkit.genai.prompt.GenerativeModel
import com.google.mlkit.genai.prompt.ImagePart
import com.google.mlkit.genai.prompt.TextPart
import com.google.mlkit.genai.prompt.generateContentRequest
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Puerta de entrada a Gemini Nano (AICore) en el propio Pixel. Sin red, sin servidores.
 *
 * AICore solo deja inferir cuando la app está en primer plano (error BACKGROUND_USE_BLOCKED);
 * por eso quien llama siempre tiene un plan B con reglas locales y la propuesta se
 * vuelve a pasar por Nano en cuanto abres la app.
 */
object NanoEngine {
    private const val TAG = "NanoEngine"

    enum class Status(val label: String) {
        CHECKING("Comprobando…"),
        AVAILABLE("Gemini Nano listo"),
        DOWNLOADABLE("Modelo pendiente de descarga"),
        DOWNLOADING("Descargando modelo…"),
        UNAVAILABLE("No disponible en este dispositivo"),
    }

    sealed interface Failure {
        data object Background : Failure
        data object Unavailable : Failure
        data class Error(val message: String) : Failure
    }

    class NanoException(val failure: Failure) : Exception(failure.toString())

    private val _status = MutableStateFlow(Status.CHECKING)
    val status: StateFlow<Status> = _status.asStateFlow()

    private val _downloaded = MutableStateFlow<Long?>(null)
    val downloadedBytes: StateFlow<Long?> = _downloaded.asStateFlow()

    private val _baseModel = MutableStateFlow<String?>(null)
    val baseModel: StateFlow<String?> = _baseModel.asStateFlow()

    private val model: GenerativeModel by lazy { Generation.getClient() }
    private val lock = Mutex()

    suspend fun refresh(): Status {
        val s = runCatching {
            when (model.checkStatus()) {
                FeatureStatus.AVAILABLE -> Status.AVAILABLE
                FeatureStatus.DOWNLOADABLE -> Status.DOWNLOADABLE
                FeatureStatus.DOWNLOADING -> Status.DOWNLOADING
                else -> Status.UNAVAILABLE
            }
        }.getOrElse {
            Log.w(TAG, "checkStatus falló", it)
            Status.UNAVAILABLE
        }
        _status.value = s
        if (s == Status.AVAILABLE && _baseModel.value == null) {
            _baseModel.value = runCatching { model.getBaseModelName() }.getOrNull()
        }
        return s
    }

    /** Pide a AICore que descargue el modelo si aún no está. */
    suspend fun download() {
        if (refresh() != Status.DOWNLOADABLE) return
        _status.value = Status.DOWNLOADING
        runCatching {
            model.download().collect { st ->
                when (st) {
                    is DownloadStatus.DownloadStarted -> _downloaded.value = 0
                    is DownloadStatus.DownloadProgress -> _downloaded.value = st.totalBytesDownloaded
                    is DownloadStatus.DownloadCompleted -> _status.value = Status.AVAILABLE
                    is DownloadStatus.DownloadFailed -> {
                        Log.w(TAG, "Descarga fallida", st.e)
                        _status.value = Status.DOWNLOADABLE
                    }
                    else -> Unit
                }
            }
        }
        refresh()
    }

    suspend fun warmup() {
        if (refresh() == Status.AVAILABLE) runCatching { model.warmup() }
    }

    /**
     * Genera texto con Nano. Lanza [NanoException] si no se puede (segundo plano,
     * modelo no disponible, error), para que el llamador use las reglas locales.
     */
    suspend fun generate(prompt: String, image: Bitmap? = null, maxTokens: Int = 400, what: String = "Gemini Nano está pensando…"): String = lock.withLock {
        // AICore rechaza las peticiones sin una pantalla nuestra delante: no lo despertamos para nada.
        val visible = androidx.lifecycle.ProcessLifecycleOwner.get().lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)
        if (!visible) throw NanoException(Failure.Background)
        if (_status.value != Status.AVAILABLE && refresh() != Status.AVAILABLE) {
            throw NanoException(Failure.Unavailable)
        }
        com.appnotis.agenda.widget.Signals.aiStart(what)
        try {
            val request = if (image != null) {
                generateContentRequest(ImagePart(image), TextPart(prompt)) {
                    temperature = 0.1f
                    topK = 10
                    maxOutputTokens = maxTokens
                }
            } else {
                generateContentRequest(TextPart(prompt)) {
                    temperature = 0.1f
                    topK = 10
                    maxOutputTokens = maxTokens
                }
            }
            val text = model.generateContent(request).candidates.firstOrNull()?.text.orEmpty()
            Log.d(TAG, "Nano respondió (${text.length} car.)")
            text
        } catch (e: GenAiException) {
            Log.w(TAG, "Nano error ${e.errorCode}: ${e.message}")
            throw NanoException(
                when (e.errorCode) {
                    GenAiException.ErrorCode.BACKGROUND_USE_BLOCKED -> Failure.Background
                    GenAiException.ErrorCode.NOT_AVAILABLE,
                    GenAiException.ErrorCode.NOT_SUPPORTED,
                    GenAiException.ErrorCode.AICORE_INCOMPATIBLE,
                    GenAiException.ErrorCode.NEEDS_SYSTEM_UPDATE -> Failure.Unavailable
                    else -> Failure.Error(e.message ?: "Error ${e.errorCode}")
                }
            )
        } catch (e: NanoException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Nano excepción", e)
            throw NanoException(Failure.Error(e.message ?: e.javaClass.simpleName))
        } finally {
            com.appnotis.agenda.widget.Signals.aiEnd()
        }
    }
}
