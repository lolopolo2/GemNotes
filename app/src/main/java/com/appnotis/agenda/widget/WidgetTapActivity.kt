package com.appnotis.agenda.widget

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import com.appnotis.agenda.MainActivity
import com.appnotis.agenda.calendar.CalendarRepo

/**
 * Los toques en las tarjetas deslizables. Android solo deja un destino para todas, así que pasan por aquí
 * (no se ve nada) y de aquí van a donde toque. No está expuesta a otras apps.
 */
class WidgetTapActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val arg = intent.data?.lastPathSegment.orEmpty()
        when (val a = intent.action) {
            null -> Unit
            in WidgetActionReceiver.ALL -> sendBroadcast(WidgetTaps.action(this, a, arg))
            else -> runCatching { startActivity(WidgetTaps.screen(this, a, arg)) }
        }
        finish()
    }
}

/** A dónde lleva cada toque del widget: una acción (sin abrir nada) o una pantalla. */
object WidgetTaps {
    private const val TODAY = "com.appnotis.agenda.w.TODAY"
    private const val EVENT = "com.appnotis.agenda.w.EVENT"
    private const val APP = "com.appnotis.agenda.w.APP"
    private const val PHONE = "com.appnotis.agenda.w.PHONE"
    private const val SAVER = "com.appnotis.agenda.w.SAVER"

    fun of(t: Tap): Pair<String, String> = when (t) {
        Tap.Today -> TODAY to ""
        is Tap.Event -> EVENT to "${t.id}"
        is Tap.App -> APP to t.pkg.orEmpty()
        Tap.Phone -> PHONE to ""
        Tap.Saver -> SAVER to ""
        Tap.Torch -> WidgetActionReceiver.TORCH to ""
        Tap.Copy -> WidgetActionReceiver.COPY to ""
        is Tap.Undo -> WidgetActionReceiver.UNDO to t.id
    }

    private fun uri(arg: String): Uri = Uri.Builder().scheme("ango").authority("w").appendPath(arg).build()

    /** Lo que lleva cada tarjeta de la pila. */
    fun fillIn(action: String, arg: String): Intent = Intent(action).setData(uri(arg))

    fun action(ctx: Context, action: String, arg: String): Intent = Intent(ctx, WidgetActionReceiver::class.java).setAction(action).setData(uri(arg))

    fun screen(ctx: Context, action: String, arg: String): Intent = when (action) {
        EVENT -> arg.toLongOrNull()?.let(CalendarRepo::openIntent)
        APP -> ctx.packageManager.getLaunchIntentForPackage(arg)
        PHONE -> Intent(Intent.ACTION_DIAL)
        SAVER -> Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS)
        else -> null
    }.let { it ?: Intent(ctx, MainActivity::class.java).putExtra(MainActivity.EXTRA_TAB, MainActivity.TAB_TODAY) }
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
}
