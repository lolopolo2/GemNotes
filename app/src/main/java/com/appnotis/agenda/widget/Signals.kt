package com.appnotis.agenda.widget

import android.content.Context
import com.appnotis.agenda.AppNotisApp
import kotlinx.coroutines.launch

/**
 * Lo que el widget sabe además de tus tareas, sin guardarlo en la agenda:
 *  - El último código de verificación que ha llegado. Solo vive en memoria y caduca solo.
 *  - Si acabas de despertar (primer desbloqueo tras [SLEEP_MS] sin usar el móvil).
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

    private const val PREFS = "widget_signals"
    private const val SLEEP_MS = 6 * 3_600_000L
    private const val MORNING_MS = 2 * 3_600_000L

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

    // ---- Al despertar ----

    /** Ventana "al despertar": desde cuándo dormías y hasta cuándo se enseña. */
    data class Morning(val since: Long, val until: Long)

    fun morning(ctx: Context, now: Long = System.currentTimeMillis()): Morning? {
        val p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val until = p.getLong("morningUntil", 0)
        if (until <= now) return null
        return Morning(p.getLong("morningSince", now), until)
    }

    fun onScreenOff(ctx: Context) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putLong("lastOff", System.currentTimeMillis()).apply()
    }

    fun onUserPresent(ctx: Context) {
        val p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        val off = p.getLong("lastOff", 0)
        p.edit().putLong("lastOff", 0).apply()
        if (off > 0 && now - off >= SLEEP_MS) startMorning(ctx, off)
    }

    fun startMorning(ctx: Context, since: Long) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putLong("morningSince", since)
            .putLong("morningUntil", System.currentTimeMillis() + MORNING_MS)
            .apply()
        refresh(ctx)
    }

    fun dismissMorning(ctx: Context) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putLong("morningUntil", 0).apply()
        refresh(ctx)
    }

    /** Próximo momento en que algo de aquí caduca solo (para que el widget cambie a su hora). */
    fun nextExpiry(ctx: Context, now: Long = System.currentTimeMillis()): Long? =
        listOfNotNull(code(now)?.expiresAt, morning(ctx, now)?.until).minOrNull()

    private fun refresh(ctx: Context) {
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
