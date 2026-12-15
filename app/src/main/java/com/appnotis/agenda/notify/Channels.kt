package com.appnotis.agenda.notify

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.media.AudioAttributes
import android.media.RingtoneManager

object Channels {
    const val REMINDERS = "reminders_v1"
    const val SUGGESTIONS = "suggestions_v1"
    const val LIVE = "live_v1"
    const val ALARMS = "alarms_v1"

    fun create(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)

        // Recordatorios: suenan por el canal de ALARMA para que no se pierdan
        // aunque el volumen de notificaciones esté bajo.
        val alarmSound = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        val reminders = NotificationChannel(REMINDERS, "Recordatorios", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "Avisos a la hora de tus tareas"
            setSound(
                alarmSound,
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build(),
            )
            enableVibration(true)
            vibrationPattern = longArrayOf(0, 350, 200, 350, 200, 600)
            lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
        }

        val suggestions = NotificationChannel(SUGGESTIONS, "Planes detectados", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "Propuestas de recordatorio a partir de tus mensajes y capturas"
        }

        val live = NotificationChannel(LIVE, "Lo que te queda hoy", NotificationManager.IMPORTANCE_DEFAULT).apply {
            description = "Aviso silencioso cada cierto tiempo (o Live Update) con tus tareas pendientes de hoy"
            setSound(null, null)
            enableVibration(false)
        }

        // Alarmas a pantalla completa: el sonido lo pone la propia pantalla de alarma (en bucle).
        val alarms = NotificationChannel(ALARMS, "Alarmas", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "Tareas en formato alarma: ocupan toda la pantalla hasta que las atiendas"
            setSound(null, null)
            enableVibration(false)
            setBypassDnd(true)
            lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
        }

        nm.createNotificationChannels(listOf(reminders, suggestions, live, alarms))
    }
}
