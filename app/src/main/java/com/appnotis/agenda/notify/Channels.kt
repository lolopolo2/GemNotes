package com.appnotis.agenda.notify

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.media.AudioAttributes
import android.media.RingtoneManager

object Channels {
    const val REMINDERS = "reminders_v1"
    const val NUDGE = "nudge_v1"
    const val ALARMS = "alarms_v1"
    const val ALARMS_LOUD = "alarms_loud_v1"

    fun create(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        val asAlarm = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()

        // Recordatorios: suenan por el canal de ALARMA para que no se pierdan
        // aunque el volumen de notificaciones esté bajo.
        val reminders = NotificationChannel(REMINDERS, "Recordatorios", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "Avisos a la hora de tus tareas"
            setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION), asAlarm)
            enableVibration(true)
            vibrationPattern = longArrayOf(0, 350, 200, 350, 200, 600)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }

        val nudge = NotificationChannel(NUDGE, "Cosas sin hacer", NotificationManager.IMPORTANCE_DEFAULT).apply {
            description = "Si llevas un rato sin mirar Ango y te queda algo pendiente. Vibra, sin sonido"
            setSound(null, null)
            enableVibration(true)
            vibrationPattern = longArrayOf(0, 180, 120, 180)
        }

        // Alarmas a pantalla completa: el sonido lo pone la propia pantalla de alarma (en bucle).
        val alarms = NotificationChannel(ALARMS, "Alarmas", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "Tareas en formato alarma: ocupan toda la pantalla hasta que las atiendas"
            setSound(null, null)
            enableVibration(false)
            setBypassDnd(true)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }

        // Con el móvil en uso Android no abre la pantalla completa, solo un aviso arriba: ahí suena el aviso.
        val loud = NotificationChannel(ALARMS_LOUD, "Alarmas con el móvil en uso", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "La misma alarma cuando estás usando el móvil: sale arriba y suena hasta que la atiendas"
            setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM) ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION), asAlarm)
            enableVibration(true)
            vibrationPattern = longArrayOf(0, 600, 400, 600, 1200)
            setBypassDnd(true)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }

        nm.createNotificationChannels(listOf(reminders, nudge, alarms, loud))
        // Canales de funciones que ya no existen (planes detectados y barra en vivo).
        listOf("suggestions_v1", "live_v1").forEach { nm.deleteNotificationChannel(it) }
    }
}
