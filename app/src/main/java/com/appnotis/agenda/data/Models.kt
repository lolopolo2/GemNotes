package com.appnotis.agenda.data

import kotlinx.serialization.Serializable
import java.util.UUID

/** De dónde salió una tarea o sugerencia. */
@Serializable
enum class Origin(val label: String) {
    MANUAL("Escrito por ti"),
    NOTIFICATION("Detectado en un mensaje"),
    SCREENSHOT("Detectado en una captura"),
    SHARE("Compartido contigo"),
}

@Serializable
data class Task(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val note: String? = null,
    /** Momento del evento (epoch ms). null = sin hora concreta. */
    val dueAt: Long? = null,
    /** Minutos de antelación con los que avisar. */
    val remindBeforeMin: Int = 0,
    val location: String? = null,
    val origin: Origin = Origin.MANUAL,
    val sourceApp: String? = null,
    val sourceText: String? = null,
    val done: Boolean = false,
    val doneAt: Long? = null,
    val snoozedUntil: Long? = null,
    /** true = alarma a pantalla completa; false = notificación; null = lo que digan los ajustes. */
    val alarm: Boolean? = null,
    val createdAt: Long = System.currentTimeMillis(),
) {
    /** Instante en el que debe sonar el aviso. */
    val remindAt: Long? get() = snoozedUntil ?: dueAt?.let { it - remindBeforeMin * 60_000L }
}

@Serializable
enum class SuggestionStatus { PENDING, ACCEPTED, DISMISSED }

/** Algo que la IA cree que deberías apuntar. Tú decides si se crea. */
@Serializable
data class Suggestion(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val dueAt: Long? = null,
    val remindBeforeMin: Int = 15,
    val location: String? = null,
    val summary: String? = null,
    val origin: Origin,
    val sourceApp: String? = null,
    val sender: String? = null,
    val originalText: String,
    val imageUri: String? = null,
    /** true cuando Gemini Nano ha revisado la propuesta (no solo las reglas locales). */
    val byNano: Boolean = false,
    val status: SuggestionStatus = SuggestionStatus.PENDING,
    val createdAt: Long = System.currentTimeMillis(),
)

/** Captura de pantalla analizada (estilo "Pixel Screenshots"). */
@Serializable
data class Capture(
    val id: String = UUID.randomUUID().toString(),
    val uri: String,
    val takenAt: Long,
    val ocrText: String = "",
    val title: String? = null,
    val summary: String? = null,
    val category: String? = null,
    val byNano: Boolean = false,
    val suggestionId: String? = null,
)

@Serializable
data class Settings(
    val listenEnabled: Boolean = true,
    /** Paquetes cuyas notificaciones se analizan. Vacío = apps de mensajería por defecto. */
    val watchedApps: Set<String> = DEFAULT_WATCHED_APPS,
    /** Capturas inteligentes. Apagado por defecto: de momento no se usan. */
    val screenshotsEnabled: Boolean = false,
    /** Live Update del progreso del día. Apagado por defecto (el widget ocupa su lugar). */
    val liveEnabled: Boolean = false,
    /** Cuánto tiempo se queda visible el Live Update si no lo quitas (segundos). */
    val liveUpdateSeconds: Int = 600,
    /** Cada cuántas horas aparece solo para recordarte lo que queda (0 = nunca). */
    val liveEveryHours: Int = 2,
    val defaultRemindBeforeMin: Int = 15,
    val snoozeMinutes: Int = 10,
    /** Si quitas un aviso sin marcar «Hecho», vuelve a avisar pasados estos minutos (0 = nunca; hasta 3 veces). */
    val renotifyMin: Int = 30,
    /** Paleta de acento: "system" (Material You), "azul", "lavanda", "verde", "rosa", "ambar". */
    val themeColor: String = "system",
    /** Avisar como alarma a pantalla completa en lugar de notificación (por defecto en tareas nuevas). */
    val alarmByDefault: Boolean = false,
    /** Versión de la lista de apps (para migrar ajustes antiguos). */
    val appsVersion: Int = 1,
    /** Versión de los interruptores de funciones (para apagar una vez lo que ya no se usa). */
    val featuresVersion: Int = 0,
    /** Estilo de los widgets: "refinado" o "expressive". */
    val widgetStyle: String = "refinado",
    /** Enseñar en el widget los códigos de verificación que lleguen (solo en memoria, caducan solos). */
    val codesInWidget: Boolean = true,
    /** Guardar (en local) lo que llega con el móvil sin usar y resumirlo al despertar. */
    val nightDigest: Boolean = true,
    /** Enseñar en el widget avisos importantes: llamadas perdidas, el banco, la linterna encendida, batería muy baja. */
    val alertsInWidget: Boolean = true,
    /** Leer (solo lectura, en local) los eventos de hoy y mañana del calendario del móvil. Necesita READ_CALENDAR. */
    val calendar: Boolean = false,
    /** Guardar el historial de planes detectados (los que aceptaste o ignoraste). */
    val planHistory: Boolean = true,
) {
    companion object {
        /** Por ahora solo WhatsApp activado; el resto se puede activar en Ajustes. */
        val DEFAULT_WATCHED_APPS = setOf("com.whatsapp", "com.whatsapp.w4b")
        const val APPS_VERSION = 2
        const val FEATURES_VERSION = 2

        /** Apps de mensajería que se pueden leer (se muestran las instaladas). */
        val KNOWN_APPS = listOf(
            "com.whatsapp", "com.whatsapp.w4b", "com.instagram.android", "com.instagram.barcelona",
            "org.telegram.messenger", "org.thunderdog.challegram", "com.google.android.apps.messaging",
            "com.facebook.orca", "org.thoughtcrime.securesms", "com.google.android.gm", "com.microsoft.office.outlook",
            "com.discord", "com.Slack", "com.microsoft.teams", "com.google.android.apps.dynamite",
            "com.snapchat.android", "com.zhiliaoapp.musically", "com.twitter.android", "com.linkedin.android",
        )
    }
}

@Serializable
data class AppState(
    val tasks: List<Task> = emptyList(),
    val suggestions: List<Suggestion> = emptyList(),
    val captures: List<Capture> = emptyList(),
    val settings: Settings = Settings(),
    /** Huellas de mensajes ya analizados, para no repetir. */
    val seenKeys: List<String> = emptyList(),
)
