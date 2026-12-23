package com.appnotis.agenda.widget

import android.content.Context
import com.appnotis.agenda.AppNotisApp
import kotlinx.coroutines.launch

/**
 * Lo que el widget sabe además de tus tareas, sin guardarlo en la agenda:
 *  - El último código de verificación que ha llegado. Solo vive en memoria y caduca solo.
 */
object Signals {
    /** Código de verificación (en memoria; nunca se escribe en disco). */
    data class Code(
        val code: String,
        /** "Para iniciar sesión", "De verificación"… */
        val purpose: String,
        /** App de la que llegó ("Gmail", "Mensajes"…). */
        val app: String,
        val receivedAt: Long,
        val expiresAt: Long,
    )


    /** Copiado hace un momento: el widget lo dice. */
    @Volatile var copied = false

    /** Lo que acabas de marcar como hecho desde el widget, por si fue sin querer. */
    data class Done(val id: String, val title: String, val until: Long)

    @Volatile private var done: Done? = null
    fun done(now: Long = System.currentTimeMillis()) = done?.takeIf { it.until > now }

    /** Ofrece «Deshacer» unos segundos. */
    fun offerUndo(ctx: Context, id: String, title: String) {
        done = Done(id, title, System.currentTimeMillis() + 8_000)
        refresh(ctx)
        AppNotisApp.scope.launch { kotlinx.coroutines.delay(8_200); refresh(ctx) }
    }

    fun clearUndo() { done = null }

    @Volatile private var code: Code? = null


    fun code(now: Long = System.currentTimeMillis()): Code? = code?.takeIf { it.expiresAt > now }

    fun setCode(ctx: Context, c: Code) {
        code = c; copied = false
        refresh(ctx)
    }

    fun clearCode(ctx: Context) {
        if (code == null) return
        code = null
        refresh(ctx)
    }

    // ---- Avisos importantes ----

    /** Aviso importante (en memoria; nunca se escribe en disco). */
    data class Alert(
        val kind: Kind,
        /** "Llamada perdida", "BBVA"… */
        val label: String,
        /** Lo que se lee en grande: quién llamó o el movimiento. */
        val title: String,
        val detail: String?,
        val app: String?,
        val pkg: String?,
        val at: Long,
        val expiresAt: Long,
        /** Clave de la notificación: si la quitas de la barra, se quita también del widget. */
        val key: String? = null,
    ) {
        enum class Kind { TORCH, CALL, BANK, BATTERY, PARCEL }
    }

    private val alerts = java.util.concurrent.CopyOnWriteArrayList<Alert>()

    fun alerts(now: Long = System.currentTimeMillis()): List<Alert> = alerts.filter { it.expiresAt > now }.sortedByDescending { it.at }

    fun addAlert(ctx: Context, a: Alert) {
        alerts.removeAll { (a.key != null && it.key == a.key) || (a.kind == Alert.Kind.PARCEL && it.kind == a.kind && it.pkg == a.pkg) || it.expiresAt <= a.at }
        alerts += a
        while (alerts.size > 8) alerts.removeAt(0)
        refresh(ctx)
    }

    /** La notificación ya no está (la abriste o la quitaste): fuera también del widget. */
    fun removeAlertKey(ctx: Context, key: String) {
        // Un paquete sigue de camino aunque quites su aviso.
        if (alerts.removeAll { it.key == key && it.kind != Alert.Kind.PARCEL }) refresh(ctx)
    }

    /** "Ya está": quita el aviso que se ve (o todos si no se sabe cuál). */
    fun dismissAlert(ctx: Context, at: Long? = null) {
        val gone = if (at == null) alerts.toList() else alerts.filter { it.at == at }
        if (gone.isEmpty()) return
        alerts.removeAll(gone.toSet())
        refresh(ctx)
    }

    /** Próximo momento en que algo de aquí caduca solo (para que el widget cambie a su hora). */
    fun nextExpiry(now: Long = System.currentTimeMillis()): Long? =
        listOfNotNull(code(now)?.expiresAt, alerts(now).minOfOrNull { it.expiresAt }).minOrNull()

    fun refresh(ctx: Context) {
        val app = ctx.applicationContext
        AppNotisApp.scope.launch { WidgetUpdater.refresh(app) }
    }
}
