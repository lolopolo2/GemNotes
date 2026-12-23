package com.appnotis.agenda.listen

import android.app.Notification
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.appnotis.agenda.AppNotisApp
import com.appnotis.agenda.data.Settings
import com.appnotis.agenda.widget.AlertDetector
import com.appnotis.agenda.widget.OtpDetector
import com.appnotis.agenda.widget.ParcelDetector
import com.appnotis.agenda.widget.Signals

/**
 * Alimenta el widget con lo que solo llega por notificación: códigos de verificación (correo y banco),
 * movimientos del banco, llamadas perdidas y paquetes de tiendas y reparto. De cualquier otra app (WhatsApp, Instagram…) no se mira ni
 * el texto. Todo en memoria: nada se guarda ni sale del móvil.
 */
class NotisListenerService : NotificationListenerService() {

    private val seen = java.util.concurrent.CopyOnWriteArrayList<String>()

    private enum class Source { MAIL, SMS, BANK, PHONE, SHOP }

    private fun source(pkg: String, s: Settings): Source? = when {
        AlertDetector.isBank(pkg) -> Source.BANK
        AlertDetector.isDialer(pkg) -> Source.PHONE
        pkg in MAIL_APPS -> Source.MAIL
        ParcelDetector.isShop(pkg) -> Source.SHOP.takeIf { s.parcels }
        pkg in SMS_APPS -> Source.SMS.takeIf { s.smsCodes }
        // En depuración, "adb shell cmd notification post" cuenta como un banco, para probar.
        pkg == "com.android.shell" && applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0 -> Source.BANK
        else -> null
    }

    /** Al conectarse (o al actualizar la app) recupera lo que aún está en la barra: llamadas, banco y paquetes. */
    override fun onListenerConnected() {
        runCatching { activeNotifications }.getOrNull()?.forEach { read(it, codes = false) }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) = read(sbn, codes = true)

    private fun read(sbn: StatusBarNotification, codes: Boolean) {
        val s = AppNotisApp.store.current.settings
        val from = source(sbn.packageName, s) ?: return
        if (from == Source.SHOP) {
            ParcelDetector.find(sbn.packageName, label(sbn.packageName) ?: "tu pedido", sbn.notification, sbn.postTime)
                ?.takeIf { it.expiresAt > System.currentTimeMillis() }?.let { Signals.addAlert(applicationContext, it.copy(key = sbn.key)) }
            return
        }
        if (codes && from != Source.PHONE && s.codesInWidget && findCode(sbn, from)) return
        if (s.alertsInWidget && (from == Source.BANK || from == Source.PHONE)) {
            AlertDetector.find(sbn.packageName, label(sbn.packageName), sbn.notification, sbn.postTime)
                ?.takeIf { it.expiresAt > System.currentTimeMillis() }?.let { Signals.addAlert(applicationContext, it.copy(key = sbn.key)) }
        }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        Signals.removeAlertKey(applicationContext, sbn.key)
    }

    /** Un código de verificación: solo en memoria para el widget, y caduca solo. */
    private fun findCode(sbn: StatusBarNotification, from: Source): Boolean {
        val e = sbn.notification.extras ?: return false
        // El correo entero viene en el texto largo. En correos y SMS el título es quien lo manda: nunca es el código.
        val body = listOfNotNull(e.getCharSequence(Notification.EXTRA_BIG_TEXT), e.getCharSequence(Notification.EXTRA_TEXT)).maxByOrNull { it.length }
        val title = e.getCharSequence(Notification.EXTRA_TITLE).takeIf { from == Source.BANK }
        val f = OtpDetector.find(listOfNotNull(title, body).joinToString("\n")) ?: return false
        // Gmail repite avisos antiguos cuando cambia algo: un código ya enseñado no vuelve ni pisa al nuevo.
        val id = "${sbn.key}|${f.code}"
        if (id in seen) return true
        seen += id
        while (seen.size > 20) seen.removeAt(0)
        val now = System.currentTimeMillis()
        Signals.setCode(applicationContext, Signals.Code(f.code, f.purpose, label(sbn.packageName) ?: "Notificación", now, now + f.validMs))
        return true
    }

    private fun label(pkg: String): String? = runCatching {
        packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, PackageManager.ApplicationInfoFlags.of(0))).toString()
    }.getOrNull()

    companion object {
        private val MAIL_APPS = setOf("com.google.android.gm", "com.microsoft.office.outlook", "com.yahoo.mobile.client.android.mail", "ch.protonmail.android")
        private val SMS_APPS = setOf("com.google.android.apps.messaging", "com.samsung.android.messaging")
    }
}
