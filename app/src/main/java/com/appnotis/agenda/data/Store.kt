package com.appnotis.agenda.data

import android.content.Context
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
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

    private val _state = MutableStateFlow(load())
    val state: StateFlow<AppState> = _state.asStateFlow()

    val current: AppState get() = _state.value

    private fun load(): AppState {
        if (!file.exists()) return AppState()
        return runCatching { json.decodeFromString(AppState.serializer(), file.readText()) }.getOrElse {
            // Nunca se pierde nada en silencio: si no se puede leer, se guarda una copia antes de empezar de cero.
            Log.e("Store", "No pude leer la agenda; guardo una copia", it)
            runCatching { file.copyTo(File(file.parentFile, "agenda-copia-${System.currentTimeMillis()}.json")) }
            AppState()
        }
    }

    suspend fun update(block: (AppState) -> AppState): AppState = mutex.withLock {
        val next = block(_state.value)
        _state.value = next
        val tmp = File(file.parentFile, "agenda.json.tmp")
        tmp.writeText(json.encodeToString(AppState.serializer(), next))
        tmp.renameTo(file)
        next
    }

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

    suspend fun updateSettings(block: (Settings) -> Settings) = update { it.copy(settings = block(it.settings)) }
}
