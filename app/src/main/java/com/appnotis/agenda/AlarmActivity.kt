package com.appnotis.agenda

import android.content.Context
import android.media.AudioAttributes
import android.media.Ringtone
import android.media.RingtoneManager
import android.os.Bundle
import android.os.VibrationEffect
import android.os.VibratorManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.appnotis.agenda.data.Fmt
import com.appnotis.agenda.data.TaskOps
import com.appnotis.agenda.notify.Notifier
import com.appnotis.agenda.ui.components.AuroraBackground
import com.appnotis.agenda.ui.components.Sparkle
import com.appnotis.agenda.ui.theme.AppNotisTheme
import com.appnotis.agenda.ui.theme.Nx
import kotlinx.coroutines.launch

/**
 * Tarea en formato alarma: ocupa toda la pantalla (también bloqueada), suena en bucle
 * por el canal de alarma y vibra hasta que la marques como hecha o la pospongas.
 */
class AlarmActivity : ComponentActivity() {
    private var ringtone: Ringtone? = null
    private val stopAfterMs = 3 * 60_000L

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setShowWhenLocked(true)
        setTurnScreenOn(true)
        val id = intent.getStringExtra(EXTRA_TASK_ID)
        val task = id?.let { AppNotisApp.store.task(it) }
        if (task == null || task.done) { finish(); return }
        val snooze = AppNotisApp.store.current.settings.snoozeMinutes
        showing = java.lang.ref.WeakReference(this); showingId = task.id
        Notifier.showAlarm(applicationContext, task, snooze, quiet = true)
        startSound()
        window.decorView.postDelayed({ stopSound() }, stopAfterMs)

        setContent {
            AppNotisTheme {
                val pulse by rememberInfiniteTransition(label = "p")
                    .animateFloat(0.9f, 1.15f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "s")
                AuroraBackground(Modifier.fillMaxSize()) {
                    Column(
                        Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Spacer(Modifier.weight(1f))
                        Box(Modifier.size(96.dp), contentAlignment = Alignment.Center) {
                            Sparkle(Modifier.scale(pulse), size = 72.dp, spinning = true)
                        }
                        Spacer(Modifier.height(24.dp))
                        Text(
                            task.dueAt?.takeIf { !task.noTime }?.let { Fmt.time(it) } ?: "Ahora",
                            style = MaterialTheme.typography.displayLarge.copy(fontSize = 72.sp), color = Nx.Text,
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(task.title, style = MaterialTheme.typography.headlineMedium, color = Nx.Text, textAlign = TextAlign.Center)
                        task.location?.let {
                            Spacer(Modifier.height(4.dp))
                            Text(it, style = MaterialTheme.typography.titleMedium, color = Nx.TextDim)
                        }
                        Spacer(Modifier.weight(1.3f))
                        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Button(onClick = { act(task.id, done = true) }, modifier = Modifier.fillMaxWidth().height(64.dp)) {
                                Text("Hecho", style = MaterialTheme.typography.titleLarge)
                            }
                            OutlinedButton(onClick = { act(task.id, done = false) }, modifier = Modifier.fillMaxWidth().height(56.dp)) {
                                Text("Posponer $snooze min", style = MaterialTheme.typography.titleMedium)
                            }
                        }
                    }
                }
            }
        }
    }

    private fun act(id: String, done: Boolean) {
        stopSound()
        AppNotisApp.scope.launch {
            if (done) TaskOps.setDone(applicationContext, id, true) else TaskOps.snooze(applicationContext, id)
            Notifier.cancel(applicationContext, Notifier.taskNotifId(id))
        }
        finish()
    }

    private fun startSound() {
        val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        ringtone = runCatching {
            RingtoneManager.getRingtone(this, uri).apply {
                audioAttributes = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
                isLooping = true
                play()
            }
        }.getOrNull()
        val vib = getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
        vib.defaultVibrator.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 600, 400, 600, 1200), 0))
    }

    internal fun stopSound() {
        ringtone?.stop()
        ringtone = null
        (getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager).defaultVibrator.cancel()
    }

    override fun onDestroy() {
        stopSound()
        super.onDestroy()
    }

    companion object {
        const val EXTRA_TASK_ID = "task_id"
        private var showing: java.lang.ref.WeakReference<AlarmActivity>? = null
        private var showingId: String? = null

        /** Si la alarma de esa tarea está en pantalla (la atendiste desde la notificación), ciérrala. */
        fun dismiss(id: String) {
            if (showingId == id) showing?.get()?.let { it.runOnUiThread { it.stopSound(); it.finish() } }
        }
    }
}
