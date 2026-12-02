package com.appnotis.agenda.overlay

import android.app.Activity
import android.os.Bundle
import android.view.WindowManager
import com.appnotis.agenda.AppNotisApp
import com.appnotis.agenda.ai.Analyzer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Gemini Nano (AICore) solo responde si una actividad nuestra está en primer plano.
 * Esta actividad es invisible y no recibe toques: se abre un instante encima de lo que
 * estés usando, deja que Nano revise la propuesta y se cierra sola.
 */
class NanoBridgeActivity : Activity() {
    private val scope = CoroutineScope(Dispatchers.Main + Job())
    private var started = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(
            WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
        )
    }

    override fun onResume() {
        super.onResume()
        if (started) return
        started = true
        val id = intent.getStringExtra(EXTRA_ID) ?: return finishQuiet()
        scope.launch {
            _results.value = _results.value + (id to Result.Running)
            val r = runCatching { Analyzer.refine(applicationContext, id) }.getOrNull()
            _results.value = _results.value + (id to Result.Done(r))
            finishQuiet()
        }
    }

    private fun finishQuiet() {
        finish()
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
    }

    override fun onDestroy() {
        scope.coroutineContext[Job]?.cancel()
        super.onDestroy()
    }

    sealed interface Result {
        data object Running : Result
        data class Done(val refined: Analyzer.Refined?) : Result
    }

    companion object {
        const val EXTRA_ID = "suggestion_id"
        private val _results = MutableStateFlow<Map<String, Result>>(emptyMap())
        val results = _results.asStateFlow()

        fun launch(id: String) {
            val ctx = AppNotisApp.instance
            ctx.startActivity(
                android.content.Intent(ctx, NanoBridgeActivity::class.java)
                    .addFlags(
                        android.content.Intent.FLAG_ACTIVITY_NEW_TASK or
                            android.content.Intent.FLAG_ACTIVITY_NO_ANIMATION or
                            android.content.Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS or
                            android.content.Intent.FLAG_ACTIVITY_NO_HISTORY,
                    )
                    .putExtra(EXTRA_ID, id)
            )
        }
    }
}
