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
                .map { s -> Triple(s.tasks, s.suggestions.filter { it.status == SuggestionStatus.PENDING }.map { it.id }, s.settings.widgetStyle) }
                .distinctUntilChanged()
                .drop(1) // el estado inicial ya lo pinta el propio widget
                .debounce(600)
                .collect { refresh(app) }
        }
        scheduleNext(app)
    }

    suspend fun refresh(ctx: Context) {
        if (!hasWidgets(ctx)) return
        runCatching { GemWidget().updateAll(ctx) }.onFailure { Log.w(TAG, "No pude actualizar el widget", it) }
        scheduleNext(ctx)
    }

    private suspend fun hasWidgets(ctx: Context) =
        runCatching { GlanceAppWidgetManager(ctx).getGlanceIds(GemWidget::class.java).isNotEmpty() }.getOrDefault(false)

    fun scheduleNext(ctx: Context) {
        val at = listOfNotNull(WidgetModel.nextBoundary(AppNotisApp.store.current), Signals.nextExpiry(ctx)).min()
        val pi = PendingIntent.getBroadcast(
            ctx, REQ, Intent(ctx, WidgetTickReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        ctx.getSystemService(AlarmManager::class.java).setAndAllowWhileIdle(AlarmManager.RTC, at, pi)
    }
}

/** Despierta (sin encender la pantalla: RTC, no RTC_WAKEUP) para que el widget cambie a su hora. */
class WidgetTickReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val ctx = context.applicationContext
        val done = goAsync()
        AppNotisApp.scope.launch {
            try { WidgetUpdater.refresh(ctx) } finally { done.finish() }
        }
    }
}

/**
 * Solo en builds de depuración (el receptor no se exporta en release): fuerza un estado para
 * revisar el diseño en el móvil.
 *   adb shell am broadcast -n com.appnotis.agenda/.widget.WidgetDebugReceiver --es mode CODE
 * mode: CODE | MENTION | MORNING | NEXT | CLOSED | REAL; style: refinado | expressive
 */
class WidgetDebugReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val ctx = context.applicationContext
        if ((ctx.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) == 0) return
        val done = goAsync()
        AppNotisApp.scope.launch {
            try {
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
