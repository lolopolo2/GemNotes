package com.appnotis.agenda.notify

import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.graphics.drawable.Icon
import androidx.core.graphics.ColorUtils
import kotlinx.coroutines.launch
import com.appnotis.agenda.AppNotisApp
import com.appnotis.agenda.R
import com.appnotis.agenda.data.Fmt
import com.appnotis.agenda.data.Task

/**
 * Live Update (Android 16+): progreso del día en la pantalla de bloqueo, la barra de
 * estado y el chip. Usa los colores del sistema (Material You) para que combine con tu
 * fondo de pantalla, igual que las Live Updates de Google.
 *
 * Un segmento por tarea (degradado suave del acento principal al terciario), el
 * indicador avanza a medida que completas y la siguiente tarea va en el título.
 */
object LiveProgress {
    private const val ID = 7

    fun todayTasks(tasks: List<Task>): List<Task> =
        tasks.filter { t -> Fmt.isToday(t.dueAt) || (t.dueAt == null && t.done && Fmt.isToday(t.doneAt)) || (t.dueAt == null && !t.done && Fmt.isToday(t.createdAt)) }
            .sortedWith(compareBy<Task>({ it.dueAt ?: Long.MAX_VALUE }, { it.createdAt }))

    private var cycle: kotlinx.coroutines.Job? = null

    /**
     * Muestra la Live Update durante el tiempo elegido. El chip de la barra de estado alterna
     * entre la hora de la próxima tarea y cuántas llevas hechas, cada mitad de ese tiempo
     * (15 s → cambia a los 7,5 s).
     */
    fun show(ctx: Context, focusTaskId: String? = null) {
        cycle?.cancel()
        if (!AppNotisApp.store.current.settings.liveEnabled) { cancel(ctx); return }
        val seconds = AppNotisApp.store.current.settings.liveUpdateSeconds.coerceIn(15, 3600)
        val deadline = System.currentTimeMillis() + seconds * 1000L
        if (!post(ctx, focusTaskId, showCount = false, deadline = deadline)) return
        val app = ctx.applicationContext
        cycle = AppNotisApp.scope.launch {
            var count = false
            while (true) {
                kotlinx.coroutines.delay(seconds * 500L)
                if (System.currentTimeMillis() >= deadline - 500) break
                val active = app.getSystemService(NotificationManager::class.java).activeNotifications.any { it.id == ID }
                if (!active) break // la quitaste
                count = !count
                if (!post(app, focusTaskId, count, deadline)) break
            }
        }
    }

    private fun post(ctx: Context, focusTaskId: String?, showCount: Boolean, deadline: Long): Boolean {
        val state = AppNotisApp.store.current
        val today = todayTasks(state.tasks)
        if (today.isEmpty()) { cancel(ctx); return false }

        val done = today.count { it.done }
        val total = today.size
        val allDone = done == total
        // Primero lo pendiente con hora más cercana; si acabas de completar algo, lo siguiente.
        val next = today.filter { !it.done }.minByOrNull { it.dueAt ?: Long.MAX_VALUE }
        val focus = focusTaskId?.let { id -> today.firstOrNull { it.id == id } }

        // Colores del tema del sistema
        val a1 = ctx.getColor(android.R.color.system_accent1_500)
        val a3 = ctx.getColor(android.R.color.system_accent3_400)
        val accent = ctx.getColor(android.R.color.system_accent1_600)

        val style = Notification.ProgressStyle()
            .setStyledByProgress(true)
            .setProgressStartIcon(Icon.createWithResource(ctx, R.drawable.ic_live_start))
            .setProgressEndIcon(Icon.createWithResource(ctx, R.drawable.ic_live_end))
            .setProgressTrackerIcon(Icon.createWithResource(ctx, if (allDone) R.drawable.ic_live_done else R.drawable.ic_live_tracker))
        today.forEachIndexed { i, _ ->
            val f = if (total == 1) 0f else i / (total - 1f)
            style.addProgressSegment(Notification.ProgressStyle.Segment(100).setColor(ColorUtils.blendARGB(a1, a3, f)))
        }
        style.setProgress(done * 100)

        val title = when {
            allDone -> "Todo hecho por hoy"
            focus != null && !focus.done -> focus.title + (focus.dueAt?.let { " · ${Fmt.time(it)}" } ?: "")
            next != null -> next.title + (next.dueAt?.let { " · ${Fmt.time(it)}" } ?: "")
            else -> "Tareas de hoy"
        }
        val text = when {
            allDone -> "Has completado las $total tareas de hoy"
            focus != null && focus.done -> "✓ ${focus.title} · $done de $total hechas"
            else -> "$done de $total hechas hoy"
        }
        val chip = when {
            allDone -> "✓ $total/$total"
            !showCount && next?.dueAt != null -> Fmt.time(next.dueAt!!)
            else -> "$done/$total"
        }

        val remaining = (deadline - System.currentTimeMillis()).coerceAtLeast(1000L)
        val b = Notification.Builder(ctx, Channels.LIVE)
            .setSmallIcon(R.drawable.ic_stat_tasks)
            .setColor(accent)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(style)
            .setOngoing(true)
            .setRequestPromotedOngoing(true)
            .setShortCriticalText(chip)
            .setOnlyAlertOnce(true)
            .setCategory(Notification.CATEGORY_PROGRESS)
            .setTimeoutAfter(remaining)
            .setContentIntent(Notifier.openApp(ctx, requestCode = ID))
        if (!allDone && next != null) {
            b.addAction(
                Notification.Action.Builder(
                    Icon.createWithResource(ctx, R.drawable.ic_stat_tasks), "Hecho",
                    Notifier.action(ctx, ActionReceiver.ACTION_DONE, next.id, ID * 1000 + 1),
                ).build()
            )
        }
        ctx.getSystemService(NotificationManager::class.java).notify(ID, b.build())
        return true
    }

    fun cancel(ctx: Context) {
        cycle?.cancel()
        ctx.getSystemService(NotificationManager::class.java).cancel(ID)
    }

    fun canPromote(ctx: Context): Boolean =
        ctx.getSystemService(NotificationManager::class.java).canPostPromotedNotifications()
}
