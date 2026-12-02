package com.appnotis.agenda.listen

import android.app.Notification
import android.content.pm.PackageManager
import android.os.Parcelable
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import com.appnotis.agenda.AppNotisApp
import com.appnotis.agenda.ai.Analyzer
import kotlinx.coroutines.launch

/**
 * Lee (en local) las notificaciones de tus apps de mensajería y busca planes.
 * Además mantiene vivo el observador de capturas de pantalla.
 */
class NotisListenerService : NotificationListenerService() {

    private var screenshots: ScreenshotWatcher? = null

    override fun onListenerConnected() {
        super.onListenerConnected()
        Log.i(TAG, "Listener conectado")
        screenshots = ScreenshotWatcher(applicationContext).also { it.start() }
    }

    override fun onListenerDisconnected() {
        screenshots?.stop()
        screenshots = null
        super.onListenerDisconnected()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        val settings = AppNotisApp.store.current.settings
        if (!settings.listenEnabled) return
        if (sbn.packageName == packageName) return
        // En builds de depuración aceptamos también "adb shell cmd notification post" para probar.
        val debugShell = sbn.packageName == "com.android.shell" &&
            (applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0
        if (sbn.packageName !in settings.watchedApps && !debugShell) return
        val n = sbn.notification
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
        if (n.flags and Notification.FLAG_ONGOING_EVENT != 0) return

        val (sender, text) = extract(n) ?: return
        if (text.isBlank()) return
        val appLabel = label(sbn.packageName)
        val key = Analyzer.seenKey(text)

        AppNotisApp.scope.launch {
            if (!AppNotisApp.store.markSeen(key)) return@launch
            runCatching { Analyzer.analyzeMessage(applicationContext, appLabel, sender, text) }
                .onFailure { Log.w(TAG, "Fallo analizando", it) }
        }
    }

    /** Devuelve (remitente, texto del último mensaje). */
    private fun extract(n: Notification): Pair<String?, String>? {
        val e = n.extras ?: return null
        val msgs = e.getParcelableArray(Notification.EXTRA_MESSAGES, Parcelable::class.java)
        if (!msgs.isNullOrEmpty()) {
            val list = Notification.MessagingStyle.Message.getMessagesFromBundleArray(msgs)
            val last = list.lastOrNull()
            if (last != null) {
                val conv = e.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE)?.toString()
                val who = last.senderPerson?.name?.toString()
                val sender = listOfNotNull(who, conv?.takeIf { it != who }).joinToString(" · ").ifBlank { null }
                return sender to (last.text?.toString() ?: "")
            }
        }
        val title = e.getCharSequence(Notification.EXTRA_TITLE)?.toString()
        val text = (e.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: e.getCharSequence(Notification.EXTRA_TEXT))?.toString()
            ?: return null
        return title to text
    }

    private fun label(pkg: String): String? = runCatching {
        packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, PackageManager.ApplicationInfoFlags.of(0))).toString()
    }.getOrNull()

    companion object {
        private const val TAG = "NotisListener"
    }
}
