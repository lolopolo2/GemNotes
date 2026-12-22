package com.appnotis.agenda.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.appnotis.agenda.AppNotisApp
import com.appnotis.agenda.ai.NanoEngine
import com.appnotis.agenda.ai.TaskDraft
import com.appnotis.agenda.ai.TaskExtractor
import com.appnotis.agenda.ai.VoiceInput
import com.appnotis.agenda.data.Fmt
import com.appnotis.agenda.data.Origin
import com.appnotis.agenda.data.Repeat
import com.appnotis.agenda.data.Settings
import com.appnotis.agenda.data.Task
import com.appnotis.agenda.data.TaskOps
import com.appnotis.agenda.notify.Nudge
import com.appnotis.agenda.ui.components.TaskMotion
import com.appnotis.agenda.weather.WeatherRepo
import com.appnotis.agenda.widget.WidgetUpdater
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/** Algo que le has dicho a Ango en Planes y lo que ha apuntado. */
data class PlanTurn(
    val id: Long,
    val text: String,
    val origin: Origin,
    val phase: Phase = Phase.THINKING,
    /** Las tareas creadas (si borras una, deja de estar en la agenda y aquí sale como deshecha). */
    val tasks: List<Task> = emptyList(),
    val byNano: Boolean = false,
) {
    enum class Phase { THINKING, SAVED, NOTHING }
}

/** Retoques rápidos de lo recién apuntado, sin abrir el editor. */
enum class Tweak(val label: String) {
    TODAY("Hoy"), LATER("En un rato"), TONIGHT("Esta noche"), TOMORROW("Mañana"), NO_DATE("Sin fecha"), ALARM("Con alarma"), WEEKLY("Cada semana"), CALENDAR("Google Calendar")
}

class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val ctx get() = getApplication<Application>()
    private val store = AppNotisApp.store

    val state = store.state
    val nanoStatus = NanoEngine.status
    val nanoBytes = NanoEngine.downloadedBytes
    val nanoModel = NanoEngine.baseModel
    val voice = VoiceInput(app)

    private val _turns = MutableStateFlow<List<PlanTurn>>(emptyList())
    /** La conversación de Planes. Solo en memoria: al cerrar la app se queda en blanco (las tareas no). */
    val turns = _turns.asStateFlow()
    private var nextTurn = 0L

    private val _toast = MutableStateFlow<String?>(null)
    val toast = _toast.asStateFlow()

    fun onForeground() {
        Nudge.used(ctx)
        viewModelScope.launch { NanoEngine.refresh() }
        viewModelScope.launch { if (WeatherRepo.refresh(ctx)) WidgetUpdater.refresh(ctx) }
    }

    fun onBackground() {
        voice.cancel()
        Nudge.used(ctx)
    }

    override fun onCleared() = voice.cancel()

    fun toast(msg: String) { _toast.value = msg }
    fun consumeToast() { _toast.value = null }

    // ---- Planes ----

    /** Entiende [text] y guarda las tareas al momento (se pueden deshacer o retocar en su tarjeta). */
    fun say(text: String, origin: Origin = Origin.MANUAL) {
        val said = text.trim()
        if (said.isEmpty()) return
        val turn = PlanTurn(nextTurn++, said, origin)
        _turns.update { (it + turn).takeLast(20) }
        viewModelScope.launch {
            val ex = if (origin == Origin.SHARE) TaskExtractor.fromShared(said) else TaskExtractor.fromUserText(said)
            finish(turn.id, ex.drafts, said, origin, ex.byNano)
        }
    }

    /** «Apuntar igualmente»: un texto compartido en el que no se vio ningún plan. */
    fun saveAnyway(turn: PlanTurn) = viewModelScope.launch {
        val title = turn.text.lineSequence().first().take(80)
        finish(turn.id, listOf(TaskDraft(title, Fmt.endOfDay(LocalDate.now()), noTime = true)), turn.text, turn.origin, byNano = false)
    }

    private suspend fun finish(turnId: Long, drafts: List<TaskDraft>, text: String, origin: Origin, byNano: Boolean) {
        val made = drafts.filter { it.title.isNotBlank() }.map { d ->
            TaskOps.create(ctx, d, origin, sourceText = text).also { t ->
                if (d.calendar && t.calendarEventId == null) toast("Guardado, pero sin permiso no puedo ponerlo en Google Calendar")
            }
        }
        _turns.update { l ->
            l.map { if (it.id == turnId) it.copy(phase = if (made.isEmpty()) PlanTurn.Phase.NOTHING else PlanTurn.Phase.SAVED, tasks = made, byNano = byNano) else it }
        }
    }

    fun undo(taskId: String) = viewModelScope.launch { TaskOps.delete(ctx, taskId) }

    fun tweak(taskId: String, how: Tweak) = viewModelScope.launch {
        val t = store.task(taskId) ?: return@launch
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        fun at(d: LocalDate, h: LocalTime) = t.copy(dueAt = d.atTime(h).atZone(zone).toInstant().toEpochMilli(), noTime = false, remindBeforeMin = 0, snoozedUntil = null)
        when (how) {
            Tweak.TODAY -> {
                // Conserva su hora si hoy aún no ha pasado; si no, se queda para hoy sin hora.
                val time = t.dueAt?.takeIf { !t.noTime }?.let { java.time.Instant.ofEpochMilli(it).atZone(zone).toLocalTime() }
                TaskOps.save(ctx, if (time != null && time > LocalTime.now(zone)) at(today, time) else t.copy(dueAt = Fmt.endOfDay(today), noTime = true, remindBeforeMin = 0, snoozedUntil = null))
            }
            Tweak.LATER -> TaskOps.save(ctx, t.copy(dueAt = (System.currentTimeMillis() / 60_000 + 60) * 60_000, noTime = false, remindBeforeMin = 0, snoozedUntil = null))
            Tweak.TONIGHT -> TaskOps.save(ctx, at(if (LocalTime.now(zone).hour >= 21) today.plusDays(1) else today, LocalTime.of(21, 0)))
            Tweak.TOMORROW -> TaskOps.postpone(ctx, t.id, "tomorrow")
            Tweak.NO_DATE -> TaskOps.save(ctx, t.copy(dueAt = null, noTime = false, repeat = null, snoozedUntil = null))
            Tweak.ALARM -> TaskOps.save(ctx, t.copy(alarm = t.alarm != true))
            Tweak.WEEKLY -> TaskOps.save(ctx, if (t.repeat != null) t.copy(repeat = null) else t.dated().copy(repeat = Repeat.WEEKLY))
            Tweak.CALENDAR -> setInCalendar(t, t.calendarEventId == null)
        }
    }

    private fun Task.dated() = if (dueAt != null) this else copy(dueAt = Fmt.endOfDay(LocalDate.now()), noTime = true)

    private suspend fun setInCalendar(t: Task, on: Boolean) {
        val r = TaskOps.setInCalendar(ctx, t.id, on)
        toast(if (r == null) "No he podido apuntarlo en Google Calendar" else if (on) "Apuntado en Google Calendar" else "Quitado de Google Calendar")
    }

    // ---- Tareas ----
    fun toggleDone(t: Task) = viewModelScope.launch { TaskOps.setDone(ctx, t.id, !t.done) }

    // Al borrar, la tarea se va de la lista con una animación (sin aviso) y luego se borra de verdad.
    fun deleteTask(t: Task) = viewModelScope.launch { TaskMotion.leave(t.id) { TaskOps.delete(ctx, t.id) } }

    fun saveTask(t: Task, inCalendar: Boolean) = viewModelScope.launch {
        TaskOps.save(ctx, t.copy(snoozedUntil = null))
        val now = store.task(t.id) ?: return@launch
        if (inCalendar != (now.calendarEventId != null)) setInCalendar(now, inCalendar)
    }

    fun deleteTasks(done: Boolean?) = viewModelScope.launch {
        val n = TaskOps.deleteMany(ctx, done)
        toast(if (n == 1) "1 tarea borrada" else "$n tareas borradas")
    }

    // ---- Ajustes ----
    fun updateSettings(block: (Settings) -> Settings) = viewModelScope.launch {
        val before = store.current.settings
        store.updateSettings(block)
        Nudge.schedule(ctx)
        val s = store.current.settings
        if (s.weather != before.weather || s.weatherLat != before.weatherLat || s.weatherLon != before.weatherLon) {
            WeatherRepo.start(ctx)
            WeatherRepo.refresh(ctx, olderThan = 0)
            WidgetUpdater.refresh(ctx)
        }
    }

    fun downloadNano() = viewModelScope.launch { NanoEngine.download() }
}
