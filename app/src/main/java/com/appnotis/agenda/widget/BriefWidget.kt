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
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Outline
import android.graphics.Rect
import android.os.Bundle
import android.os.PersistableBundle
import android.util.Log
import android.util.SizeF
import android.util.TypedValue
import android.view.View
import android.widget.FrameLayout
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
 * en grande (el resto, deslizando arriba y abajo) y un botón para apuntar. Estirado, una lista.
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

/** Los toques del widget que no abren nada: marcar hecho, deshacer, copiar, linterna. */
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
        const val COPY = "com.appnotis.agenda.w.COPY"
        const val TORCH = "com.appnotis.agenda.w.TORCH"
        val ALL = setOf(DONE, UNDO, COPY, TORCH)
    }
}

/** Los diseños del widget, a elegir en Ajustes. Todos usan los colores del fondo de pantalla. */
enum class WidgetStyle(
    val key: String, val label: String,
    val layout: Int, val page: Int, val back: Int, val glass: Int, val listBg: Int, val icon: Int, val text: Int, val sub: Int, val button: Int, val onButton: Int,
    /** Lo que ocupa la cabecera cuando está estirado (dp). */
    val head: Int,
    /** Lo que ocupa todo lo que no es texto en una fila (dp). */
    val taken: Int,
    /** Lo que hay a los lados del hueco de las tarjetas, botón incluido (dp). */
    val sides: Int,
) {
    PILL("pildora", "Píldora", R.layout.widget_pill, R.layout.widget_page_pill, R.color.w_pill, R.drawable.w_glass_pill, R.drawable.w_pill_list, R.color.w_pill_glyph, R.color.w_pill_text, R.color.w_pill_sub, R.drawable.w_pill_btn_bg, R.color.w_pill_on, 66, 187, 84),
    AN("an", "An te lo cuenta", R.layout.widget_an, R.layout.widget_page, R.color.w_bubble, R.drawable.w_glass_bubble, R.drawable.w_bubble_bg, R.color.w_bubble_text, R.color.w_bubble_text, R.color.w_bubble_sub, R.drawable.w_bubble_btn_bg, R.color.w_bubble_on, 78, 226, 163),
    LEAF("hoja", "Hoja de calendario", R.layout.widget_leaf, R.layout.widget_page, R.color.w_side, R.drawable.w_glass_side, R.drawable.w_side_bg, R.color.w_side_text, R.color.w_side_text, R.color.w_side_sub, R.drawable.w_side_btn_bg, R.color.w_side_on, 98, 206, 142);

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

private val HEIGHTS = listOf(40, 56, 68, 76, 84, 92)
/** Desde aquí (dp) ya es una lista. */
private const val ONE_ROW = 164

/** Dibuja [WidgetContent] con vistas del sistema, en el diseño elegido. */
class WidgetRenderer(private val ctx: Context, private val c: WidgetContent, private val forecast: Forecast?, private val style: WidgetStyle, private val width: Int, private val elastic: Int? = null) {
    /** El ancho que queda para el texto (dp). */
    private val slot = (width - style.sides).coerceAtLeast(80)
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
        // La elástica va sola: Android no deja mezclarla con las normales. Si algo falla, quedan las de cristal.
        elasticHeight?.let { h -> runCatching { return elastic(h) }.onFailure { Log.w("Widget", "Sin tarjetas elásticas", it) } }
        return RemoteViews(
            // Cada altura con su tamaño justo: si no, el launcher recorta los bordes redondeados.
            HEIGHTS.associate { h -> SizeF(110f, h.toFloat()) to bar(h) } +
                listOf(164, 212, 260, 308, 356, 404).associate { h -> SizeF(180f, h.toFloat()) to list(((h - style.head) / 48).coerceIn(1, 8)) },
        )
    }

    /** Una fila de [height] dp de alto. */
    private fun bar(height: Int, empty: Boolean = false) = RemoteViews(pkg, style.layout).apply {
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
        if (empty) return@apply
        if (c.cards.size > 1 && !c.solo) {
            val items = RemoteViews.RemoteCollectionItems.Builder().setHasStableIds(true).setViewTypeCount(1)
            // StackView va al revés que una lista: deslizar hacia arriba trae la anterior. Con el orden invertido
            // tras la primera, hacia arriba sale la siguiente.
            for (i in listOf(0) + (c.cards.lastIndex downTo 1)) items.addItem(i.toLong(), glass(page(c.cards[i], height, true), i))
            // Mismas tarjetas, mismo id: un refresco reutiliza la pila y no te mueve de donde estabas. Si cambian,
            // pila nueva, que empieza por la primera (lo más próximo).
            addStableView(R.id.w_slot, RemoteViews(pkg, R.layout.widget_stack), c.cards.map { it.title to it.task }.hashCode() and Int.MAX_VALUE)
            // StackView hace la tarjeta de delante un 10 % (y 8 dp) más pequeña y deja asomar las de detrás arriba y
            // a la derecha. Agrandándola justo eso, la de delante llena el hueco y lo demás queda fuera, recortado.
            val tall = (h + 8) / 0.9f
            setViewLayoutHeight(R.id.w_stack, tall, TypedValue.COMPLEX_UNIT_DIP)
            setViewLayoutMargin(R.id.w_stack, RemoteViews.MARGIN_TOP, -(tall * 0.1f + 4), TypedValue.COMPLEX_UNIT_DIP)
            setViewLayoutMargin(R.id.w_stack, RemoteViews.MARGIN_START, -4f, TypedValue.COMPLEX_UNIT_DIP)
            setViewLayoutMargin(R.id.w_stack, RemoteViews.MARGIN_END, -((slot + 14) / 0.9f - slot - 4), TypedValue.COMPLEX_UNIT_DIP)
            setPendingIntentTemplate(R.id.w_stack, taps())
            setRemoteAdapter(R.id.w_stack, items.build())
        } else addView(R.id.w_slot, glass(page(c.cards.first(), height, false), null))
    }

    /** La altura que se ve de verdad: solo esa es elástica (las demás pesarían para nada). */
    private val elasticHeight = elastic?.takeIf { ElasticStack.works && c.cards.size > 1 && !c.solo && it < ONE_ROW }?.let { real -> (real + 3).coerceIn(40, 95) }

    /**
     * La barra elástica. Android 17 pide que un widget de Remote Compose lo sea entero, así que se dibuja aquí tal
     * cual es (fondo, botón, An, la hoja y cada tarjeta) y [ElasticStack] le pone el movimiento y los toques.
     */
    private fun elastic(height: Int): RemoteViews {
        val m = ctx.resources.displayMetrics
        fun px(dp: Float) = Math.round(dp * m.density)
        val holder = FrameLayout(ctx)
        val bar = bar(height, empty = true).apply(ctx, holder).also(holder::addView)
        val back = holder.draw(px(width.toFloat()), px((elastic ?: height).toFloat()))
        fun place(v: View) = Rect(0, 0, v.width, v.height).also { holder.offsetDescendantRectToMyCoords(v, it) }
        val slot = place(bar.findViewById(R.id.w_slot))
        val shape = bar.findViewById<View>(R.id.w_bar)
        val round = Outline().also { shape.background.getOutline(it) }.radius
        val w = slot.width() - px(18f); val h = slot.height() - px(10f)
        val cards = c.cards.map { card ->
            val frame = FrameLayout(ctx)
            frame.setBackgroundResource(style.glass)
            frame.addView(page(card, height, false).apply(ctx, frame))
            val body = WidgetTaps.of(card.tap)
            ElasticStack.Item(
                frame.draw(w, h), listOfNotNull(card.time, card.title, card.sub).joinToString(", "),
                go(card.task?.let { WidgetActionReceiver.DONE to it } ?: body), go(body),
            )
        }
        val zones = buildList {
            add(ElasticStack.Zone(place(bar.findViewById(R.id.w_button)), button().third))
            for (id in listOf(R.id.w_an, R.id.w_leaf)) bar.findViewById<View>(id)?.let { add(ElasticStack.Zone(place(it), tap(Tap.Today))) }
        }
        return ElasticStack.build(cards, zones, ElasticStack.Frame(back, slot, place(shape), round, m.densityDpi, px(if (style == WidgetStyle.PILL) 66f else 42f), ctx.getColor(style.text)))
    }

    private fun View.draw(w: Int, h: Int): Bitmap {
        measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
        layout(0, 0, w, h)
        return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { draw(Canvas(it)) }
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

    /** Lo que dice una tarjeta. [stacked]: va en la pila, donde los toques se declaran de otra forma. */
    private fun page(card: Card, height: Int, stacked: Boolean) = RemoteViews(pkg, style.page).apply {
        fill(this, card, stacked)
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
        if (style == WidgetStyle.PILL) minOf(54f, height - 27f).let { setViewLayoutWidth(R.id.p_icon, it, TypedValue.COMPLEX_UNIT_DIP); setViewLayoutHeight(R.id.p_icon, it, TypedValue.COMPLEX_UNIT_DIP) }
        if (height < 64) setViewVisibility(R.id.p_sub, View.GONE)
        else if (style != WidgetStyle.LEAF && height >= 74 && !two) {
            // La hoja ya enseña el día; en los otros dos va encima, en pequeño.
            setTextViewText(R.id.p_date, headline)
            setColor(R.id.p_date, "setTextColor", style.sub)
            setViewVisibility(R.id.p_date, View.VISIBLE)
        }
    }


    /** La tarjeta de cristal. El fondo, del color de la barra, tapa las de detrás; [at] es su sitio, o null si es la única. */
    private fun glass(page: RemoteViews, at: Int?) = RemoteViews(pkg, R.layout.widget_stack_item).apply {
        setColor(R.id.s_back, "setBackgroundColor", style.back)
        setInt(R.id.s_page, "setBackgroundResource", style.glass)
        removeAllViews(R.id.s_page); addView(R.id.s_page, page)
        if (at == null) setViewLayoutMargin(R.id.s_page, RemoteViews.MARGIN_END, 9f, TypedValue.COMPLEX_UNIT_DIP) else dots(this, at)
    }

    /** Los puntitos: en cuál estás y cuántas hay. */
    private fun dots(v: RemoteViews, at: Int) {
        v.removeAllViews(R.id.s_dots)
        // Cinco como mucho, alrededor de la que se ve.
        val from = (at - 2).coerceIn(0, (c.cards.size - 5).coerceAtLeast(0))
        for (i in from until minOf(from + 5, c.cards.size)) v.addView(R.id.s_dots, RemoteViews(pkg, if (i == at) R.layout.widget_dot_on else R.layout.widget_dot_off).apply {
            setColorStateList(R.id.w_dot, "setImageTintList", style.text)
        })
        v.setContentDescription(R.id.s_dots, "${at + 1} de ${c.cards.size}")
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

    private fun fill(v: RemoteViews, card: Card, stacked: Boolean = false) {
        v.setImageViewResource(R.id.p_icon, card.icon)
        v.setColorStateList(R.id.p_icon, "setImageTintList", style.icon)
        v.setTextViewText(R.id.p_title, listOfNotNull(card.time, card.title).joinToString("   "))
        v.setColor(R.id.p_title, "setTextColor", style.text)
        v.setTextViewText(R.id.p_sub, card.sub.orEmpty())
        v.setColor(R.id.p_sub, "setTextColor", style.sub)
        v.setViewVisibility(R.id.p_sub, if (card.sub.isNullOrEmpty()) View.GONE else View.VISIBLE)
        val body = WidgetTaps.of(card.tap)
        // En una tarea, el círculo la marca como hecha (cada tarjeta lleva la suya: nunca se marca otra).
        val icon = card.task?.let { WidgetActionReceiver.DONE to it } ?: body
        for ((id, to) in listOf(R.id.p_body to body, R.id.p_icon to icon)) {
            if (stacked) v.setOnClickFillInIntent(id, WidgetTaps.fillIn(to.first, to.second)) else v.setOnClickPendingIntent(id, go(to))
        }
        v.setContentDescription(R.id.p_icon, if (card.task != null) "Marcar como hecha: ${card.title}" else null)
    }

    /** El botón: icono, qué hace y a dónde lleva. */
    private fun button() = when (c.button) {
        WidgetButton.ADD -> Triple(R.drawable.ic_w_plus, "Apuntar un recordatorio", open(Intent(ctx, MainActivity::class.java).setAction(MainActivity.ACTION_WRITE)))
        WidgetButton.COPY -> Triple(R.drawable.ic_w_copy, "Copiar el código", act(WidgetActionReceiver.COPY, ""))
        WidgetButton.TORCH -> Triple(R.drawable.ic_w_off, "Apagar la linterna", act(WidgetActionReceiver.TORCH, ""))
    }

    private fun button(v: RemoteViews) {
        val (icon, label, go) = button()
        v.setImageViewResource(R.id.w_button, icon)
        v.setContentDescription(R.id.w_button, label)
        v.setOnClickPendingIntent(R.id.w_button, go)
    }

    private fun act(action: String, arg: String) = PendingIntent.getBroadcast(
        ctx, 0, WidgetTaps.action(ctx, action, arg), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    private fun open(i: Intent) = PendingIntent.getActivity(
        ctx, 0, i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    private fun go(to: Pair<String, String>) = if (to.first in WidgetActionReceiver.ALL) act(to.first, to.second) else open(WidgetTaps.screen(ctx, to.first, to.second))

    private fun tap(t: Tap): PendingIntent = go(WidgetTaps.of(t))

    /** El destino común de la pila; cada tarjeta le añade lo suyo, y por eso tiene que ser modificable. */
    private fun taps() = PendingIntent.getActivity(
        ctx, 1, Intent(ctx, WidgetTapActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
    )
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
