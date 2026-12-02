package com.appnotis.agenda.listen

import android.accessibilityservice.AccessibilityService
import android.content.pm.PackageManager
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.appnotis.agenda.AppNotisApp
import com.appnotis.agenda.ai.Analyzer
import com.appnotis.agenda.overlay.OverlayHost
import kotlinx.coroutines.launch

/**
 * Lee la conversación abierta (solo en las apps de mensajería elegidas) para detectar
 * planes en el momento, aunque estés dentro del chat y no llegue notificación.
 * También aloja la píldora flotante que aparece encima de cualquier app.
 * Todo se procesa en el móvil.
 */
class NotisAccessibilityService : AccessibilityService() {

    private val main = Handler(Looper.getMainLooper())
    private val scanTask = Runnable { scan() }
    lateinit var overlay: OverlayHost
        private set

    // Estado de la conversación visible
    private var lastPkg: String? = null
    private var lastChat: String? = null
    private var rebaseline = true
    private val seen = HashSet<String>()
    private var lowestSeen = Int.MIN_VALUE

    override fun onServiceConnected() {
        super.onServiceConnected()
        overlay = OverlayHost(this)
        instance = this
        applyPackages()
        Log.i(TAG, "Accesibilidad conectada")
    }

    /** Solo recibimos eventos de las apps de mensajería elegidas en Ajustes. */
    fun applyPackages() {
        val apps = AppNotisApp.store.current.settings.watchedApps
        serviceInfo = serviceInfo?.apply { packageNames = apps.toTypedArray() }
    }

    override fun onAccessibilityEvent(e: AccessibilityEvent) {
        val pkg = e.packageName?.toString() ?: return
        if (pkg == packageName) return
        when (e.eventType) {
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> { rebaseline = true; schedule(300) }
            AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED,
            AccessibilityEvent.TYPE_VIEW_SCROLLED -> schedule(600)
        }
    }

    private fun schedule(ms: Long) {
        main.removeCallbacks(scanTask)
        main.postDelayed(scanTask, ms)
    }

    private data class Msg(val text: String, val top: Int)

    private fun scan() {
        val settings = AppNotisApp.store.current.settings
        if (!settings.listenEnabled) return
        // Batería: con la pantalla apagada o bloqueada no recorremos el árbol de vistas.
        val pm = getSystemService(android.os.PowerManager::class.java)
        val km = getSystemService(android.app.KeyguardManager::class.java)
        if (!pm.isInteractive || km.isKeyguardLocked) return
        val root = rootInActiveWindow ?: return
        val pkg = root.packageName?.toString() ?: return
        if (pkg !in settings.watchedApps) return

        val msgs = messages(root, pkg)
        val chat = chatTitle(root, pkg)
        if (rebaseline || pkg != lastPkg || chat != lastChat) {
            // Al entrar en un chat no analizamos lo que ya había: solo lo que llegue a partir de ahora.
            rebaseline = false; lastPkg = pkg; lastChat = chat
            seen.clear(); seen += msgs.map { it.text }
            lowestSeen = msgs.maxOfOrNull { it.top } ?: Int.MIN_VALUE
            return
        }
        // Nuevo = no visto y por debajo de lo que ya había (los mensajes nuevos entran por abajo;
        // al desplazarte hacia arriba aparecen por arriba y se ignoran).
        val fresh = msgs.filter { it.text !in seen }
        val bottomSeen = msgs.filter { it.text in seen }.maxOfOrNull { it.top } ?: lowestSeen
        val incoming = fresh.filter { it.top > bottomSeen }.takeLast(3)
        seen += msgs.map { it.text }
        if (seen.size > 500) seen.clear().also { seen += msgs.map { it.text } }
        lowestSeen = msgs.maxOfOrNull { it.top } ?: lowestSeen
        if (incoming.isEmpty()) return

        val app = label(pkg)
        for (m in incoming) {
            AppNotisApp.scope.launch {
                if (!AppNotisApp.store.markSeen(Analyzer.seenKey(m.text))) return@launch
                Log.d(TAG, "Mensaje nuevo en pantalla ($app)")
                runCatching { Analyzer.analyzeMessage(applicationContext, app, chat, m.text) }
                    .onFailure { Log.w(TAG, "Fallo analizando", it) }
            }
        }
    }

    /** Burbujas de mensaje visibles, de arriba abajo. */
    private fun messages(root: AccessibilityNodeInfo, pkg: String): List<Msg> {
        val r = Rect()
        // WhatsApp expone ids estables para el texto de cada burbuja
        val byId = KNOWN_IDS[pkg]?.let { root.findAccessibilityNodeInfosByViewId("$pkg:id/$it") }.orEmpty()
        val nodes = byId.ifEmpty {
            // Genérico: textos dentro de la lista desplazable más grande (la conversación)
            val list = biggestScrollable(root) ?: return emptyList()
            buildList { collectTexts(list, this) }
        }
        return nodes.mapNotNull { n ->
            val t = n.text?.toString()?.trim() ?: return@mapNotNull null
            if (t.length < 6 || TIME_ONLY.matches(t)) return@mapNotNull null
            n.getBoundsInScreen(r)
            Msg(t, r.top)
        }.sortedBy { it.top }
    }

    private fun collectTexts(n: AccessibilityNodeInfo, out: MutableList<AccessibilityNodeInfo>, depth: Int = 0) {
        if (depth > 25) return
        if (!n.isEditable && !n.text.isNullOrBlank()) out += n
        for (i in 0 until n.childCount) n.getChild(i)?.let { collectTexts(it, out, depth + 1) }
    }

    private fun biggestScrollable(root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        var best: AccessibilityNodeInfo? = null
        var bestArea = 0
        val r = Rect()
        fun walk(n: AccessibilityNodeInfo, depth: Int) {
            if (depth > 20) return
            if (n.isScrollable) {
                n.getBoundsInScreen(r)
                val a = r.width() * r.height()
                if (a > bestArea) { bestArea = a; best = n }
            }
            for (i in 0 until n.childCount) n.getChild(i)?.let { walk(it, depth + 1) }
        }
        walk(root, 0)
        return best
    }

    private fun chatTitle(root: AccessibilityNodeInfo, pkg: String): String? =
        TITLE_IDS[pkg]?.let { id -> root.findAccessibilityNodeInfosByViewId("$pkg:id/$id").firstOrNull()?.text?.toString() }

    private fun label(pkg: String): String? = runCatching {
        packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, PackageManager.ApplicationInfoFlags.of(0))).toString()
    }.getOrNull()

    override fun onInterrupt() = Unit

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        instance = null
        if (::overlay.isInitialized) overlay.removeAll()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        instance = null
        main.removeCallbacks(scanTask)
        super.onDestroy()
    }

    companion object {
        private const val TAG = "NotisA11y"
        @Volatile var instance: NotisAccessibilityService? = null
            private set

        private val TIME_ONLY = Regex("""^\d{1,2}:\d{2}(\s?[ap]\.?\s?m\.?)?$""", RegexOption.IGNORE_CASE)
        private val KNOWN_IDS = mapOf(
            "com.whatsapp" to "message_text",
            "com.whatsapp.w4b" to "message_text",
        )
        private val TITLE_IDS = mapOf(
            "com.whatsapp" to "conversation_contact_name",
            "com.whatsapp.w4b" to "conversation_contact_name",
        )
    }
}
