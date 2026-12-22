package com.appnotis.agenda.widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.updateAll
import com.appnotis.agenda.AppNotisApp
import com.appnotis.agenda.calendar.CalendarRepo
import com.appnotis.agenda.data.Task
import com.appnotis.agenda.data.TaskOps
import com.appnotis.agenda.notify.Notifier
import com.appnotis.agenda.notify.ReminderReceiver
import com.appnotis.agenda.notify.ReminderScheduler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Mantiene el widget al día sin gastar batería:
 * - Se redibuja solo cuando cambia algo que enseña, agrupando cambios seguidos en uno.
 * - Programa una alarma para el siguiente momento en que cambia solo (una tarea está a punto de
 *   empezar, ya pasó, o cambia el día). Nada de refrescos cada minuto.
 */
object WidgetUpdater {
    private const val TAG = "WidgetUpdater"
    private const val REQ = 7_800

    @OptIn(FlowPreview::class)
    fun start(app: Context) {
        AppNotisApp.scope.launch {
            AppNotisApp.store.state
                .map { s -> listOf(s.tasks, s.settings.alertsInWidget, s.settings.calendar) }
                .distinctUntilChanged()
                .drop(1) // el estado inicial ya lo pinta el propio widget
                .debounce(600)
                .collect { refresh(app) }
        }
        // Al activar o apagar el calendario, empieza (o deja) de leerlo.
        AppNotisApp.scope.launch {
            AppNotisApp.store.state.map { it.settings.calendar }.distinctUntilChanged().drop(1).collect { CalendarRepo.start(app) }
        }
        scheduleNext(app)
    }

    /** Redibuja solo un widget (al pasar de tarjeta). */
    suspend fun updateBrief(ctx: Context, id: androidx.glance.GlanceId) {
        runCatching { BriefWidget().update(ctx, id) }.onFailure { Log.w(TAG, "No pude pasar de tarjeta", it) }
    }

    suspend fun refresh(ctx: Context) {
        val placed = runCatching { GlanceAppWidgetManager(ctx).getGlanceIds(BriefWidget::class.java).isNotEmpty() }.getOrDefault(false)
        if (!placed) return
        // Recién arrancada la app, el calendario aún no se ha leído: se lee antes de pintar para no
        // enseñar un día sin sus eventos.
        if (!CalendarRepo.loaded) CalendarRepo.refresh(ctx)
        // Lo que depende de la hora («en 25 min») se recalcula en cada refresco.
        Signals.version.value++
        runCatching { BriefWidget().updateAll(ctx) }.onFailure { Log.w(TAG, "No pude actualizar el widget", it) }
        scheduleNext(ctx)
    }

    fun scheduleNext(ctx: Context) {
        val at = listOfNotNull(WidgetModel.nextBoundary(AppNotisApp.store.current), Signals.nextExpiry()).min()
        val pi = PendingIntent.getBroadcast(
            ctx, REQ, Intent(ctx, WidgetTickReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        // Exacta si se puede (la app ya tiene USE_EXACT_ALARM por los recordatorios): una inexacta puede
        // llegar tarde hasta un 75 % del tiempo que falta, y el cambio de día saldría horas después.
        // Sigue siendo RTC sin despertar: con la pantalla apagada espera a que alguien la encienda.
        val am = ctx.getSystemService(AlarmManager::class.java)
        if (am.canScheduleExactAlarms()) am.setExact(AlarmManager.RTC, at, pi)
        else am.setAndAllowWhileIdle(AlarmManager.RTC, at, pi)
    }
}

/** Despierta (sin encender la pantalla: RTC, no RTC_WAKEUP) para que el widget cambie a su hora. */
class WidgetTickReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val ctx = context.applicationContext
        val done = goAsync()
        AppNotisApp.scope.launch {
            try {
                // Cambio de día o de hora: relee el calendario.
                CalendarRepo.refresh(ctx)
                WidgetUpdater.refresh(ctx)
            } finally { done.finish() }
        }
    }
}

/**
 * Solo en builds de depuración (el receptor no se declara en release): fuerza estados para revisarlos.
 *   adb shell am broadcast -n com.appnotis.agenda/.widget.WidgetDebugReceiver --es mode CODE
 * mode: CODE | ALERT | NEXT | CLOSED | REAL
 */
class WidgetDebugReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val ctx = context.applicationContext
        if ((ctx.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) == 0) return
        val done = goAsync()
        AppNotisApp.scope.launch {
            try { run(ctx, intent) } finally { done.finish() }
        }
    }

    private suspend fun run(ctx: Context, i: Intent) {
        val now = System.currentTimeMillis()
        // --ei testReminder N: el aviso de una tarea fingida que empieza dentro de N min, sin guardar nada.
        i.getIntExtra("testReminder", -1).takeIf { it >= 0 }?.let { min ->
            Notifier.showReminder(ctx, Task(id = "prueba-aviso", title = "Comprar el postre", dueAt = now + min * 60_000L, remindBeforeMin = min, location = "Eroski"), AppNotisApp.store.current.settings.snoozeMinutes)
        }
        // --ei testNag N: tarea «prueba-insiste» que avisa en N min (--ez alarm true, como alarma);
        // --ez nagNow true adelanta la repetición y --ez nagClear true la borra.
        i.getIntExtra("testNag", -1).takeIf { it >= 0 }?.let { min ->
            TaskOps.save(ctx, Task(id = "prueba-insiste", title = "Prueba: comprar el postre", dueAt = now + min * 60_000L, alarm = i.getBooleanExtra("alarm", false)))
        }
        if (i.getBooleanExtra("nagNow", false)) ctx.sendBroadcast(
            Intent(ctx, ReminderReceiver::class.java)
                .putExtra(ReminderScheduler.EXTRA_TASK_ID, "prueba-insiste").putExtra(ReminderScheduler.EXTRA_AGAIN, true),
        )
        if (i.getBooleanExtra("nagClear", false)) TaskOps.delete(ctx, "prueba-insiste")
        // --ez nudge true: enseña ya el aviso de «cosas sin hacer» con lo que tengas pendiente.
        if (i.getBooleanExtra("nudge", false)) com.appnotis.agenda.data.Agenda.open(AppNotisApp.store.current.tasks)
            .takeIf { it.isNotEmpty() }?.let { Notifier.showNudge(ctx, it) }
        if (i.hasExtra("briefPage")) { WidgetLayoutOverride.briefPage = i.getIntExtra("briefPage", -1).takeIf { it >= 0 }; Signals.version.value++ }
        if (i.hasExtra("flipMs")) { WidgetLayoutOverride.flipMs = i.getIntExtra("flipMs", -1).takeIf { it > 0 }; Signals.version.value++ }
        if (i.hasExtra("torch")) withContext(Dispatchers.Main) { Torch.set(ctx, i.getBooleanExtra("torch", false)) }
        if (i.hasExtra("torchFake")) { Torch.debugOn = i.getBooleanExtra("torchFake", false); Signals.refresh(ctx) }
        if (i.hasExtra("battery")) { Battery.debugLevel = i.getIntExtra("battery", -1).takeIf { it >= 0 }; Battery.update(ctx) }
        if (i.hasExtra("seedCal")) {
            CalendarRepo.debugEvents = if (i.getBooleanExtra("seedCal", false)) CalendarRepo.sample() else null
            CalendarRepo.refresh(ctx)
        }
        // --es gemi Thinking: deja a Gemi en un ánimo; --es gemi "" la suelta.
        i.getStringExtra("gemi")?.let { n -> com.appnotis.agenda.ui.components.GemiLife.forced.value = com.appnotis.agenda.ui.components.Mood.entries.firstOrNull { it.name == n } }
        if (i.getBooleanExtra("clearAlerts", false)) Signals.dismissAlert(ctx)
        i.getStringExtra("ai")?.let { if (it.isEmpty()) Signals.aiEnd() else Signals.aiStart(it) }
        when (val mode = i.getStringExtra("mode")) {
            null -> Unit
            "REAL" -> { WidgetPreview.forced = null; Signals.clearCode(ctx) }
            "CODE" -> { WidgetPreview.forced = null; Signals.setCode(ctx, Signals.Code("482 913", "Para iniciar sesión", "Gmail", now - 10_000, now + 5 * 60_000)) }
            else -> WidgetPreview.forced = WidgetModel.Mode.valueOf(mode)
        }
        WidgetUpdater.refresh(ctx)
    }
}

/** Solo depuración: fija una tarjeta del carrusel o cambia cada cuánto pasa. */
object WidgetLayoutOverride {
    @Volatile var briefPage: Int? = null
    @Volatile var flipMs: Int? = null
}
