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


    @Volatile private var code: Code? = null

    /** Sube con cada cambio de aquí: el widget la observa para redibujarse al momento. */
    val version = kotlinx.coroutines.flow.MutableStateFlow(0)

    fun code(now: Long = System.currentTimeMillis()): Code? = code?.takeIf { it.expiresAt > now }

    fun setCode(ctx: Context, c: Code) {
        code = c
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
        enum class Kind { TORCH, CALL, BANK, BATTERY }
    }

    private val alerts = java.util.concurrent.CopyOnWriteArrayList<Alert>()

    fun alerts(now: Long = System.currentTimeMillis()): List<Alert> = alerts.filter { it.expiresAt > now }.sortedByDescending { it.at }

    fun addAlert(ctx: Context, a: Alert) {
        alerts.removeAll { (a.key != null && it.key == a.key) || it.expiresAt <= a.at }
        alerts += a
        while (alerts.size > 6) alerts.removeAt(0)
        refresh(ctx)
    }

    /** La notificación ya no está (la abriste o la quitaste): fuera también del widget. */
    fun removeAlertKey(ctx: Context, key: String) {
        if (alerts.removeAll { it.key == key }) refresh(ctx)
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

    // ---- IA trabajando ----

    /** Qué está haciendo Gemini Nano ahora mismo (null = nada). Solo en memoria. */
    @Volatile var aiWork: String? = null
        private set

    fun aiStart(what: String) {
        aiWork = what
        refresh(AppNotisApp.instance)
    }

    fun aiEnd() {
        if (aiWork == null) return
        aiWork = null
        refresh(AppNotisApp.instance)
    }

    fun refresh(ctx: Context) {
        version.value++
        val app = ctx.applicationContext
        AppNotisApp.scope.launch { WidgetUpdater.refresh(app) }
    }
}

/** Busca códigos de verificación en el texto de una notificación (solo reglas, en local). */
object OtpDetector {
    private val keyword = Regex(
        "c[oó]digo|code|verificaci[oó]n|verification|verify|otp|contrase[nñ]a|password|clave|\\bpin\\b|" +
            "inicio de sesi[oó]n|iniciar sesi[oó]n|login|log in|sign in|acceso|autenticaci[oó]n|2fa",
        RegexOption.IGNORE_CASE,
    )
    private val login = Regex("sesi[oó]n|login|log in|sign in|acceso|acceder", RegexOption.IGNORE_CASE)
    // 4–8 cifras, opcionalmente partidas en dos grupos ("482 913", "482-913"), o con letras (G-123456).
    private val number = Regex("(?<![\\d€$])(?<!\\d[.,:/])(?:[A-Z]-)?(\\d{3,4}[ -]\\d{3,4}|\\d{4,8})(?!\\d|[.,:/]\\d|\\s?(?:%|€|\\$|eur\\b|h\\b|min\\b|minutos\\b))", RegexOption.IGNORE_CASE)
    private val minutes = Regex("(\\d{1,2})\\s*(?:min|minutos|minutes)", RegexOption.IGNORE_CASE)

    data class Found(val code: String, val purpose: String, val validMs: Long)

    fun find(text: String): Found? {
        if (!keyword.containsMatchIn(text)) return null
        val m = number.find(text) ?: return null
        val raw = m.groupValues[1].replace("-", " ")
        val digits = raw.filter { it.isDigit() }
        if (digits.length !in 4..8) return null
        // Un año suelto ("2026") no es un código.
        if (digits.length == 4 && digits.toInt() in 1990..2099 && !raw.contains(' ')) return null
        val pretty = if (raw.contains(' ')) raw else if (digits.length == 6) "${digits.take(3)} ${digits.drop(3)}" else digits
        val purpose = if (login.containsMatchIn(text)) "Para iniciar sesión" else "Código de verificación"
        val mins = minutes.find(text)?.groupValues?.get(1)?.toIntOrNull()?.coerceIn(1, 30) ?: 5
        return Found(pretty, purpose, mins * 60_000L)
    }
}
