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
import android.util.TypedValue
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
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * El widget «De un vistazo», en tres diseños ([WidgetStyle]). En una fila: una tarjeta con lo más próximo
 * en grande (el resto pasan solas) y un botón para apuntar. Estirado, una lista.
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

/** Los diseños del widget, a elegir en Ajustes. Todos usan los colores del fondo de pantalla. */
enum class WidgetStyle(
    val key: String, val label: String,
    val layout: Int, val page: Int, val listBg: Int, val text: Int, val sub: Int, val button: Int, val onButton: Int,
    /** Lo que ocupa la cabecera cuando está estirado (dp). */
    val head: Int,
    /** Lo que ocupa todo lo que no es texto en una fila (dp). */
    val taken: Int,
) {
    PILL("pildora", "Píldora", R.layout.widget_pill, R.layout.widget_page_pill, R.drawable.w_pill_list, R.color.w_pill_text, R.color.w_pill_sub, R.drawable.w_pill_btn_bg, R.color.w_pill_on, 66, 185),
    AN("an", "An te lo cuenta", R.layout.widget_an, R.layout.widget_page, R.drawable.w_bubble_bg, R.color.w_bubble_text, R.color.w_bubble_sub, R.drawable.w_bubble_btn_bg, R.color.w_bubble_on, 78, 222),
    LEAF("hoja", "Hoja de calendario", R.layout.widget_leaf, R.layout.widget_page, R.drawable.w_side_bg, R.color.w_side_text, R.color.w_side_sub, R.drawable.w_side_btn_bg, R.color.w_side_on, 98, 209);

    companion object {
        fun of(key: String) = entries.firstOrNull { it.key == key } ?: PILL
    }
}

/** La cara de An en el widget, según lo que pasa. */
fun anFace(c: WidgetContent, hour: Int): Int = when {
    c.solo -> R.drawable.an_wide
    c.cards.first().icon == R.drawable.ic_wx_rain || c.cards.first().icon == R.drawable.ic_wx_snow -> R.drawable.an_up
    hour >= 23 || hour < 7 -> R.drawable.an_sleep
    c.cards.any { it.icon == R.drawable.ic_w_check } || c.cards.first().icon == R.drawable.ic_w_star -> R.drawable.an_happy
    else -> R.drawable.an_look
}

/** Dibuja [WidgetContent] con vistas del sistema, en el diseño elegido. */
class WidgetRenderer(private val ctx: Context, private val c: WidgetContent, private val forecast: Forecast?, private val style: WidgetStyle, width: Int) {
    /** El ancho que queda para el texto (dp). */
    private val room = (width - style.taken).coerceAtLeast(80)
    private val pkg = ctx.packageName
    private val es = Locale.forLanguageTag("es")
    private val today = LocalDate.now()
    private val sky = forecast?.takeIf { it.fresh(System.currentTimeMillis()) }
    private fun date(pattern: String) = today.format(DateTimeFormatter.ofPattern(pattern, es)).replaceFirstChar { it.uppercase() }
    /** "Martes 22, 14°". */
    private val headline = listOfNotNull(date("EEEE d"), sky?.let { "${it.temp}°" }).joinToString(", ")

    /** Todos los tamaños de una vez: el launcher elige el que cabe, también mientras lo estiras. */
    fun build(): RemoteViews {
        val shown = BriefNav.place(c.cards.size, c.cards.map { it.title to it.task }.hashCode())
        return RemoteViews(
            // Cada altura con su tamaño justo: si no, el launcher recorta los bordes redondeados.
            listOf(40, 56, 68, 76, 84, 92).associate { h -> SizeF(110f, h.toFloat()) to bar(shown, h) } +
                listOf(164, 212, 260, 308, 356, 404).associate { h -> SizeF(180f, h.toFloat()) to list(((h - style.head) / 48).coerceIn(1, 8)) },
        )
    }

    /** Una fila de [height] dp de alto. */
    private fun bar(shown: Int, height: Int) = RemoteViews(pkg, style.layout).apply {
        val h = minOf(height - 3, if (style == WidgetStyle.PILL) 92 else 84).toFloat()
        setViewLayoutHeight(R.id.w_bar, h, TypedValue.COMPLEX_UNIT_DIP)
        val b = minOf(if (style == WidgetStyle.PILL) 58f else 50f, h - 20f)
        setViewLayoutWidth(R.id.w_button, b, TypedValue.COMPLEX_UNIT_DIP); setViewLayoutHeight(R.id.w_button, b, TypedValue.COMPLEX_UNIT_DIP)
        button(this)
        if (style == WidgetStyle.AN) {
            setImageViewResource(R.id.w_an, anFace(c, LocalTime.now().hour))
            setViewLayoutWidth(R.id.w_an, h, TypedValue.COMPLEX_UNIT_DIP); setViewLayoutHeight(R.id.w_an, h, TypedValue.COMPLEX_UNIT_DIP)
            setOnClickPendingIntent(R.id.w_an, tap(Tap.Today))
        }
        if (style == WidgetStyle.LEAF) { removeAllViews(R.id.w_badge); addView(R.id.w_badge, leaf(h)) }
        removeAllViews(R.id.w_slot)
        if (c.cards.size > 1 && !c.solo) {
            val f = RemoteViews(pkg, R.layout.widget_flipper)
            f.removeAllViews(R.id.w_flipper)
            // La que toca va la primera (en vez de saltar a ella): así un refresco no hace parpadear el texto.
            for (k in c.cards.indices) {
                val i = (shown + k) % c.cards.size
                f.addView(R.id.w_flipper, page(c.cards[i], height, next = (i + 1) % c.cards.size))
            }
            addView(R.id.w_slot, f)
        } else addView(R.id.w_slot, page(c.cards.first(), height, next = null))
    }

    /** La hojita de calendario: día, número y temperatura. */
    private fun leaf(height: Float = 82f) = RemoteViews(pkg, R.layout.widget_day).apply {
        setViewLayoutHeight(R.id.w_leaf, height, TypedValue.COMPLEX_UNIT_DIP)
        setTextViewText(R.id.w_week, date("EEEE")); setTextViewText(R.id.w_day, "${today.dayOfMonth}")
        sky?.let {
            setImageViewResource(R.id.w_wx, wxIcon(it.code, it.isDay)); setTextViewText(R.id.w_temp, "${it.temp}°")
            setViewVisibility(R.id.w_wx_row, View.VISIBLE)
        }
        setOnClickPendingIntent(R.id.w_leaf, tap(Tap.Today))
    }

    private fun page(card: Card, height: Int, next: Int?) = RemoteViews(pkg, style.page).apply {
        fill(this, card)
        setTextViewText(R.id.p_title, card.title)
        // En grande: la letra se ajusta al ancho que hay; si es largo, en dos líneas antes que cortarlo.
        val one = room / (card.title.length.coerceAtLeast(1) * 0.48f)
        val two = one < 17f && height >= 74
        setInt(R.id.p_title, "setMaxLines", if (two) 2 else 1)
        setTextViewTextSize(R.id.p_title, TypedValue.COMPLEX_UNIT_SP, if (two) 17f else one.coerceIn(15f, 24f))
        // Debajo, la hora y el estado; cuántas más hay, solo si cabe.
        val state = listOfNotNull(card.time.takeUnless { card.sub.orEmpty().startsWith("Ahora") }, card.sub).joinToString(" · ")
        val all = if (card.more > 0) "$state y ${card.more} más" else state
        setTextViewText(R.id.p_sub, if (all.length * 6 <= room) all else state)
        if (style == WidgetStyle.PILL) minOf(58f, height - 20f).let { setViewLayoutWidth(R.id.p_icon, it, TypedValue.COMPLEX_UNIT_DIP); setViewLayoutHeight(R.id.p_icon, it, TypedValue.COMPLEX_UNIT_DIP) }
        if (height < 64) setViewVisibility(R.id.p_sub, View.GONE)
        else if (style != WidgetStyle.LEAF && height >= 74 && !two) {
            // La hoja ya enseña el día; en los otros dos va encima, en pequeño.
            setTextViewText(R.id.p_date, headline)
            setColor(R.id.p_date, "setTextColor", style.sub)
            setViewVisibility(R.id.p_date, View.VISIBLE)
        }
        setColorStateList(R.id.p_next, "setImageTintList", style.text)
        if (next == null) setViewVisibility(R.id.p_next, View.GONE) else setOnClickPendingIntent(R.id.p_next, act(WidgetActionReceiver.GO, "$next"))
    }

    private fun list(rows: Int) = RemoteViews(pkg, R.layout.widget_list).apply {
        setInt(R.id.w_root, "setBackgroundResource", style.listBg)
        // La hoja ya dice el día: al lado, el mes.
        setTextViewText(R.id.w_date, if (style == WidgetStyle.LEAF) date("LLLL") else headline)
        setColor(R.id.w_date, "setTextColor", style.text)
        setOnClickPendingIntent(R.id.w_date, tap(Tap.Today))
        removeAllViews(R.id.w_badge)
        when (style) {
            WidgetStyle.AN -> addView(R.id.w_badge, RemoteViews(pkg, R.layout.widget_face).apply { setImageViewResource(R.id.w_an, anFace(c, LocalTime.now().hour)) })
            WidgetStyle.LEAF -> addView(R.id.w_badge, leaf())
            WidgetStyle.PILL -> Unit
        }
        setInt(R.id.w_button, "setBackgroundResource", style.button)
        setColorStateList(R.id.w_button, "setImageTintList", style.onButton)
        button(this)
        removeAllViews(R.id.w_slot)
        c.cards.take(rows).forEachIndexed { i, card ->
            addView(R.id.w_slot, RemoteViews(pkg, R.layout.widget_row).apply {
                fill(this, card)
                if (i == 0) setTextViewTextSize(R.id.p_title, TypedValue.COMPLEX_UNIT_SP, if (card.title.length <= 24) 20f else 17f)
            })
        }
    }

    private fun fill(v: RemoteViews, card: Card) {
        v.setImageViewResource(R.id.p_icon, card.icon)
        v.setColorStateList(R.id.p_icon, "setImageTintList", style.text)
        v.setTextViewText(R.id.p_title, listOfNotNull(card.time, card.title).joinToString("   "))
        v.setColor(R.id.p_title, "setTextColor", style.text)
        v.setTextViewText(R.id.p_sub, card.sub.orEmpty())
        v.setColor(R.id.p_sub, "setTextColor", style.sub)
        v.setViewVisibility(R.id.p_sub, if (card.sub.isNullOrEmpty()) View.GONE else View.VISIBLE)
        val tap = tap(card.tap)
        v.setOnClickPendingIntent(R.id.p_body, tap)
        // En una tarea, el círculo la marca como hecha (cada tarjeta lleva la suya: nunca se marca otra).
        v.setOnClickPendingIntent(R.id.p_icon, card.task?.let { act(WidgetActionReceiver.DONE, it) } ?: tap)
        v.setContentDescription(R.id.p_icon, if (card.task != null) "Marcar como hecha: ${card.title}" else null)
    }

    private fun button(v: RemoteViews) {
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

    private fun home() = open(Intent(ctx, MainActivity::class.java).putExtra(MainActivity.EXTRA_TAB, MainActivity.TAB_TODAY))

    private fun tap(t: Tap): PendingIntent = when (t) {
        Tap.Today -> home()
        is Tap.Event -> open(CalendarRepo.openIntent(t.id))
        is Tap.App -> t.pkg?.let { ctx.packageManager.getLaunchIntentForPackage(it) }?.let(::open) ?: home()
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
