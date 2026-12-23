package com.appnotis.agenda.widget

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.graphics.Bitmap
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.widget.RemoteViews
import androidx.compose.remote.creation.CreationDisplayInfo
import androidx.compose.remote.creation.Rc
import androidx.compose.remote.creation.RemoteComposeWriter
import androidx.compose.remote.creation.actions.HostAction
import androidx.compose.remote.creation.modifiers.RecordingModifier
import androidx.compose.remote.creation.profile.RcPlatformProfiles
import androidx.compose.remote.creation.profile.WidgetsProfileWriterV6
import androidx.compose.remote.core.operations.Utils
import androidx.compose.remote.core.operations.utilities.easing.Easing

/**
 * Las tarjetas elásticas: siguen al dedo, se estiran y rebotan al llegar.
 * Cada tarjeta va ya dibujada; aquí solo se escribe cómo se mueve (Remote Compose) y Android lo reproduce
 * en el launcher, sin despertar a la app.
 */
@SuppressLint("RestrictedApi")
object ElasticStack {
    /** Una tarjeta dibujada, qué dice y a dónde llevan su icono y su texto. */
    class Item(val image: Bitmap, val label: String, val icon: PendingIntent, val body: PendingIntent)

    /** Algo que se puede tocar y no se mueve: el botón, An, la hoja. */
    class Zone(val at: Rect, val go: PendingIntent)

    /** El resto del widget, ya dibujado, y dónde van las tarjetas: su hueco y la barra redondeada que las recorta. */
    class Frame(val back: Bitmap, val slot: Rect, val bar: Rect, val round: Float, val dpi: Int, val iconWidth: Int, val dotColor: Int)

    /** Los Android 16 reproducen estos dibujos a medias (cuentan cada deslizamiento como un toque): ahí, las de cristal. */
    val works get() = RemoteViews.DrawInstructions.getSupportedVersion() >= 11

    // El rebote: cuánto dura (s), cuántas veces va y viene, y cuánto.
    private const val BOUNCE_S = 0.7f
    private const val WAVES = 6.3f
    private const val SWING = 0.18f
    private const val LOOPS = 20

    // Cada tarjeta tiene dos toques, y Android los distingue por número.
    private fun iconId(i: Int) = 7_000 + i * 2
    private fun bodyId(i: Int) = 7_001 + i * 2
    private fun zoneId(i: Int) = 6_900 + i

    fun build(items: List<Item>, zones: List<Zone>, f: Frame): RemoteViews {
        val doc = RemoteViews.DrawInstructions.Builder(listOf(write(items, zones, f))).build()
        return RemoteViews(doc).apply {
            items.forEachIndexed { i, it -> setOnClickPendingIntent(iconId(i), it.icon); setOnClickPendingIntent(bodyId(i), it.body) }
            zones.forEachIndexed { i, it -> setOnClickPendingIntent(zoneId(i), it.go) }
        }
    }

    private fun write(items: List<Item>, zones: List<Zone>, f: Frame): ByteArray {
        val wide = f.back.width; val tall = f.back.height
        val w: RemoteComposeWriter = WidgetsProfileWriterV6(CreationDisplayInfo(wide, tall, f.dpi), "Recordatorios", RcPlatformProfiles.WIDGETS_V6)
        val n = items.size.toFloat()
        val dp = f.dpi / 160f
        val back = w.addBitmap(f.back)
        val images = items.map { w.addBitmap(it.image) }
        val clip = w.addPathData(Path().apply {
            val bar = Path().apply { addRoundRect(RectF(f.bar), minOf(f.round, f.bar.height() / 2f), minOf(f.round, f.bar.height() / 2f), Path.Direction.CW) }
            addRect(RectF(f.slot), Path.Direction.CW); op(bar, Path.Op.INTERSECT)
        })
        val left = f.slot.left.toFloat(); val top = f.slot.top + 5 * dp
        val pitch = f.slot.height().toFloat()
        // Este no mueve nada: declarado fuera del dibujo, le dice a Android que el widget se desplaza y el launcher le cede el gesto.
        w.addTouch(0f, 0f, 1f, Rc.Touch.STOP_INSTANTLY, 0f, 0, null, null, Rc.Touch.POSITION_Y, 0f, Rc.FloatExpression.MUL)
        w.root {
            w.startBox(RecordingModifier().fillMaxSize())
            // En la caja común, no en el dibujo: si no, las zonas de toque de encima se quedarían el gesto.
            // Por dónde va el dedo, en tarjetas; al soltar se para en una entera, y cada gesto pasa como mucho una.
            // Da la vuelta (de sobra) en los dos sentidos.
            val finger = w.addTouch(
                0f, -LOOPS * n, LOOPS * n, Rc.Touch.STOP_NOTCHES_SINGLE_EVEN, 0f, 0, floatArrayOf(2 * LOOPS * n), null,
                Rc.Touch.POSITION_Y, -1f / pitch, Rc.FloatExpression.MUL,
            )
            w.startCanvas(RecordingModifier().fillMaxSize())
            // El rebote. Al cambiar de tarjeta, «rest» va de 1 (o -1) a 0 en un tiempo fijo y de ahí sale una onda que se
            // apaga: primero se queda atrás y luego se pasa. No se usa el muelle de la librería porque, si se deja a medias
            // y se vuelve pasados unos minutos, da un número imposible y Android cambia el widget por un error.
            val notch = w.floatExpression(finger, 0.5f, Rc.FloatExpression.ADD, Rc.FloatExpression.FLOOR)
            val clock = w.floatExpression(floatArrayOf(notch), w.anim(BOUNCE_S, Easing.CUBIC_LINEAR))
            val rest = w.floatExpression(notch, clock, Rc.FloatExpression.SUB, -1f, Rc.FloatExpression.MAX, 1f, Rc.FloatExpression.MIN)
            val much = w.floatExpression(rest, Rc.FloatExpression.ABS)
            val wave = w.floatExpression(1f, much, Rc.FloatExpression.SUB, WAVES, Rc.FloatExpression.MUL, Rc.FloatExpression.SIN)
            val lag = w.floatExpression(rest, much, Rc.FloatExpression.MUL, much, Rc.FloatExpression.MUL, wave, Rc.FloatExpression.MUL, SWING, Rc.FloatExpression.MUL)
            val at = w.floatExpression(finger, lag, Rc.FloatExpression.SUB)
            // Se estira (y se afina) al tirar de ella y mientras rebota.
            val tug = w.floatExpression(finger, notch, Rc.FloatExpression.SUB, Rc.FloatExpression.ABS, 0.25f, Rc.FloatExpression.MUL)
            val pull = w.floatExpression(lag, Rc.FloatExpression.ABS, 0.8f, Rc.FloatExpression.MUL, tug, Rc.FloatExpression.ADD, 0.32f, Rc.FloatExpression.MIN)
            val long = w.floatExpression(pull, 1f, Rc.FloatExpression.ADD)
            val thin = w.floatExpression(1f, pull, 0.3f, Rc.FloatExpression.MUL, Rc.FloatExpression.SUB)
            val away = items.indices.map { i ->
                w.floatExpression(i + (LOOPS + 10) * n + n / 2, at, Rc.FloatExpression.SUB, n, Rc.FloatExpression.MOD, n / 2, Rc.FloatExpression.SUB)
            }
            w.drawBitmap(back, 0f, 0f, wide.toFloat(), tall.toFloat(), "")
            w.save()
            w.addClipPath(clip)
            items.forEachIndexed { i, item ->
                w.save()
                w.translate(0f, w.floatExpression(away[i], pitch, Rc.FloatExpression.MUL))
                w.scale(thin, long, left + item.image.width / 2f, top + item.image.height / 2f)
                w.drawBitmap(images[i], left, top, left + item.image.width, top + item.image.height, item.label)
                w.restore()
            }
            w.restore()
            dots(w, items.size, away, f, dp)
            // Cuál está delante. Se calcula en el dibujo: fuera de él, Android no evalúa las cuentas.
            val front = w.floatExpression(at, (LOOPS + 10) * n + 0.5f, Rc.FloatExpression.ADD, Rc.FloatExpression.FLOOR, n, Rc.FloatExpression.MOD)
            w.endCanvas()
            // Encima, sin verse, las zonas de toque: las fijas y las de la tarjeta que está delante.
            zones.forEachIndexed { i, z -> w.at(z.at, f.back) { w.box(RecordingModifier().fillMaxSize().onClick(HostAction(zoneId(i)))) } }
            w.startStateLayout(RecordingModifier().fillMaxSize(), Utils.idFromNan(front))
            val icon = Rect(f.slot.left, f.slot.top, f.slot.left + f.iconWidth, f.slot.bottom)
            val body = Rect(icon.right, f.slot.top, f.slot.right, f.slot.bottom)
            items.indices.forEach { i ->
                w.startBox(RecordingModifier().fillMaxSize())
                w.at(icon, f.back) { w.box(RecordingModifier().fillMaxSize().onClick(HostAction(iconId(i)))) }
                w.at(body, f.back) { w.box(RecordingModifier().fillMaxSize().onClick(HostAction(bodyId(i)))) }
                w.endBox()
            }
            w.endStateLayout()
            w.endBox()
        }
        return w.encodeToByteArray()
    }

    /** Pone algo justo en [r]. */
    private fun RemoteComposeWriter.at(r: Rect, all: Bitmap, content: () -> Unit) {
        startBox(RecordingModifier().fillMaxSize().padding(r.left, r.top, all.width - r.right, all.height - r.bottom))
        content()
        endBox()
    }

    /** Los puntitos crecen y encogen a la vez que se mueven las tarjetas. */
    private fun dots(w: RemoteComposeWriter, count: Int, away: List<Float>, f: Frame, dp: Float) {
        val dot = (if (count <= 5) 6f else if (count <= 7) 5f else 3.5f) * dp
        val gap = dot * 0.66f
        val grow = 8f * dp
        val x = f.slot.right - 8 * dp - dot + 3 * dp
        var y = f.slot.exactCenterY() - (count * dot + (count - 1) * gap + grow) / 2
        w.rcPaint.setAntiAlias(true).setColor(f.dotColor).commit()
        for (i in 0 until count) {
            val near = w.floatExpression(1f, away[i], Rc.FloatExpression.ABS, Rc.FloatExpression.SUB, 0f, Rc.FloatExpression.MAX)
            w.rcPaint.setAlpha(w.floatExpression(near, 0.65f, Rc.FloatExpression.MUL, 0.35f, Rc.FloatExpression.ADD)).commit()
            val end = w.floatExpression(y, dot, Rc.FloatExpression.ADD, near, grow, Rc.FloatExpression.MUL, Rc.FloatExpression.ADD)
            w.drawRoundRect(x, y, x + dot, end, dot / 2, dot / 2)
            y = w.floatExpression(end, gap, Rc.FloatExpression.ADD)
        }
    }
}
