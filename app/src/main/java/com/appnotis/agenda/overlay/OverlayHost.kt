package com.appnotis.agenda.overlay

import android.accessibilityservice.AccessibilityService
import android.app.KeyguardManager
import android.content.Context
import android.graphics.PixelFormat
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.view.Gravity
import android.view.WindowInsets
import android.view.WindowManager
import android.view.accessibility.AccessibilityWindowInfo
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.appnotis.agenda.QuickConfirmActivity
import com.appnotis.agenda.data.Suggestion
import com.appnotis.agenda.listen.NotisAccessibilityService
import com.appnotis.agenda.ui.theme.AppNotisTheme

/** Punto de entrada: muestra la propuesta como píldora flotante si se puede. */
object PlanOverlay {
    private val main = Handler(Looper.getMainLooper())

    /** true si se va a mostrar la píldora; false si hay que usar la notificación. */
    fun present(ctx: Context, s: Suggestion): Boolean {
        val svc = NotisAccessibilityService.instance ?: return false
        val power = ctx.getSystemService(PowerManager::class.java)
        val keyguard = ctx.getSystemService(KeyguardManager::class.java)
        if (!power.isInteractive || keyguard.isKeyguardLocked) return false
        main.post { svc.overlay.show(s.id) }
        return true
    }
}

/**
 * Ventana de accesibilidad (encima de cualquier app, sin pedir "mostrar sobre otras apps")
 * con contenido Compose. Solo ocupa lo que mide la píldora: el resto de la pantalla sigue
 * recibiendo los toques con normalidad.
 */
class OverlayHost(private val service: AccessibilityService) : LifecycleOwner, SavedStateRegistryOwner, ViewModelStoreOwner {
    private val registry = LifecycleRegistry(this)
    private val saved = SavedStateRegistryController.create(this)
    override val lifecycle: Lifecycle get() = registry
    override val savedStateRegistry: SavedStateRegistry get() = saved.savedStateRegistry
    override val viewModelStore = ViewModelStore()

    private val wm = service.getSystemService(WindowManager::class.java)
    private var view: ComposeView? = null
    private var params: WindowManager.LayoutParams? = null

    /** Propuestas en cola; se enseña la primera. */
    val queue = mutableStateListOf<String>()

    init {
        saved.performAttach()
        saved.performRestore(null)
        registry.currentState = Lifecycle.State.CREATED
    }

    fun show(id: String) {
        if (id !in queue) queue += id
        if (view == null) attach() else reposition()
    }

    fun finish(id: String) {
        queue.remove(id)
        if (queue.isEmpty()) detach()
    }

    fun edit(id: String) {
        service.startActivity(
            android.content.Intent(service, QuickConfirmActivity::class.java)
                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                .putExtra(QuickConfirmActivity.EXTRA_ID, id)
        )
        finish(id)
    }

    fun removeAll() {
        queue.clear()
        detach()
    }

    private fun attach() {
        val v = ComposeView(service).apply {
            setViewTreeLifecycleOwner(this@OverlayHost)
            setViewTreeSavedStateRegistryOwner(this@OverlayHost)
            setViewTreeViewModelStoreOwner(this@OverlayHost)
            setContent {
                AppNotisTheme {
                    queue.firstOrNull()?.let { id ->
                        androidx.compose.runtime.key(id) {
                            PlanPill(id, onFinish = { finish(id) }, onEdit = { edit(id) })
                        }
                    }
                }
            }
        }
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            y = bottomOffset()
            title = "GemNotes · píldora"
        }
        registry.currentState = Lifecycle.State.RESUMED
        runCatching { wm.addView(v, lp) }.onFailure { registry.currentState = Lifecycle.State.CREATED; return }
        view = v; params = lp
    }

    private fun detach() {
        val v = view ?: return
        runCatching { wm.removeView(v) }
        view = null; params = null
        registry.currentState = Lifecycle.State.CREATED
    }

    /** Recolocar por encima del teclado si se ha abierto. */
    fun reposition() {
        val v = view ?: return
        val lp = params ?: return
        val y = bottomOffset()
        if (lp.y != y) { lp.y = y; runCatching { wm.updateViewLayout(v, lp) } }
    }

    /** Por encima de la barra de navegación, o del teclado si está abierto. */
    private fun bottomOffset(): Int {
        val metrics = wm.currentWindowMetrics
        val nav = metrics.windowInsets.getInsets(WindowInsets.Type.navigationBars()).bottom
        val screenH = metrics.bounds.height()
        val ime = runCatching {
            service.windows.firstOrNull { it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD }?.let { w ->
                val r = android.graphics.Rect(); w.getBoundsInScreen(r); (screenH - r.top).coerceAtLeast(0)
            } ?: 0
        }.getOrDefault(0)
        val extra = (service.resources.displayMetrics.density * 56).toInt() // libre por encima de la barra de escribir
        return if (ime > 0) ime + extra else nav + (service.resources.displayMetrics.density * 72).toInt()
    }
}
