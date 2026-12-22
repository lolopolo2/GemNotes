package com.appnotis.agenda.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.PersistableBundle
import android.util.SizeF
import android.view.View
import android.widget.RemoteViews
import com.appnotis.agenda.AppNotisApp
import com.appnotis.agenda.MainActivity
import com.appnotis.agenda.R
import com.appnotis.agenda.calendar.CalendarRepo
import com.appnotis.agenda.data.TaskOps
import com.appnotis.agenda.weather.Forecast
import com.appnotis.agenda.weather.WeatherRepo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * El widget «De un vistazo». En una fila es una línea transparente sobre el fondo de pantalla: fecha y
 * tiempo, una tarjeta con lo que importa ahora (pasan solas) y un botón para apuntar. Estirado, una lista.
 * Son vistas normales del sistema: no hay nada en marcha mientras no cambia.
 */
class BriefWidgetReceiver : AppWidgetProvider() {
    override fun onUpdate(ctx: Context, m: AppWidgetManager, ids: IntArray) = draw(ctx)
    override fun onAppWidgetOptionsChanged(ctx: Context, m: AppWidgetManager, id: Int, o: Bundle?) = draw(ctx)

    private fun draw(ctx: Context) {
        val done = goAsync()
        AppNotisApp.scope.launch { try { WidgetUpdater.refresh(ctx.applicationContext) } finally { done.finish() } }
    }
}

/** Los toques del widget que no abren nada: marcar hecho, deshacer, pasar de tarjeta, copiar, linterna. */
class WidgetActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val ctx = context.applicationContext
        val arg = intent.data?.lastPathSegment.orEmpty()
        val done = goAsync()
        AppNotisApp.scope.launch {
            try {
                when (intent.action) {
                    DONE -> AppNotisApp.store.task(arg)?.takeIf { !it.done }?.let { t ->
                        TaskOps.setDone(ctx, t.id, true)
                        Signals.offerUndo(ctx, t.id, t.title)
                    }
                    UNDO -> { Signals.clearUndo(); TaskOps.setDone(ctx, arg, false) }
                    GO -> BriefNav.go(arg.toIntOrNull() ?: 0)
                    COPY -> Signals.code()?.let { c ->
                        // Marcado como sensible: Android no lo enseña en la vista previa del portapapeles.
                        val clip = ClipData.newPlainText("Código", c.code.replace(" ", "")).apply {
                            description.extras = PersistableBundle().apply { putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true) }
                        }
                        withContext(Dispatchers.Main) { ctx.getSystemService(ClipboardManager::class.java).setPrimaryClip(clip) }
                        Signals.copied = true
                    }
                    TORCH -> withContext(Dispatchers.Main) { Torch.off(ctx) }
                }
                WidgetUpdater.refresh(ctx)
            } finally { done.finish() }
        }
    }

    companion object {
        const val DONE = "com.appnotis.agenda.w.DONE"
        const val UNDO = "com.appnotis.agenda.w.UNDO"
        const val GO = "com.appnotis.agenda.w.GO"
        const val COPY = "com.appnotis.agenda.w.COPY"
        const val TORCH = "com.appnotis.agenda.w.TORCH"
    }
}

/**
 * Qué tarjeta se ve. El launcher las pasa solo y la app no se entera, así que se calcula por el tiempo
 * desde el último dibujo: un refresco no te devuelve a la primera.
 */
object BriefNav {
    const val FLIP_MS = 40_000L
    @Volatile private var start = 0
    @Volatile private var at = 0L
    @Volatile private var key = 0
    @Volatile private var forced = -1

    fun go(i: Int) { forced = i }

    /** Al dibujar: sigue donde iba, o vuelve a la primera si han cambiado las tarjetas. */
    fun place(count: Int, signature: Int, now: Long = System.currentTimeMillis()): Int {
        val i = when {
            forced in 0 until count -> forced
            signature != key || count == 0 -> 0
            else -> ((start + (now - at) / FLIP_MS) % count).toInt()
        }
        forced = -1; start = i; at = now; key = signature
        return i
    }
}

/** Dibuja [WidgetContent] con vistas del sistema. */
class WidgetRenderer(private val ctx: Context, private val c: WidgetContent, private val forecast: Forecast?) {
    private val pkg = ctx.packageName
    private val date = LocalDate.now().format(DateTimeFormatter.ofPattern("EEEE d", Locale.forLanguageTag("es"))).replaceFirstChar { it.uppercase() }

    /** Todos los tamaños de una vez: el launcher elige el que cabe, también mientras lo estiras. */
    fun build(): RemoteViews {
        val shown = BriefNav.place(c.cards.size, c.cards.map { it.title to it.task }.hashCode())
        return RemoteViews(
            mapOf(
                SizeF(110f, 40f) to line(shown, sub = false),
                SizeF(110f, 74f) to line(shown, sub = true),
                SizeF(180f, 150f) to list(2), SizeF(180f, 200f) to list(3), SizeF(180f, 250f) to list(4),
                SizeF(180f, 300f) to list(5), SizeF(180f, 350f) to list(6), SizeF(180f, 400f) to list(8),
            ),
        )
    }

    private fun line(shown: Int, sub: Boolean) = RemoteViews(pkg, R.layout.widget_line).apply {
        head(this)
        val many = c.cards.size > 1 && !c.solo
        setTextViewText(R.id.w_dots, "")
        removeAllViews(R.id.w_slot)
        if (many) {
            val f = RemoteViews(pkg, R.layout.widget_flipper)
            f.removeAllViews(R.id.w_flipper)
            // La que toca va la primera (en vez de saltar a ella): así un refresco no hace parpadear el texto.
            for (k in c.cards.indices) {
                val i = (shown + k) % c.cards.size
                f.addView(R.id.w_flipper, page(c.cards[i], sub, next = (i + 1) % c.cards.size))
            }
            addView(R.id.w_slot, f)
        } else addView(R.id.w_slot, page(c.cards.first(), sub, next = null))
    }

    private fun page(card: Card, sub: Boolean, next: Int?) = RemoteViews(pkg, R.layout.widget_page).apply {
        fill(this, card)
        // Un título largo cabe mejor con la letra algo menor.
        if (card.title.length > 22) setTextViewTextSize(R.id.p_title, android.util.TypedValue.COMPLEX_UNIT_SP, 17f)
        if (!sub) setViewVisibility(R.id.p_sub, View.GONE)
        if (next == null) setViewVisibility(R.id.p_next, View.GONE) else setOnClickPendingIntent(R.id.p_next, act(WidgetActionReceiver.GO, "$next"))
    }

    private fun list(rows: Int) = RemoteViews(pkg, R.layout.widget_list).apply {
        head(this)
        setTextViewText(R.id.w_dots, "")
        removeAllViews(R.id.w_slot)
        c.cards.take(rows).forEach { addView(R.id.w_slot, RemoteViews(pkg, R.layout.widget_row).apply { fill(this, it) }) }
    }

    private fun fill(v: RemoteViews, card: Card) {
        v.setImageViewResource(R.id.p_icon, card.icon)
        v.setTextViewText(R.id.p_title, card.title)
        v.setTextViewText(R.id.p_sub, card.sub.orEmpty())
        v.setViewVisibility(R.id.p_sub, if (card.sub.isNullOrEmpty()) View.GONE else View.VISIBLE)
        val tap = tap(card.tap)
        v.setOnClickPendingIntent(R.id.p_body, tap)
        // En una tarea, el círculo la marca como hecha (cada tarjeta lleva la suya: nunca se marca otra).
        v.setOnClickPendingIntent(R.id.p_icon, card.task?.let { act(WidgetActionReceiver.DONE, it) } ?: tap)
        v.setContentDescription(R.id.p_icon, if (card.task != null) "Marcar como hecha: ${card.title}" else null)
    }

    private fun head(v: RemoteViews) {
        v.setTextViewText(R.id.w_date, date)
        v.setOnClickPendingIntent(R.id.w_head, tap(Tap.Today))
        forecast?.takeIf { it.fresh(System.currentTimeMillis()) }?.let {
            v.setImageViewResource(R.id.w_wx, wxIcon(it.code, it.isDay))
            v.setTextViewText(R.id.w_temp, "${it.temp}°")
            v.setContentDescription(R.id.w_wx, Forecast.describe(it.code))
            v.setViewVisibility(R.id.w_wx, View.VISIBLE); v.setViewVisibility(R.id.w_temp, View.VISIBLE)
        }
        val (icon, label, go) = when (c.button) {
            WidgetButton.ADD -> Triple(R.drawable.ic_w_plus, "Apuntar un recordatorio", open(Intent(ctx, MainActivity::class.java).setAction(MainActivity.ACTION_WRITE)))
            WidgetButton.COPY -> Triple(R.drawable.ic_w_copy, "Copiar el código", act(WidgetActionReceiver.COPY, ""))
            WidgetButton.TORCH -> Triple(R.drawable.ic_w_off, "Apagar la linterna", act(WidgetActionReceiver.TORCH, ""))
        }
        v.setImageViewResource(R.id.w_button, icon)
        v.setContentDescription(R.id.w_button, label)
        v.setOnClickPendingIntent(R.id.w_button, go)
    }

    private fun act(action: String, arg: String) = PendingIntent.getBroadcast(
        ctx, 0, Intent(ctx, WidgetActionReceiver::class.java).setAction(action).setData(Uri.Builder().scheme("ango").authority("w").appendPath(arg).build()),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    private fun open(i: Intent) = PendingIntent.getActivity(
        ctx, 0, i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    private fun today() = open(Intent(ctx, MainActivity::class.java).putExtra(MainActivity.EXTRA_TAB, MainActivity.TAB_TODAY))

    private fun tap(t: Tap): PendingIntent = when (t) {
        Tap.Today -> today()
        is Tap.Event -> open(CalendarRepo.openIntent(t.id))
        is Tap.App -> t.pkg?.let { ctx.packageManager.getLaunchIntentForPackage(it) }?.let(::open) ?: today()
        Tap.Phone -> open(Intent(Intent.ACTION_DIAL))
        Tap.Saver -> open(Intent(android.provider.Settings.ACTION_BATTERY_SAVER_SETTINGS))
        Tap.Torch -> act(WidgetActionReceiver.TORCH, "")
        Tap.Copy -> act(WidgetActionReceiver.COPY, "")
        is Tap.Undo -> act(WidgetActionReceiver.UNDO, t.id)
    }
}

/** Junta lo que sabe Ango ahora mismo para el widget. */
object WidgetState {
    fun content(now: Long = System.currentTimeMillis()): WidgetContent {
        val state = AppNotisApp.store.current
        val s = state.settings
        val events = CalendarRepo.unclaimed(CalendarRepo.events.value, state.tasks)
        val alerts = Signals.alerts(now)
        val today = LocalDate.now()
        val model = WidgetModel.from(
            state, now, Signals.code(now).takeIf { s.codesInWidget },
            alerts = if (s.alertsInWidget) alerts.filter { it.kind != Signals.Alert.Kind.PARCEL } else emptyList(),
            torchOn = s.alertsInWidget && Torch.isOn,
            batteryLow = Battery.lowLevel.takeIf { s.alertsInWidget },
            events = events.filter { it.special == null },
        )
        return widgetContent(
            model, now, Signals.done(now), Signals.copied, WeatherRepo.forecast.value.takeIf { WeatherRepo.on(s) },
            parcels = if (s.parcels) alerts.filter { it.kind == Signals.Alert.Kind.PARCEL } else emptyList(),
            // Los de todo el día de hoy salen siempre; los especiales, también la víspera.
            today = events.filter { it.date == today && it.allDay && (it.special == null || s.celebrations) },
            tomorrow = events.filter { it.date == today.plusDays(1) && it.special != null && s.celebrations },
        )
    }
}
