package com.appnotis.agenda.widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.util.Log
import com.appnotis.agenda.AppNotisApp
import com.appnotis.agenda.calendar.CalendarRepo
import com.appnotis.agenda.data.Task
import com.appnotis.agenda.data.TaskOps
import com.appnotis.agenda.weather.Forecast
import com.appnotis.agenda.weather.WeatherRepo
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
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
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
    private val lock = Mutex()

    @OptIn(FlowPreview::class)
    fun start(app: Context) {
        AppNotisApp.scope.launch {
            AppNotisApp.store.state
                .map { s -> listOf(s.tasks, s.settings) }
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

    /** Redibuja el widget. Los refrescos seguidos se hacen de uno en uno. */
    suspend fun refresh(ctx: Context) = lock.withLock {
        val m = AppWidgetManager.getInstance(ctx)
        val ids = m.getAppWidgetIds(ComponentName(ctx, BriefWidgetReceiver::class.java))
        if (ids.isEmpty()) return@withLock
        // Recién arrancada la app, el calendario aún no se ha leído: se lee antes de pintar para no
        // enseñar un día sin sus eventos.
        if (!CalendarRepo.loaded) withContext(Dispatchers.IO) { CalendarRepo.refresh(ctx) }
        runCatching { for (id in ids) m.updateAppWidget(id, renderer(ctx, m, intArrayOf(id)).build()) }
            .onFailure { Log.w(TAG, "No pude actualizar el widget", it) }
        scheduleNext(ctx)
    }

    private fun renderer(ctx: Context, m: AppWidgetManager, ids: IntArray): WidgetRenderer {
        // El ancho de verdad (el del más estrecho, si hay varios), para ajustar la letra.
        val width = ids.toList().mapNotNull { id -> m.getAppWidgetOptions(id).getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH).takeIf { it > 0 } }.minOrNull() ?: 340
        val tall = ids.toList().mapNotNull { id -> m.getAppWidgetOptions(id).getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT).takeIf { it > 0 } }.minOrNull()
        val s = AppNotisApp.store.current.settings
        return WidgetRenderer(ctx, WidgetState.content(), WeatherRepo.forecast.value.takeIf { WeatherRepo.on(s) }, WidgetStyle.of(s.widgetStyle), width, if (s.widgetElastic) tall else null)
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
 *   adb shell am broadcast -n com.appnotis.agenda/.widget.WidgetDebugReceiver --es show CODE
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
        if (i.hasExtra("torch")) withContext(Dispatchers.Main) { Torch.set(ctx, i.getBooleanExtra("torch", false)) }
        if (i.hasExtra("torchFake")) { Torch.debugOn = i.getBooleanExtra("torchFake", false); Signals.refresh(ctx) }
        if (i.hasExtra("battery")) { Battery.debugLevel = i.getIntExtra("battery", -1).takeIf { it >= 0 }; Battery.update(ctx) }
        if (i.hasExtra("seedCal")) {
            CalendarRepo.debugEvents = if (i.getBooleanExtra("seedCal", false)) CalendarRepo.sample() else null
            CalendarRepo.refresh(ctx)
        }
        // --es style pildora|an|hoja: cambia el diseño del widget.
        i.getStringExtra("style")?.let { st -> AppNotisApp.store.updateSettings { it.copy(widgetStyle = st) } }
        // --ez elastic true: tarjetas elásticas.
        if (i.hasExtra("elastic")) AppNotisApp.store.updateSettings { it.copy(widgetElastic = i.getBooleanExtra("elastic", false)) }
        // --es an Thinking: deja a An en un ánimo; --es an "" la suelta.
        i.getStringExtra("an")?.let { n -> com.appnotis.agenda.ui.components.AnLife.forced.value = com.appnotis.agenda.ui.components.Mood.entries.firstOrNull { it.name == n } }
        // --es show CODE|CALL|BANK|PARCEL|RAIN|REAL: mete una señal de ejemplo, como si acabara de llegar.
        fun alert(k: Signals.Alert.Kind, label: String, title: String, ago: Int) =
            Signals.addAlert(ctx, Signals.Alert(k, label, title, null, label, null, now - ago * 60_000L, now + 3_600_000L))
        when (i.getStringExtra("show")) {
            "CODE" -> Signals.setCode(ctx, Signals.Code("482 913", "Para iniciar sesión", "Gmail", now - 10_000, now + 5 * 60_000))
            "CALL" -> alert(Signals.Alert.Kind.CALL, "Llamada perdida", "Mamá", 4)
            "BANK" -> alert(Signals.Alert.Kind.BANK, "BBVA", "Cargo de 54,90 € en NETFLIX.COM", 12)
            "PARCEL" -> alert(Signals.Alert.Kind.PARCEL, "Llega hoy", "Paquete de Amazon", 30)
            "RAIN" -> WeatherRepo.forecast.value = Forecast(
                now, 14, 2, true, (0..12).map { h -> Forecast.Hour(now - now % 3_600_000 + h * 3_600_000L, if (h in 4..6) 80 else 10, if (h in 4..6) 1.2 else 0.0, if (h in 4..6) 61 else 2) },
                listOf(Forecast.Day(7, 16, 80, 61), Forecast.Day(5, 12, 20, 3)),
            )
            "REAL" -> { Signals.clearCode(ctx); Signals.dismissAlert(ctx) }
        }
        WidgetUpdater.refresh(ctx)
    }
}

