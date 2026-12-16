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
import com.appnotis.agenda.data.SuggestionStatus
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Mantiene el widget al día sin gastar batería:
 * - Se redibuja solo cuando cambia algo que enseña (tareas o planes pendientes), agrupando
 *   cambios seguidos en uno.
 * - Programa una alarma no exacta para el siguiente momento en que cambia solo (una tarea
 *   está a punto de empezar, ya pasó, o cambia el día). Nada de refrescos cada minuto.
 */
object WidgetUpdater {
    private const val TAG = "WidgetUpdater"
    private const val REQ = 7_800

    @OptIn(FlowPreview::class)
    fun start(app: Context) {
        AppNotisApp.scope.launch {
            AppNotisApp.store.state
                .map { s -> listOf(s.tasks, s.suggestions.filter { it.status == SuggestionStatus.PENDING }.map { it.id }, s.settings.widgetStyle, s.settings.alertsInWidget, s.settings.calendar) }
                .distinctUntilChanged()
                .drop(1) // el estado inicial ya lo pinta el propio widget
                .debounce(600)
                .collect { refresh(app) }
        }
        // Al activar o apagar el calendario, empieza (o deja) de leerlo.
        AppNotisApp.scope.launch {
            AppNotisApp.store.state.map { it.settings.calendar }.distinctUntilChanged().drop(1)
                .collect { com.appnotis.agenda.calendar.CalendarRepo.start(app) }
        }
        scheduleNext(app)
    }

    /** Redibuja solo un widget (el 4×1 al pasar de tarjeta), sea un «De un vistazo» o un GemNotes en una fila. */
    suspend fun updateBrief(ctx: Context, id: androidx.glance.GlanceId) {
        val brief = runCatching { GlanceAppWidgetManager(ctx).getGlanceIds(BriefWidget::class.java).contains(id) }.getOrDefault(true)
        runCatching { if (brief) BriefWidget().update(ctx, id) else GemWidget().update(ctx, id) }
            .onFailure { Log.w(TAG, "No pude pasar de tarjeta", it) }
    }

    suspend fun refresh(ctx: Context) {
        Signals.checkPresent(ctx)
        if (!hasWidgets(ctx)) return
        // Recién arrancada la app, el calendario aún no se ha leído: se lee antes de pintar para no
        // enseñar un día sin sus eventos.
        if (!com.appnotis.agenda.calendar.CalendarRepo.loaded) com.appnotis.agenda.calendar.CalendarRepo.refresh(ctx)
        // Lo que depende de la hora (esquina del destello, "en 25 min") se recalcula en cada refresco.
        Signals.version.value++
        runCatching { GemWidget().updateAll(ctx) }.onFailure { Log.w(TAG, "No pude actualizar el widget", it) }
        runCatching { BriefWidget().updateAll(ctx) }.onFailure { Log.w(TAG, "No pude actualizar el widget De un vistazo", it) }
        runCatching { ProgressWidget().updateAll(ctx) }.onFailure { Log.w(TAG, "No pude actualizar el widget de progreso", it) }
        scheduleNext(ctx)
    }

    private suspend fun hasWidgets(ctx: Context) = runCatching {
        val m = GlanceAppWidgetManager(ctx)
        m.getGlanceIds(GemWidget::class.java).isNotEmpty() || m.getGlanceIds(BriefWidget::class.java).isNotEmpty() || m.getGlanceIds(ProgressWidget::class.java).isNotEmpty()
    }.getOrDefault(false)

    fun scheduleNext(ctx: Context) {
        val at = listOfNotNull(WidgetModel.nextBoundary(AppNotisApp.store.current), Signals.nextExpiry(ctx)).min()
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
                // Cambio de día o de hora: relee el calendario (los eventos de hoy y mañana).
                com.appnotis.agenda.calendar.CalendarRepo.refresh(ctx)
                WidgetUpdater.refresh(ctx)
            } finally { done.finish() }
        }
    }
}

/**
 * Solo en builds de depuración (el receptor no se exporta en release): fuerza un estado para
 * revisar el diseño en el móvil.
 *   adb shell am broadcast -n com.appnotis.agenda/.widget.WidgetDebugReceiver --es mode CODE
 * mode: CODE | ALERT | MORNING | NEXT | CLOSED | REAL; style: refinado | expressive
 * torch true|false (enciende o apaga la linterna de verdad), battery 8 (-1 = la real), seedCal true|false
 */
class WidgetDebugReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val ctx = context.applicationContext
        if ((ctx.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) == 0) return
        val done = goAsync()
        AppNotisApp.scope.launch {
            try {
                // Datos de ejemplo para el emulador (sourceApp "Ejemplo" para poder quitarlos luego).
                // Resumen nocturno: --el offMinAgo 420 finge que el móvil lleva 7 h sin usarse; --ez wake true lo desbloquea.
                intent.getLongExtra("offMinAgo", -1).takeIf { it >= 0 }?.let { Signals.debugSetOff(ctx, System.currentTimeMillis() - it * 60_000) }
                if (intent.getBooleanExtra("seedNight", false)) {
                    val t0 = System.currentTimeMillis() - 6 * 3_600_000L
                    fun n(min: Int, app: String, who: String?, text: String, msg: Boolean = false, call: Boolean = false) =
                        com.appnotis.agenda.digest.NightNote(app, "ejemplo." + app.lowercase(), who, text, t0 + min * 60_000L, msg, call)
                    listOf(
                        n(5, "WhatsApp", "Marta", "¿Sigue en pie la cena de mañana a las 21:00?", msg = true),
                        n(9, "WhatsApp", "Marta", "Si quieres reservo yo en el italiano", msg = true),
                        n(40, "Amazon", "Ofertas de invierno", "Hasta un 40% en auriculares y altavoces"),
                        n(75, "Gmail", "Laura (Trabajo)", "La reunión del jueves pasa a las 10:30. Trae el informe, por favor"),
                        n(130, "WhatsApp", "Pádel jueves", "Carlos: @David ¿llevas tú las bolas?", msg = true),
                        n(190, "Correos", "Tu envío", "Tu paquete ya está disponible en la oficina de la plaza hasta el lunes"),
                        n(220, "Teléfono", "Mamá", "Llamada perdida", call = true),
                        n(260, "BBVA", "Cargo en tarjeta", "Cargo de 54,90 € en NETFLIX.COM"),
                        n(300, "Spotify", "Novedades", "Tu Daily Mix está listo"),
                        n(330, "WhatsApp", "Marta", "Vale, reservado a las 21:00 😊", msg = true),
                    ).forEach { com.appnotis.agenda.digest.NightDigest.add(ctx, it) }
                }
                if (intent.getBooleanExtra("wake", false)) Signals.onUserPresent(ctx)
                // Solo depuración: --ei testReminder 60 enseña el aviso de una tarea de prueba que empieza
                // dentro de 60 min, igual que el de verdad, sin guardar nada en la agenda.
                intent.getIntExtra("testReminder", -1).takeIf { it >= 0 }?.let { min ->
                    val fake = com.appnotis.agenda.data.Task(
                        id = "prueba-aviso", title = "Comprar el postre en el Eroski",
                        dueAt = System.currentTimeMillis() + min * 60_000L, remindBeforeMin = min, location = "Eroski",
                    )
                    com.appnotis.agenda.notify.Notifier.showReminder(ctx, fake, AppNotisApp.store.current.settings.snoozeMinutes)
                }
                // Solo depuración: aviso que insiste. --ei testNag N crea la tarea «prueba-insiste» que avisa
                // dentro de N min; --ez nagNow true adelanta la siguiente comprobación; --ez nagClear true la borra.
                intent.getIntExtra("testNag", -1).takeIf { it >= 0 }?.let { min ->
                    val due = System.currentTimeMillis() + min * 60_000L
                    com.appnotis.agenda.data.TaskOps.save(ctx, com.appnotis.agenda.data.Task(
                        id = "prueba-insiste", title = "Prueba: comprar el postre", dueAt = due, remindBeforeMin = 0, location = "Eroski",
                    ))
                }
                if (intent.getBooleanExtra("nagNow", false)) ctx.sendBroadcast(
                    Intent(ctx, com.appnotis.agenda.notify.ReminderReceiver::class.java)
                        .putExtra(com.appnotis.agenda.notify.ReminderScheduler.EXTRA_TASK_ID, "prueba-insiste")
                        .putExtra(com.appnotis.agenda.notify.ReminderScheduler.EXTRA_AGAIN, true)
                )
                if (intent.getBooleanExtra("nagClear", false)) com.appnotis.agenda.data.TaskOps.delete(ctx, "prueba-insiste")
                // Solo depuración: enseña (o quita) la animación de "IA trabajando" en el widget.
                // Solo depuración: --es layout brief|square|full|auto para ver cada diseño sin redimensionar.
                if (intent.hasExtra("briefPage")) { WidgetLayoutOverride.briefPage = intent.getIntExtra("briefPage", -1).takeIf { it >= 0 }; Signals.version.value++ }
                if (intent.hasExtra("flipMs")) { WidgetLayoutOverride.flipMs = intent.getIntExtra("flipMs", -1).takeIf { it > 0 }; Signals.version.value++ }
                // Linterna (de verdad), batería fingida y eventos de ejemplo, para probar los avisos.
                if (intent.hasExtra("torch")) kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) { Torch.set(ctx, intent.getBooleanExtra("torch", false)) }
                if (intent.hasExtra("torchFake")) { Torch.debugOn = intent.getBooleanExtra("torchFake", false); Signals.refresh(ctx) }
                if (intent.hasExtra("battery")) { Battery.debugLevel = intent.getIntExtra("battery", -1).takeIf { it >= 0 }; Battery.update(ctx) }
                if (intent.hasExtra("seedCal")) {
                    com.appnotis.agenda.calendar.CalendarRepo.debugEvents = if (intent.getBooleanExtra("seedCal", false)) com.appnotis.agenda.calendar.CalendarRepo.sample() else null
                    com.appnotis.agenda.calendar.CalendarRepo.refresh(ctx)
                }
                if (intent.getBooleanExtra("clearAlerts", false)) Signals.dismissAlert(ctx)
                intent.getStringExtra("layout")?.let { WidgetLayoutOverride.value = it.takeIf { v -> v != "auto" }; Signals.version.value++ }
                intent.getStringExtra("ai")?.let { if (it.isEmpty()) Signals.aiEnd() else Signals.aiStart(it) }
                if (intent.getBooleanExtra("seed", false)) {
                    val now = System.currentTimeMillis()
                    val zone = java.time.ZoneId.systemDefault()
                    val today = java.time.LocalDate.now(zone)
                    fun at(h: Int, m: Int) = today.atTime(h, m).atZone(zone).toInstant().toEpochMilli()
                    val samples = listOf(
                        com.appnotis.agenda.data.Task(title = "Gimnasio", dueAt = minOf(at(9, 0), now - 3_600_000), done = true, doneAt = now, sourceApp = "Ejemplo"),
                        com.appnotis.agenda.data.Task(title = "Llamar al dentista", dueAt = minOf(at(11, 0), now - 1_800_000), done = true, doneAt = now, sourceApp = "Ejemplo"),
                        com.appnotis.agenda.data.Task(
                            title = "Recoger el paquete", dueAt = now + 25 * 60_000, location = "Correos de la plaza",
                            note = "Cierra a las 20:00. Lleva el DNI y el código de recogida.", sourceApp = "Ejemplo",
                        ),
                        com.appnotis.agenda.data.Task(title = "Inglés", dueAt = minOf(now + 3 * 3_600_000, at(23, 0)), sourceApp = "Ejemplo"),
                        com.appnotis.agenda.data.Task(title = "Cena con Marta", dueAt = minOf(now + 5 * 3_600_000, at(23, 30)), sourceApp = "Ejemplo"),
                    )
                    samples.forEach { AppNotisApp.store.upsertTask(it) }
                }
                if (intent.getBooleanExtra("unseed", false)) AppNotisApp.store.update { s ->
                    s.copy(tasks = s.tasks.filterNot { it.sourceApp == "Ejemplo" })
                }
                if (intent.getBooleanExtra("purgeShell", false)) {
                    val gone = AppNotisApp.store.current.suggestions.filter { it.sourceApp == "Shell" }
                    Log.i("WidgetDebug", "Borro ${gone.size} propuestas de prueba: ${gone.map { it.title }}")
                    gone.forEach { com.appnotis.agenda.notify.Notifier.cancel(ctx, com.appnotis.agenda.notify.Notifier.suggestionNotifId(it.id)) }
                    AppNotisApp.store.update { s -> s.copy(suggestions = s.suggestions.filterNot { it.sourceApp == "Shell" }) }
                }
                intent.getStringExtra("style")?.let { st ->
                    AppNotisApp.store.update { it.copy(settings = it.settings.copy(widgetStyle = st)) }
                }
                when (val mode = intent.getStringExtra("mode")) {
                    null -> Unit
                    "REAL" -> { WidgetPreview.forced = null; Signals.clearCode(ctx); Signals.dismissMorning(ctx) }
                    "CODE" -> {
                        WidgetPreview.forced = null
                        val now = System.currentTimeMillis()
                        Signals.setCode(ctx, Signals.Code("482 913", "Para iniciar sesión", "Gmail", now - 10_000, now + 5 * 60_000))
                    }
                    else -> WidgetPreview.forced = WidgetModel.Mode.valueOf(mode)
                }
                WidgetUpdater.refresh(ctx)
            } finally { done.finish() }
        }
    }
}
