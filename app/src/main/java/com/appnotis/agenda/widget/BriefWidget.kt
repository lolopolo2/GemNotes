package com.appnotis.agenda.widget

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.glance.GlanceId
import androidx.glance.GlanceTheme
import androidx.glance.action.Action
import androidx.glance.action.ActionParameters
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.provideContent
import com.appnotis.agenda.AppNotisApp
import com.appnotis.agenda.MainActivity
import com.appnotis.agenda.calendar.CalendarRepo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** El widget «De un vistazo»: una línea transparente sobre el fondo de pantalla con lo que importa ahora. */
class BriefWidget : GlanceAppWidget() {

    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        // Si la app acaba de arrancar, lee el calendario antes del primer dibujo.
        if (!CalendarRepo.loaded) withContext(Dispatchers.IO) { CalendarRepo.refresh(context) }
        provideContent {
            // Se lee dentro de la composición: mientras la sesión de Glance sigue viva, cualquier
            // cambio del Store redibuja el widget al momento.
            val state by AppNotisApp.store.state.collectAsState()
            val signals by Signals.version.collectAsState()
            val model = remember(state, signals) { WidgetPreview.model(state) }
            GlanceTheme { BriefContent(context, model, Signals.aiWork) }
        }
    }
}

class BriefWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = BriefWidget()
}

/** Tocar la linterna encendida la apaga (sin permisos: Android deja que cualquier app la apague). */
class TorchOffAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) =
        withContext(Dispatchers.Main) { Torch.off(context) }
}

/** Lo que hace tocar un aviso: apagar la linterna, abrir el teléfono o el banco, o el ahorro de batería. */
fun alertAction(ctx: Context, a: Signals.Alert): Action = when (a.kind) {
    Signals.Alert.Kind.TORCH -> actionRunCallback<TorchOffAction>()
    Signals.Alert.Kind.BATTERY -> actionStartActivity(
        Intent(android.provider.Settings.ACTION_BATTERY_SAVER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
    )
    else -> a.pkg?.let { ctx.packageManager.getLaunchIntentForPackage(it) }
        ?.let { actionStartActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        ?: if (a.kind == Signals.Alert.Kind.CALL) actionStartActivity(Intent(Intent.ACTION_DIAL).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) else openApp(ctx)
}

/** "ahora", "hace 5 min", "hace 2 h". */
fun Signals.Alert.agoLabel(now: Long = System.currentTimeMillis()): String {
    val ms = now - at
    return when {
        ms < 60_000 -> "ahora"
        ms < 3_600_000 -> "hace ${ms / 60_000} min"
        else -> "hace ${ms / 3_600_000} h"
    }
}

fun openApp(ctx: Context, tab: String? = null): Action = actionStartActivity(
    Intent(ctx, MainActivity::class.java)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        .apply { tab?.let { putExtra(MainActivity.EXTRA_TAB, it) } },
)

/** Construye el modelo con las señales en memoria (y, en depuración, la vista previa forzada). */
object WidgetPreview {
    /** Solo depuración: fuerza un estado para revisarlo en el móvil (null = el real). */
    @Volatile var forced: WidgetModel.Mode? = null
        set(v) { field = v; Signals.version.value++ }

    fun model(state: com.appnotis.agenda.data.AppState): WidgetModel {
        val now = System.currentTimeMillis()
        val alertsOn = state.settings.alertsInWidget
        val real = WidgetModel.from(
            state, now, Signals.code(now),
            alerts = if (alertsOn) Signals.alerts(now) else emptyList(),
            torchOn = alertsOn && Torch.isOn,
            batteryLow = Battery.lowLevel.takeIf { alertsOn },
            events = CalendarRepo.unclaimed(CalendarRepo.events.value, state.tasks),
        )
        return when (forced) {
            null -> real
            WidgetModel.Mode.ALERT -> real.copy(
                mode = WidgetModel.Mode.ALERT,
                level = WidgetModel.Level.CRITICAL,
                alerts = real.alerts.ifEmpty {
                    listOf(
                        Signals.Alert(Signals.Alert.Kind.CALL, "Llamada perdida", "Mamá", null, "Teléfono", "com.google.android.dialer", now - 4 * 60_000, now + 3_600_000),
                        Signals.Alert(Signals.Alert.Kind.BANK, "BBVA", "Cargo de 54,90 € en NETFLIX.COM", "Tarjeta ··4821", "BBVA", "com.bbva.bbvacontigo", now - 12 * 60_000, now + 3_600_000),
                    )
                },
            )
            else -> real.copy(mode = forced!!)
        }
    }
}
