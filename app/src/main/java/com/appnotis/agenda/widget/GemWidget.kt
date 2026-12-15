package com.appnotis.agenda.widget

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.PersistableBundle
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.dp
import androidx.glance.GlanceId
import androidx.glance.GlanceTheme
import androidx.glance.LocalSize
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.padding
import androidx.glance.action.Action
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.provideContent
import com.appnotis.agenda.AppNotisApp
import com.appnotis.agenda.MainActivity
import com.appnotis.agenda.data.Settings
import com.appnotis.agenda.data.TaskOps
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Widget inteligente de la pantalla de inicio (sustituye al Now Brief). Enseña una sola cosa
 * importante según la prioridad de [WidgetModel.Mode] y se dibuja en uno de los dos estilos
 * de docs/widget/README.md, a elegir en Ajustes: [RefinadoContent] o [ExpressiveContent].
 */
open class GemWidget : GlanceAppWidget() {

    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        // Si la app acaba de arrancar, lee el calendario antes del primer dibujo.
        if (!com.appnotis.agenda.calendar.CalendarRepo.loaded) {
            withContext(Dispatchers.IO) { com.appnotis.agenda.calendar.CalendarRepo.refresh(context) }
        }
        provideContent {
            // Se lee dentro de la composición: mientras la sesión de Glance sigue viva, cualquier
            // cambio del Store redibuja el widget al momento.
            val state by AppNotisApp.store.state.collectAsState()
            val signals by Signals.version.collectAsState()
            val model = remember(state, signals) { WidgetPreview.model(context, state) }
            val expressive = state.settings.widgetStyle == STYLE_EXPRESSIVE
            GlanceTheme {
                val size = LocalSize.current
                // Un solo widget que cambia de diseño según el tamaño que le des al estirarlo:
                // 1 fila → línea transparente con carrusel; estrecho → tarjeta cuadrada; si no, el completo.
                val layout = WidgetLayoutOverride.value ?: when {
                    size.height < 130.dp -> LAYOUT_BRIEF
                    size.width < 230.dp -> LAYOUT_SQUARE
                    else -> LAYOUT_FULL
                }
                if (layout == LAYOUT_BRIEF) {
                    // En la línea transparente, el trabajo de la IA sale como una tarjeta más.
                    BriefContent(context, model, Signals.aiWork)
                    return@GlanceTheme
                }
                val compact = size.height < 230.dp
                // El destello de la IA cambia de esquina cada 40 minutos para no tapar siempre lo mismo.
                val corner = AI_CORNERS[((System.currentTimeMillis() / (40 * 60_000L)) % AI_CORNERS.size).toInt()]
                androidx.glance.layout.Box(androidx.glance.GlanceModifier.fillMaxSize(), contentAlignment = corner) {
                    when {
                        layout == LAYOUT_SQUARE -> SquareContent(context, model, expressive)
                        expressive -> ExpressiveContent(context, model, compact)
                        else -> RefinadoContent(context, model, compact)
                    }
                    // Mientras Gemini Nano trabaja, una píldora animada encima (en el cuadrado, solo la estrella).
                    Signals.aiWork?.let { w ->
                        androidx.glance.layout.Box(androidx.glance.GlanceModifier.padding(12.dp)) {
                            AiBadge(context, w, showLabel = layout != LAYOUT_SQUARE)
                        }
                    }
                }
            }
        }
    }

    companion object {
        const val STYLE_REFINADO = "refinado"
        const val STYLE_EXPRESSIVE = "expressive"
        const val LAYOUT_BRIEF = "brief"
        const val LAYOUT_SQUARE = "square"
        const val LAYOUT_FULL = "full"
    }
}

/** Solo depuración: fuerza un diseño (brief | square | full) sin tener que redimensionar el widget. */
object WidgetLayoutOverride {
    @Volatile var value: String? = null
    /** Solo depuración: en la línea 4×1, enseña fija la tarjeta n (para revisarlas una a una). */
    @Volatile var briefPage: Int? = null
    /** Solo para grabar demos: cada cuánto pasa el carrusel (null = 15 s). */
    @Volatile var flipMs: Int? = null
}

class GemWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = GemWidget()
}

/**
 * "De un vistazo": el mismo widget, pero en el selector aparece aparte y empieza en 4×1 (línea
 * transparente con carrusel). Si lo estiras, se convierte en la tarjeta 2×2 o en la completa.
 */
class BriefWidget : GemWidget()

class BriefWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = BriefWidget()
}

// ---------------------------------------------------------------- acciones

val TASK_ID = ActionParameters.Key<String>("taskId")
val SUGGESTION_ID = ActionParameters.Key<String>("suggestionId")

/** Botón "Hecho". */
class DoneAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val id = parameters[TASK_ID]?.takeIf { it.isNotEmpty() } ?: return
        TaskOps.setDone(context, id, true)
        // El Store avisa al widget (WidgetUpdater); aquí no hace falta nada más.
    }

}

val POSTPONE = ActionParameters.Key<String>("postpone")

/** Esquinas por las que va pasando el destello de la IA en el widget. */
val AI_CORNERS = listOf(
    androidx.glance.layout.Alignment.TopEnd, androidx.glance.layout.Alignment.BottomStart,
    androidx.glance.layout.Alignment.TopStart, androidx.glance.layout.Alignment.BottomEnd,
)

/** Opciones de posponer: texto del botón, código y lo que lee el lector de pantalla. */
val POSTPONE_OPTIONS = listOf(
    Triple("+15 min", "15m", "Posponer 15 minutos"),
    Triple("+1 h", "1h", "Posponer una hora"),
    Triple("Mañana", "tomorrow", "Pasar a mañana"),
)

/** Zona táctil mínima de los botones del widget. */
val TOUCH = 48.dp

/** "+15 min", "+1 h" o "Mañana": mueve la tarea sin abrir la app. */
class PostponeAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val id = parameters[TASK_ID]?.takeIf { it.isNotEmpty() } ?: return
        TaskOps.postpone(context, id, parameters[POSTPONE] ?: "15m")
    }
}

/** "Copiar código": al portapapeles marcado como sensible (Android no lo enseña en la vista previa). */
class CopyCodeAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val c = Signals.code() ?: return
        val clip = ClipData.newPlainText("Código", c.code.replace(" ", "")).apply {
            description.extras = PersistableBundle().apply { putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true) }
        }
        withContext(Dispatchers.Main) {
            context.getSystemService(ClipboardManager::class.java).setPrimaryClip(clip)
        }
    }
}

/** "Ya está": se olvida el código y el widget vuelve a lo de antes. */
class ClearCodeAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) =
        Signals.clearCode(context)
}

/** "Guardar plan": acepta la sugerencia y la convierte en tarea. */
class AcceptPlanAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val id = parameters[SUGGESTION_ID] ?: return
        TaskOps.acceptSuggestion(context, id)
    }
}

val ALERT_AT = ActionParameters.Key<Long>("alertAt")

/** "Apagar": apaga la linterna (sin permisos: Android deja que cualquier app la apague). */
class TorchOffAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) =
        withContext(Dispatchers.Main) { Torch.off(context) }
}

/** "Ya está" en un aviso: se quita del widget (la notificación sigue en la barra). */
class DismissAlertAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) =
        Signals.dismissAlert(context, parameters[ALERT_AT])
}

fun dismissAlertAction(a: Signals.Alert): Action = actionRunCallback<DismissAlertAction>(actionParametersOf(ALERT_AT to a.at))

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

/** Texto del botón principal de un aviso. */
fun Signals.Alert.actionLabel(): String = when (kind) {
    Signals.Alert.Kind.TORCH -> "Apagar"
    Signals.Alert.Kind.CALL -> "Llamar"
    Signals.Alert.Kind.BANK -> "Ver"
    Signals.Alert.Kind.BATTERY -> "Ahorro"
}

fun Signals.Alert.icon(): Int = when (kind) {
    Signals.Alert.Kind.TORCH -> com.appnotis.agenda.R.drawable.ic_w_flashlight
    Signals.Alert.Kind.CALL -> com.appnotis.agenda.R.drawable.ic_w_call_missed
    Signals.Alert.Kind.BANK -> com.appnotis.agenda.R.drawable.ic_w_bank
    Signals.Alert.Kind.BATTERY -> com.appnotis.agenda.R.drawable.ic_w_battery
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

/** Abre un evento del calendario (o la app, si no es un evento). */
fun openItem(ctx: Context, i: WidgetModel.Item): Action =
    i.eventId?.let { actionStartActivity(com.appnotis.agenda.calendar.CalendarRepo.openIntent(it)) } ?: openApp(ctx)

/** Cierra el resumen "Mientras dormías". */
class DismissMorningAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) =
        Signals.dismissMorning(context)
}

fun doneAction(id: String) = actionRunCallback<DoneAction>(actionParametersOf(TASK_ID to id))
fun postponeAction(id: String, how: String) = actionRunCallback<PostponeAction>(actionParametersOf(TASK_ID to id, POSTPONE to how))
fun acceptAction(id: String) = actionRunCallback<AcceptPlanAction>(actionParametersOf(SUGGESTION_ID to id))

fun openApp(ctx: Context, tab: String? = null): Action = actionStartActivity(
    Intent(ctx, MainActivity::class.java)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        .apply { tab?.let { putExtra(MainActivity.EXTRA_TAB, it) } }
)

/** Abre la app de la que vino un mensaje ("WhatsApp") o, si no se encuentra, los planes de GemNotes. */
fun openSource(ctx: Context, appLabel: String?): Action {
    val pm = ctx.packageManager
    val pkg = Settings.KNOWN_APPS.firstOrNull { p ->
        runCatching {
            pm.getApplicationLabel(pm.getApplicationInfo(p, PackageManager.ApplicationInfoFlags.of(0))).toString() == appLabel
        }.getOrDefault(false)
    }
    val launch = pkg?.let { pm.getLaunchIntentForPackage(it) }
    return if (launch != null) actionStartActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    else openApp(ctx, MainActivity.TAB_SUGGESTIONS)
}

/** Construye el modelo con las señales en memoria (y, en depuración, la vista previa forzada). */
object WidgetPreview {
    /** Solo depuración: fuerza un estado para revisarlo en el móvil (null = el real). */
    @Volatile var forced: WidgetModel.Mode? = null
        set(v) { field = v; Signals.version.value++ }

    fun model(ctx: Context, state: com.appnotis.agenda.data.AppState): WidgetModel {
        val now = System.currentTimeMillis()
        val real = WidgetModel.from(
            state, now, Signals.code(now), Signals.morning(ctx, now), com.appnotis.agenda.digest.NightDigest.current(ctx),
            alerts = if (state.settings.alertsInWidget) Signals.alerts(now) else emptyList(),
            torchOn = state.settings.alertsInWidget && Torch.isOn,
            batteryLow = Battery.lowLevel.takeIf { state.settings.alertsInWidget },
            events = com.appnotis.agenda.calendar.CalendarRepo.events.value,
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
            WidgetModel.Mode.MORNING -> real.copy(
                mode = WidgetModel.Mode.MORNING,
                slept = real.slept ?: "7 h",
                digest = real.digest ?: com.appnotis.agenda.digest.Digest(
                    since = now - 7 * 3_600_000, until = now,
                    headline = "Marta te escribió 4 veces",
                    points = listOf(
                        com.appnotis.agenda.digest.DigestPoint("WhatsApp", "¿Sigue en pie la cena de las 21:00? Reservo yo", 3),
                        com.appnotis.agenda.digest.DigestPoint("Correos", "Tu paquete ya está en la oficina de la plaza", 2),
                        com.appnotis.agenda.digest.DigestPoint("Gmail", "La reunión del jueves pasa a las 10:30", 2),
                        com.appnotis.agenda.digest.DigestPoint("Amazon", "Ofertas de invierno", 1),
                    ),
                    footer = "23 avisos de 6 apps · WhatsApp 12, Gmail 5, Correos 2", total = 23,
                ),
                morning = real.morning.ifEmpty {
                    listOf(
                        WidgetModel.Line("W", "Marta confirmó la cena de las 21:00"),
                        WidgetModel.Line("C", "Tu paquete ya está en Correos"),
                        WidgetModel.Line("G", "La reunión del jueves pasa a las 10:30"),
                    )
                },
            )
            WidgetModel.Mode.NEXT -> if (real.focus != null) real.copy(mode = WidgetModel.Mode.NEXT) else real.copy(
                mode = WidgetModel.Mode.NEXT, level = WidgetModel.Level.SOON, done = 2, total = 5,
                focus = WidgetModel.Item("", "Recoger el paquete", "17:30", "Correos de la plaza", true, false, relative = "en 25 min", time = "17:30"),
                context = "Cierra a las 20:00. Lleva el DNI y el código de recogida.",
                next = listOf(
                    WidgetModel.Item("", "Inglés", "19:00", null, true, false, time = "19:00"),
                    WidgetModel.Item("", "Cena con Marta", "21:00", null, true, false, time = "21:00"),
                ),
            )
            else -> real.copy(mode = forced!!)
        }
    }
}

/** Texto de la cabecera a la derecha: "2 de 5 hechas" o la fecha corta. */
fun WidgetModel.progressLabel(): String = if (total > 0) "$done de $total hechas" else shortDate

/** "Caduca a las 14:35" (el widget no puede contar segundos sin despertar la app). */
fun Signals.Code.expiryLabel(): String =
    "Caduca a las " + com.appnotis.agenda.data.Fmt.time(expiresAt)

fun Signals.Code.agoLabel(now: Long = System.currentTimeMillis()): String {
    val s = (now - receivedAt) / 1000
    return when {
        s < 60 -> "hace ${s.coerceAtLeast(1)} s"
        else -> "hace ${s / 60} min"
    }
}

/** Primera tarea con hora de hoy ("09:00 Gimnasio") para el resumen al despertar. */
fun WidgetModel.firstLabel(): String? = focus?.let { f -> listOfNotNull(f.time?.takeIf { f.isToday }, f.title).joinToString(" ") }

