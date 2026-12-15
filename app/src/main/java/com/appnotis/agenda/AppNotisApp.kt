package com.appnotis.agenda

import android.app.Application
import com.appnotis.agenda.data.Store
import com.appnotis.agenda.notify.Channels
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

class AppNotisApp : Application() {
    override fun onCreate() {
        super.onCreate()
        instance = this
        Channels.create(this)
        com.appnotis.agenda.notify.LiveScheduler.ensure(this)
        com.appnotis.agenda.widget.WidgetUpdater.start(this)
    }

    companion object {
        lateinit var instance: AppNotisApp
            private set

        val store: Store by lazy { Store(instance) }

        /** Ámbito de larga vida para trabajo en segundo plano (receivers, listener). */
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    }
}
