package com.appnotis.agenda.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.appnotis.agenda.AppNotisApp
import com.appnotis.agenda.ai.Analyzer
import com.appnotis.agenda.ai.Extraction
import com.appnotis.agenda.ai.NanoEngine
import com.appnotis.agenda.ai.TaskDraft
import com.appnotis.agenda.ai.TaskExtractor
import com.appnotis.agenda.data.Capture
import com.appnotis.agenda.data.Origin
import com.appnotis.agenda.data.Settings
import com.appnotis.agenda.data.Task
import com.appnotis.agenda.data.TaskOps
import com.appnotis.agenda.listen.ScreenshotWatcher
import com.appnotis.agenda.notify.LiveProgress
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Estado del compositor ("Escribe lo que necesitas"). */
sealed interface ComposerState {
    data object Idle : ComposerState
    data class Thinking(val text: String) : ComposerState
    data class Understood(val text: String, val drafts: List<TaskDraft>, val byNano: Boolean, val origin: Origin, val note: String?) : ComposerState
    data class Saved(val tasks: List<Task>) : ComposerState
}

class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val ctx get() = getApplication<Application>()
    private val store = AppNotisApp.store

    val state = store.state
    val nanoStatus = NanoEngine.status
    val nanoBytes = NanoEngine.downloadedBytes
    val nanoModel = NanoEngine.baseModel

    private val _composer = MutableStateFlow<ComposerState>(ComposerState.Idle)
    val composer = _composer.asStateFlow()

    private val _toast = MutableStateFlow<String?>(null)
    val toast = _toast.asStateFlow()

    private val _busy = MutableStateFlow(false)
    val busy = _busy.asStateFlow()

    private var composeJob: Job? = null

    fun onForeground() {
        viewModelScope.launch {
            NanoEngine.refresh()
            Analyzer.refinePending(ctx)
        }
    }

    fun toast(msg: String) { _toast.value = msg }
    fun consumeToast() { _toast.value = null }

    // ---- Compositor ----
    fun understand(text: String, origin: Origin = Origin.MANUAL) {
        if (text.isBlank()) return
        composeJob?.cancel()
        _composer.value = ComposerState.Thinking(text)
        composeJob = viewModelScope.launch {
            val ex: Extraction = if (origin == Origin.MANUAL) TaskExtractor.fromUserText(text)
            else TaskExtractor.fromMessage(text, null, null)
            val note = when {
                ex.byNano -> null
                ex.nanoFailure is NanoEngine.Failure.Unavailable -> "Gemini Nano no está disponible; he usado reglas locales."
                ex.nanoFailure != null -> "Nano no respondió; he usado reglas locales."
                else -> null
            }
            _composer.value = ComposerState.Understood(text, ex.drafts, ex.byNano, origin, note)
        }
    }

    fun updateDraft(index: Int, draft: TaskDraft) {
        val s = _composer.value as? ComposerState.Understood ?: return
        _composer.value = s.copy(drafts = s.drafts.mapIndexed { i, d -> if (i == index) draft else d })
    }

    fun removeDraft(index: Int) {
        val s = _composer.value as? ComposerState.Understood ?: return
        _composer.value = s.copy(drafts = s.drafts.filterIndexed { i, _ -> i != index })
    }

    fun saveDrafts() {
        val s = _composer.value as? ComposerState.Understood ?: return
        viewModelScope.launch {
            val created = s.drafts.filter { it.title.isNotBlank() }.map { TaskOps.create(ctx, it, s.origin, sourceText = s.text) }
            _composer.value = ComposerState.Saved(created)
            val first = created.filter { it.remindAt != null }.minByOrNull { it.remindAt!! }
            toast(
                when {
                    created.isEmpty() -> "No había nada que guardar"
                    first != null -> "Alarma programada para las ${com.appnotis.agenda.data.Fmt.time(first.remindAt!!)}" +
                        (if (created.size > 1) " · ${created.size} tareas" else "")
                    else -> if (created.size == 1) "Tarea guardada" else "${created.size} tareas guardadas"
                }
            )
        }
    }

    fun resetComposer() { composeJob?.cancel(); _composer.value = ComposerState.Idle }

    // ---- Tareas ----
    fun toggleDone(t: Task) = viewModelScope.launch { TaskOps.setDone(ctx, t.id, !t.done) }
    fun deleteTask(t: Task) = viewModelScope.launch { TaskOps.delete(ctx, t.id); toast("Tarea eliminada") }
    fun saveTask(t: Task) = viewModelScope.launch { TaskOps.save(ctx, t.copy(snoozedUntil = null)) }

    // ---- Sugerencias ----
    fun accept(id: String, edited: TaskDraft? = null) = viewModelScope.launch {
        val t = TaskOps.acceptSuggestion(ctx, id, edited = edited)
        if (t != null) toast(t.remindAt?.let { "Alarma programada para ${com.appnotis.agenda.data.Fmt.dayTime(it)}" } ?: "Añadido a tu agenda")
    }
    fun dismiss(id: String) = viewModelScope.launch { TaskOps.dismissSuggestion(ctx, id) }

    // ---- Capturas ----
    fun analyzeSharedImage(uri: Uri, onDone: (Capture?) -> Unit) {
        viewModelScope.launch {
            _busy.value = true
            val c = runCatching { Analyzer.analyzeCapture(ctx, uri, System.currentTimeMillis(), notify = false) }.getOrNull()
            _busy.value = false
            onDone(c)
        }
    }

    fun importRecentScreenshots(limit: Int = 15) {
        viewModelScope.launch {
            _busy.value = true
            val list = ScreenshotWatcher.latest(ctx, limit)
            val known = store.current.captures.map { it.uri }.toSet()
            var n = 0
            for ((id, takenAt) in list) {
                val uri = android.content.ContentUris.withAppendedId(android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id)
                if (uri.toString() in known) continue
                runCatching { Analyzer.analyzeCapture(ctx, uri, takenAt, notify = false) }.onSuccess { if (it != null) n++ }
            }
            _busy.value = false
            toast(if (n == 0) "No hay capturas nuevas" else "$n capturas analizadas")
        }
    }

    fun deleteTasks(done: Boolean?) = viewModelScope.launch {
        val n = TaskOps.deleteMany(ctx, done)
        toast(if (n == 1) "1 tarea borrada" else "$n tareas borradas")
    }

    fun deleteCapture(c: Capture) = viewModelScope.launch { store.deleteCapture(c.id) }

    fun reanalyze(c: Capture) = viewModelScope.launch {
        _busy.value = true
        Analyzer.analyzeCapture(ctx, Uri.parse(c.uri), c.takenAt, notify = false)
        _busy.value = false
    }

    // ---- Ajustes / pruebas ----
    fun updateSettings(block: (Settings) -> Settings) = viewModelScope.launch {
        store.updateSettings(block)
        com.appnotis.agenda.listen.NotisAccessibilityService.instance?.applyPackages()
        com.appnotis.agenda.notify.LiveScheduler.schedule(ctx)
    }

    fun downloadNano() = viewModelScope.launch { NanoEngine.download() }

    fun testLiveUpdate() {
        val today = LiveProgress.todayTasks(store.current.tasks)
        if (today.none { !it.done }) toast("No te queda nada para hoy")
        else if (store.current.settings.liveEnabled) LiveProgress.show(ctx)
        else com.appnotis.agenda.notify.Notifier.showDayDigest(ctx, today)
    }

    fun testDetector(text: String) = viewModelScope.launch {
        _busy.value = true
        val res = Analyzer.analyzeMessage(ctx, "Prueba", "Lucía", text)
        _busy.value = false
        toast(if (res.isEmpty()) "No he visto nada que apuntar" else "Plan detectado: ${res.first().title}")
    }
}
