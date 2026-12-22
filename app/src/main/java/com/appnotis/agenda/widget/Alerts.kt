package com.appnotis.agenda.widget

import android.app.Notification
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.camera2.CameraManager
import android.os.BatteryManager
import android.os.Handler
import android.os.Looper
import android.util.Log

/**
 * Avisos importantes para el widget (en lugar de las menciones de WhatsApp): llamadas perdidas,
 * movimientos y alertas del banco, la linterna encendida y la batería casi agotada.
 * Todo con reglas, en local, y solo en memoria: no se guarda en disco ni sale del móvil.
 */
object AlertDetector {
    /** Apps de bancos y pagos por su nombre de paquete (BBVA, CaixaBank, Santander, Revolut, PayPal…). */
    private val bankPkg = Regex(
        "bank|banco|bbva|caixa|santander|sabadell|unicaja|kutxa|abanca|ibercaja|cajamar|cajarural|" +
            "openbank|revolut|number26|evobanco|ingdirect|paypal|walletnfc|transferwise|imagin|bizum|ruralvia|com\\.rsi\\.",
        RegexOption.IGNORE_CASE,
    )
    private val dialerPkg = setOf("com.google.android.dialer", "com.android.dialer", "com.samsung.android.dialer", "com.android.server.telecom")
    fun isBank(pkg: String) = bankPkg.containsMatchIn(pkg)
    fun isDialer(pkg: String) = pkg in dialerPkg

    private val money = Regex("\\d+(?:[.,]\\d{1,2})?\\s?(?:€|eur\\b)|€\\s?\\d", RegexOption.IGNORE_CASE)
    private val moneyWords = Regex(
        "cargo|compra|pago|pagad|pagaste|transferencia|bizum|recibid|recibiste|ingreso|movimiento|tarjeta|" +
            "retirada|reintegro|domiciliaci|recibo|devoluci|cobro|saldo|abono",
        RegexOption.IGNORE_CASE,
    )
    private val securityWords = Regex(
        "acceso|seguridad|dispositivo|bloquead|sospech|fraude|operaci[oó]n|autoriza|confirma|contrase[nñ]a",
        RegexOption.IGNORE_CASE,
    )
    private val promo = Regex("oferta|promoci|descubre|consigue|sorteo|descuento|financia|hipoteca|pr[eé]stamo|gana ", RegexOption.IGNORE_CASE)
    private val missed = Regex("llamadas? perdidas?|missed call", RegexOption.IGNORE_CASE)

    /** Clasifica una notificación; null si no es un aviso importante. */
    fun find(pkg: String, appLabel: String?, n: Notification, now: Long = System.currentTimeMillis()): Signals.Alert? {
        if (n.flags and (Notification.FLAG_GROUP_SUMMARY or Notification.FLAG_FOREGROUND_SERVICE) != 0) return null
        val e = n.extras ?: return null
        val title = e.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val text = (e.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: e.getCharSequence(Notification.EXTRA_TEXT))?.toString()?.trim().orEmpty()
        if (title.isEmpty() && text.isEmpty()) return null
        val all = "$title · $text"
        val app = appLabel ?: pkg.substringAfterLast('.')

        // Llamada perdida: por categoría, o por el texto si viene de la app de teléfono (o de otra que lo diga claro).
        val isCall = n.category == Notification.CATEGORY_MISSED_CALL ||
            (missed.containsMatchIn(all) && (pkg in dialerPkg || n.category == null || n.category == Notification.CATEGORY_CALL))
        if (isCall && n.flags and Notification.FLAG_ONGOING_EVENT == 0) {
            // "Llamada perdida" / "Mamá"  o  "Mamá" / "Llamada perdida"
            val who = if (missed.containsMatchIn(title)) text.ifEmpty { "Número desconocido" } else title
            val label = if (missed.containsMatchIn(title)) title else "Llamada perdida"
            return Signals.Alert(Signals.Alert.Kind.CALL, label, who.take(60), null, app, pkg, now, now + 3 * 3_600_000L)
        }
        if (n.flags and Notification.FLAG_ONGOING_EVENT != 0) return null

        // Banco: un movimiento con importe, o una alerta de seguridad de una app de banco.
        val fromBank = bankPkg.containsMatchIn(pkg)
        val hasMoney = money.containsMatchIn(all) && moneyWords.containsMatchIn(all)
        val isPromo = promo.containsMatchIn(all) && !Regex("cargo|transferencia|bizum|recibid", RegexOption.IGNORE_CASE).containsMatchIn(all)
        val bank = !isPromo && (hasMoney || (fromBank && (securityWords.containsMatchIn(all) || moneyWords.containsMatchIn(all))))
        if (bank) {
            // Lo que se lee en grande: la frase con el importe ("Cargo de 54,90 € en NETFLIX.COM").
            val main = when {
                money.containsMatchIn(text) -> text
                money.containsMatchIn(title) -> title
                text.isNotEmpty() -> text
                else -> title
            }
            val detail = (if (main == text) title else text).takeIf { it.isNotBlank() && it != main }
            return Signals.Alert(Signals.Alert.Kind.BANK, app, main.take(140), detail?.take(80), app, pkg, now, now + 3_600_000L)
        }
        return null
    }
}

/**
 * La linterna: Android avisa cuando se enciende o se apaga (sin pedir permisos) y se puede apagar
 * desde aquí, también sin permisos.
 */
object Torch {
    private const val TAG = "Torch"
    private val on = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    @Volatile private var started = false

    /** Solo depuración: finge la linterna encendida en móviles sin flash (el emulador). */
    @Volatile var debugOn = false

    val isOn: Boolean get() = debugOn || on.isNotEmpty()

    fun start(ctx: Context) {
        if (started) return
        started = true
        val app = ctx.applicationContext
        val cm = app.getSystemService(CameraManager::class.java) ?: return
        runCatching {
            cm.registerTorchCallback(object : CameraManager.TorchCallback() {
                override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
                    val before = isOn
                    if (enabled) on += cameraId else on -= cameraId
                    if (before != isOn) Signals.refresh(app)
                }
                override fun onTorchModeUnavailable(cameraId: String) {
                    // La cámara la está usando otra app: la linterna no está encendida por nosotros.
                    if (on.remove(cameraId)) Signals.refresh(app)
                }
            }, Handler(Looper.getMainLooper()))
        }.onFailure { Log.w(TAG, "No puedo vigilar la linterna", it) }
    }

    fun off(ctx: Context) {
        if (debugOn) { debugOn = false; Signals.refresh(ctx) }
        set(ctx, false)
    }

    /** Enciende o apaga la linterna de las cámaras que la tienen (encender: solo depuración). */
    fun set(ctx: Context, enabled: Boolean) {
        val cm = ctx.getSystemService(CameraManager::class.java) ?: return
        val ids = if (enabled) cm.cameraIdList.filter { id ->
            runCatching { cm.getCameraCharacteristics(id).get(android.hardware.camera2.CameraCharacteristics.FLASH_INFO_AVAILABLE) == true }.getOrDefault(false)
        }.take(1) else (on.toList().ifEmpty { cm.cameraIdList.toList() })
        ids.forEach { id -> runCatching { cm.setTorchMode(id, enabled) }.onFailure { Log.w(TAG, "No pude cambiar la linterna $id", it) } }
    }
}

/** Batería casi agotada (≤ 10 % y sin cargar): sale como aviso hasta que lo enchufes. */
object Battery {
    const val LOW = 10
    @Volatile var lowLevel: Int? = null
        private set
    /** Solo depuración: finge un nivel de batería (null = el real). */
    @Volatile var debugLevel: Int? = null

    fun update(ctx: Context, i: Intent? = null) {
        val st = i ?: ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) ?: return
        val level = st.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = st.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
        val plugged = st.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0
        val pct = debugLevel ?: if (level < 0) return else level * 100 / scale
        val low = pct.takeIf { it <= LOW && (debugLevel != null || !plugged) }
        if (low != lowLevel) {
            lowLevel = low
            Signals.refresh(ctx)
        }
    }
}
