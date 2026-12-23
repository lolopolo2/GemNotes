package com.appnotis.agenda

import android.app.Application
import com.appnotis.agenda.data.Store
import com.appnotis.agenda.notify.Channels
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class AppNotisApp : Application() {
    override fun onCreate() {
        super.onCreate()
        instance = this
        Channels.create(this)
        // Restos del antiguo resumen nocturno (textos de avisos): ya no se usan, así que no se quedan.
        listOf("night_inbox.json", "night_inbox.json.tmp", "night_digest.json").forEach { java.io.File(filesDir, it).delete() }
        com.appnotis.agenda.notify.Nudge.schedule(this)
        com.appnotis.agenda.widget.WidgetUpdater.start(this)
        // Linterna y batería (sin permisos) y calendario (si lo activas): para los avisos del widget.
        com.appnotis.agenda.widget.Torch.start(this)
        runCatching {
            registerReceiver(object : android.content.BroadcastReceiver() {
                override fun onReceive(c: android.content.Context, i: android.content.Intent) = com.appnotis.agenda.widget.Battery.update(c.applicationContext, i)
            }, android.content.IntentFilter(android.content.Intent.ACTION_BATTERY_CHANGED))
        }
        com.appnotis.agenda.calendar.CalendarRepo.start(this)
        com.appnotis.agenda.weather.WeatherRepo.start(this)
    }

    /** Las tarjetas elásticas del widget van dibujadas: si cambian el tema o los colores del fondo, se dibujan otra vez. */
    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        if (store.current.settings.widgetElastic) scope.launch { com.appnotis.agenda.widget.WidgetUpdater.refresh(this@AppNotisApp) }
    }

    companion object {
        lateinit var instance: AppNotisApp
            private set

        val store: Store by lazy { Store(instance) }

        /** Ámbito de larga vida para trabajo en segundo plano (receivers, listener). */
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    }
}
