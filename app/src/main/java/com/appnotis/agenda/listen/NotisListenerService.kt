package com.appnotis.agenda.listen

import android.app.Notification
import android.content.pm.PackageManager
import android.os.Parcelable
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import com.appnotis.agenda.AppNotisApp
import com.appnotis.agenda.ai.Analyzer
import com.appnotis.agenda.widget.AlertDetector
import com.appnotis.agenda.widget.OtpDetector
import com.appnotis.agenda.widget.Signals
import kotlinx.coroutines.launch

/**
 * Lee (en local) las notificaciones de tus apps de mensajería y busca planes.
 * Además mantiene vivo el observador de capturas de pantalla.
 */
class NotisListenerService : NotificationListenerService() {

    private var screenshots: ScreenshotWatcher? = null

    /** Pantalla apagada / desbloqueo: para saber cuándo acabas de despertar (widget). */
    private val screen = object : android.content.BroadcastReceiver() {
        override fun onReceive(c: android.content.Context, i: android.content.Intent) {
            when (i.action) {
                android.content.Intent.ACTION_SCREEN_OFF -> Signals.onScreenOff(applicationContext)
                android.content.Intent.ACTION_USER_PRESENT -> Signals.onUserPresent(applicationContext)
                // Sin bloqueo de pantalla no llega USER_PRESENT: encender ya es estar delante.
                android.content.Intent.ACTION_SCREEN_ON ->
                    if (getSystemService(android.app.KeyguardManager::class.java)?.isKeyguardLocked == false) Signals.onUserPresent(applicationContext)
            }
        }
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        Log.i(TAG, "Listener conectado")
        instance = this
        screenshots = ScreenshotWatcher(applicationContext).also { it.start() }
        // Exportado a propósito: USER_PRESENT lo envía SystemUI (otra app), y con NOT_EXPORTED no llegaba
        // nunca. Son acciones protegidas: solo el sistema puede enviarlas, así que nadie más puede fingirlas.
        runCatching {
            registerReceiver(screen, android.content.IntentFilter().apply {
                addAction(android.content.Intent.ACTION_SCREEN_OFF)
                addAction(android.content.Intent.ACTION_USER_PRESENT)
                addAction(android.content.Intent.ACTION_SCREEN_ON)
            }, RECEIVER_EXPORTED)
        }
        // Por si el desbloqueo pasó mientras no escuchábamos.
        Signals.checkPresent(applicationContext)
    }

    override fun onListenerDisconnected() {
        instance = null
        screenshots?.stop()
        runCatching { unregisterReceiver(screen) }
        screenshots = null
        super.onListenerDisconnected()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        val settings = AppNotisApp.store.current.settings
        if (!settings.listenEnabled) return
        if (sbn.packageName == packageName) return
        // Un mensaje con un código de verificación no es un plan: se enseña en el widget y ya.
        if (settings.codesInWidget && findCode(sbn)) return
        // Llamadas perdidas y avisos del banco: al widget (solo en memoria; se quitan al quitar la notificación).
        if (settings.alertsInWidget) AlertDetector.find(sbn.packageName, label(sbn.packageName), sbn.notification, sbn.postTime)
            ?.let { Signals.addAlert(applicationContext, it.copy(key = sbn.key)) }
        // Si en realidad ya estás usando el móvil (se perdió el aviso de desbloqueo), empieza la mañana ahora.
        Signals.checkPresent(applicationContext)
        // Con la pantalla apagada, todo aviso va al buzón nocturno para el resumen al despertar.
        if (settings.nightDigest && Signals.asleepSince(applicationContext) != null) collectNight(sbn)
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

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        Signals.removeAlertKey(applicationContext, sbn.key)
    }

    /**
     * Códigos de verificación de cualquier app (Gmail, Mensajes, el banco…). Se quedan solo en
     * memoria para el widget y caducan solos: no se guardan ni se mandan a ningún sitio.
     */
    private fun findCode(sbn: StatusBarNotification): Boolean {
        val e = sbn.notification.extras ?: return false
        val text = listOfNotNull(
            e.getCharSequence(Notification.EXTRA_TITLE),
            e.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: e.getCharSequence(Notification.EXTRA_TEXT),
        ).joinToString(" · ")
        val f = OtpDetector.find(text) ?: return false
        val now = System.currentTimeMillis()
        Signals.setCode(applicationContext, Signals.Code(f.code, f.purpose, label(sbn.packageName) ?: "Notificación", now, now + f.validMs))
        return true
    }

    /**
     * Guarda una notificación en el buzón nocturno (ficheros privados de la app, caduca sola).
     * Se saltan las que no son avisos de verdad: música, descargas, navegación, sistema…
     */
    private fun collectNight(sbn: StatusBarNotification) {
        val n = sbn.notification
        if (n.flags and (Notification.FLAG_GROUP_SUMMARY or Notification.FLAG_ONGOING_EVENT or Notification.FLAG_FOREGROUND_SERVICE) != 0) return
        if (n.category in SKIP_CATEGORIES) return
        if (sbn.packageName == "android" || sbn.packageName == "com.android.systemui") return
        val (sender, text) = extract(n) ?: return
        if (text.isBlank()) return
        val isMessage = n.category == Notification.CATEGORY_MESSAGE || n.extras?.containsKey(Notification.EXTRA_MESSAGES) == true
        val note = com.appnotis.agenda.digest.NightNote(
            app = label(sbn.packageName) ?: sbn.packageName.substringAfterLast('.'),
            pkg = sbn.packageName,
            title = sender?.take(80),
            text = text.take(400),
            at = sbn.postTime,
            isMessage = isMessage,
            isCall = n.category == Notification.CATEGORY_MISSED_CALL,
        )
        AppNotisApp.scope.launch { com.appnotis.agenda.digest.NightDigest.add(applicationContext, note) }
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
        /** El servicio conectado (o null): «Tu noche» lo usa para abrir el aviso original. */
        @Volatile var instance: NotisListenerService? = null
        private const val TAG = "NotisListener"
        private val SKIP_CATEGORIES = setOf(
            Notification.CATEGORY_TRANSPORT, Notification.CATEGORY_PROGRESS, Notification.CATEGORY_SERVICE,
            Notification.CATEGORY_SYSTEM, Notification.CATEGORY_STATUS, Notification.CATEGORY_NAVIGATION,
            Notification.CATEGORY_STOPWATCH, Notification.CATEGORY_LOCATION_SHARING, Notification.CATEGORY_WORKOUT,
        )
    }
}
