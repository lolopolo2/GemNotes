package com.appnotis.agenda.ai

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Dictado con el reconocedor del propio móvil, sin mandar el audio a ningún sitio. Solo escucha entre
 * [start] y que dejas de hablar (o [stop]). Si falta el español en el móvil, pide su descarga y lo dice.
 * Todo en el hilo principal (lo exige SpeechRecognizer).
 */
class VoiceInput(private val ctx: Context) {

    sealed interface State {
        data object Idle : State
        /** Escuchando: lo entendido hasta ahora y el volumen de la voz (0..1). */
        data class Listening(val text: String, val level: Float) : State
        /** Ya has terminado de hablar; falta el texto definitivo. */
        data class Finishing(val text: String) : State
    }

    private val _state = MutableStateFlow<State>(State.Idle)
    val state: StateFlow<State> = _state

    private var recognizer: SpeechRecognizer? = null
    private var partial = ""

    fun start(onText: (String) -> Unit, onProblem: (String) -> Unit) {
        if (_state.value != State.Idle) return
        if (!SpeechRecognizer.isOnDeviceRecognitionAvailable(ctx)) {
            onProblem("Este móvil no puede entender la voz sin internet")
            return
        }
        partial = ""
        val r = SpeechRecognizer.createOnDeviceSpeechRecognizer(ctx)
        recognizer = r
        r.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) = Unit
            override fun onBeginningOfSpeech() = Unit
            override fun onBufferReceived(buffer: ByteArray?) = Unit
            override fun onEvent(eventType: Int, params: Bundle?) = Unit

            override fun onRmsChanged(rmsdB: Float) {
                if (_state.value is State.Listening) _state.value = State.Listening(partial, ((rmsdB + 2f) / 12f).coerceIn(0f, 1f))
            }

            override fun onPartialResults(b: Bundle?) {
                text(b)?.let { partial = it }
                if (_state.value is State.Listening) _state.value = State.Listening(partial, (_state.value as State.Listening).level)
            }

            override fun onEndOfSpeech() { _state.value = State.Finishing(partial) }

            override fun onResults(b: Bundle?) {
                val said = text(b) ?: partial
                close()
                if (said.isBlank()) onProblem("No te he oído bien, inténtalo otra vez") else onText(said)
            }

            override fun onError(error: Int) {
                Log.w(TAG, "Dictado: error $error")
                val said = partial
                close()
                when (error) {
                    SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED, SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE -> {
                        runCatching { SpeechRecognizer.createOnDeviceSpeechRecognizer(ctx).apply { triggerModelDownload(intent()); destroy() } }
                        onProblem("Falta el español para dictar: tu móvil lo está descargando")
                    }
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> onProblem("Sin permiso no puedo oírte")
                    // Lo que ya se había entendido no se pierde.
                    else -> if (said.isNotBlank()) onText(said) else onProblem("No te he oído bien, inténtalo otra vez")
                }
            }
        })
        _state.value = State.Listening("", 0f)
        r.startListening(intent())
    }

    /** «Ya está»: deja de escuchar y se queda con lo dicho. */
    fun stop() { recognizer?.stopListening() }

    /** Lo deja sin hacer nada con lo dicho. */
    fun cancel() { recognizer?.cancel(); close() }

    private fun close() {
        recognizer?.destroy()
        recognizer = null
        _state.value = State.Idle
    }

    private fun text(b: Bundle?) = b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.trim()?.takeIf { it.isNotEmpty() }

    private fun intent() = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
        .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "es-ES")
        .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
        // Con formato: «a las cinco y media» llega como «a las 5:30».
        .putExtra(RecognizerIntent.EXTRA_ENABLE_FORMATTING, RecognizerIntent.FORMATTING_OPTIMIZE_QUALITY)
        .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1_800L)

    private companion object { const val TAG = "VoiceInput" }
}
