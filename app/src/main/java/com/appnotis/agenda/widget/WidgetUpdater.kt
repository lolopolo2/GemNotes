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
                .map { s -> s.tasks to s.suggestions.count { it.status == SuggestionStatus.PENDING } }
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
        val at = WidgetModel.nextBoundary(AppNotisApp.store.current)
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
