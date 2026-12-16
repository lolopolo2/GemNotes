package com.appnotis.agenda.data

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import java.io.File

/**
 * Almacén local en un único JSON dentro del almacenamiento privado de la app.
 * Nada sale del teléfono.
 */
class Store(context: Context) {
    private val file = File(context.filesDir, "agenda.json")
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val mutex = Mutex()
    private val io = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _state = MutableStateFlow(load())
    val state: StateFlow<AppState> = _state.asStateFlow()

    val current: AppState get() = _state.value

    private fun load(): AppState = runCatching {
        if (file.exists()) migrate(json.decodeFromString(AppState.serializer(), file.readText())) else AppState()
    }.getOrElse { AppState() }

    /** Ajustes antiguos: la lista de apps pasa a ser solo WhatsApp (el resto, a mano en Ajustes). */
    private fun migrate(s: AppState): AppState {
        var st = s.settings
        if (st.appsVersion < Settings.APPS_VERSION)
            st = st.copy(watchedApps = Settings.DEFAULT_WATCHED_APPS, appsVersion = Settings.APPS_VERSION)
        // Live Update y capturas se apagan una sola vez; luego se pueden volver a encender en Ajustes.
        if (st.featuresVersion < Settings.FEATURES_VERSION)
            st = st.copy(
                screenshotsEnabled = if (st.featuresVersion < 1) false else st.screenshotsEnabled,
                liveEnabled = if (st.featuresVersion < 1) false else st.liveEnabled,
                // v2: la app pasa a usar el color del sistema, como los widgets (se puede cambiar en Ajustes).
                themeColor = if (st.themeColor == "azul") "system" else st.themeColor,
                featuresVersion = Settings.FEATURES_VERSION,
            )
        return if (st == s.settings) s else s.copy(settings = st)
    }

    suspend fun update(block: (AppState) -> AppState): AppState = mutex.withLock {
        val next = block(_state.value)
        _state.value = next
        val tmp = File(file.parentFile, "agenda.json.tmp")
        tmp.writeText(json.encodeToString(AppState.serializer(), next))
        tmp.renameTo(file)
        next
    }

    fun updateAsync(block: (AppState) -> AppState) {
        io.launch { update(block) }
    }

    // ---- Tareas ----
    suspend fun upsertTask(task: Task) = update { s ->
        val exists = s.tasks.any { it.id == task.id }
        s.copy(tasks = if (exists) s.tasks.map { if (it.id == task.id) task else it } else s.tasks + task)
    }

    suspend fun setDone(id: String, done: Boolean) = update { s ->
        s.copy(tasks = s.tasks.map {
            if (it.id == id) it.copy(done = done, doneAt = if (done) System.currentTimeMillis() else null) else it
        })
    }

    suspend fun deleteTask(id: String) = update { s -> s.copy(tasks = s.tasks.filterNot { it.id == id }) }

    fun task(id: String): Task? = current.tasks.firstOrNull { it.id == id }

    // ---- Sugerencias ----
    suspend fun upsertSuggestion(sg: Suggestion) = update { s ->
        val exists = s.suggestions.any { it.id == sg.id }
        s.copy(suggestions = if (exists) s.suggestions.map { if (it.id == sg.id) sg else it } else listOf(sg) + s.suggestions)
    }

    /** Con el historial de planes apagado, lo que ya no está pendiente no se guarda. */
    suspend fun setSuggestionStatus(id: String, status: SuggestionStatus) = update { s ->
        if (!s.settings.planHistory && status != SuggestionStatus.PENDING) s.copy(suggestions = s.suggestions.filterNot { it.id == id })
        else s.copy(suggestions = s.suggestions.map { if (it.id == id) it.copy(status = status) else it })
    }

    /** Borra el historial de planes (los pendientes se quedan). */
    suspend fun clearPlanHistory() = update { s ->
        s.copy(suggestions = s.suggestions.filter { it.status == SuggestionStatus.PENDING })
    }

    fun suggestion(id: String): Suggestion? = current.suggestions.firstOrNull { it.id == id }

    // ---- Capturas ----
    suspend fun upsertCapture(c: Capture) = update { s ->
        val exists = s.captures.any { it.id == c.id }
        s.copy(captures = if (exists) s.captures.map { if (it.id == c.id) c else it } else listOf(c) + s.captures)
    }

    suspend fun deleteCapture(id: String) = update { s -> s.copy(captures = s.captures.filterNot { it.id == id }) }

    // ---- Deduplicado ----
    /** Devuelve true si la clave es nueva (y la registra). */
    suspend fun markSeen(key: String): Boolean {
        var fresh = false
        update { s ->
            if (key in s.seenKeys) s else {
                fresh = true
                s.copy(seenKeys = (s.seenKeys + key).takeLast(400))
            }
        }
        return fresh
    }

    suspend fun updateSettings(block: (Settings) -> Settings) = update { it.copy(settings = block(it.settings)) }
}
