package com.appnotis.agenda.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlinx.coroutines.flow.first
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/** Qué le pasa a An ahora mismo. */
enum class Mood {
    /** Despierta, a su aire. */ Idle,
    /** Llevas un rato sin tocar nada: bosteza, suspira, se le cierran los ojos. */ Bored,
    /** De día, si sigues sin tocar nada: se pone a jugar por la pantalla. */ Playing,
    Sleep,
    /** Lo has hecho todo. */ Proud,
    /** En Planes, sin escribir: te mira y te anima a contarle algo. */ Inviting,
    /** Sigue con la mirada lo que escribes. */ Reading,
    /** Te está oyendo. */ Listening,
    Thinking,
    /** Ya lo tiene. */ Found,
    /** No ha visto nada que apuntar. */ Puzzled,
}

/** Lo que An sabe de ti dentro de la app: cuándo y dónde has tocado por última vez. */
object AnLife {
    data class Touch(val at: Offset, val n: Int)

    val touch = MutableStateFlow(Touch(Offset.Unspecified, 0))
    /** Solo depuración: la deja fija en un estado para revisarlo. */
    val forced = MutableStateFlow<Mood?>(null)

    fun touched(x: Float, y: Float) { touch.value = Touch(Offset(x, y), touch.value.n + 1) }
}

/**
 * Su ánimo cuando no está atendiendo a nada: despierta, aburrida si la dejas un rato y dormida si la
 * dejas más. De noche duerme y tocar la pantalla la despierta solo un momento.
 */
@Composable
fun rememberRestingMood(night: Boolean): Mood {
    val touch by AnLife.touch.collectAsState()
    val opened = remember { touch.n }
    val mood by produceState(if (night) Mood.Sleep else Mood.Idle, touch.n, night) {
        if (night) {
            if (touch.n == opened) { value = Mood.Sleep; return@produceState }
            value = Mood.Idle; delay(9_000)
            value = Mood.Bored; delay(9_000)
            value = Mood.Sleep
        } else {
            // De día no se duerme: si no le haces caso, se busca con qué jugar.
            value = Mood.Idle; delay(14_000)
            value = Mood.Bored; delay(8_000)
            value = Mood.Playing
        }
    }
    return mood
}

// ---------------------------------------------------------------- el esqueleto

private typealias Joint = Animatable<Float, AnimationVector1D>

private fun joint(v: Float) = Animatable(v)

private suspend fun Joint.to(v: Float, ms: Int, easing: Easing = FastOutSlowInEasing) { animateTo(v, tween(ms, easing = easing)) }
private suspend fun Joint.bounce(v: Float, damping: Float = 0.42f, stiffness: Float = 320f) { animateTo(v, spring(damping, stiffness)) }

/** Todo a la vez; termina cuando termina lo más largo. */
private suspend fun together(vararg moves: suspend () -> Unit) = coroutineScope { moves.forEach { m -> launch { m() } } }

/** Una postura completa: de aquí parten y aquí vuelven los gestos de cada ánimo. */
private class Pose(
    val gx: Float = 0f, val gy: Float = 0f, val openL: Float = 1f, val openR: Float = 1f,
    val arc: Float = 0f, val slant: Float = 0f, val eye: Float = 1f,
    val tilt: Float = 0f, val squash: Float = 0f, val curve: Float = 0.69f, val scale: Float = 1f,
)

/**
 * Lo que se puede mover de An: dos ojos y una estrella. Cada pieza es independiente y solo se lee al
 * dibujar, así que moverse no recompone nada y quieta no gasta.
 */
private class Rig {
    // Ojos: hacia dónde miran, cuánto se abre cada uno, si se arquean (+1 «^» contenta, −1 «‿» dormida).
    val gx = joint(0f); val gy = joint(0f)
    val openL = joint(1f); val openR = joint(1f)
    val lid = joint(1f)
    val arc = joint(0f); val slant = joint(0f); val eye = joint(1f)
    /** Dormida, entreabre un ojo. */
    val peek = joint(0f)

    // Cuerpo: inclinarse, girar solo la estrella (los ojos no giran), aplastarse (+) o estirarse (−), moverse.
    val tilt = joint(0f); val spin = joint(0f); val squash = joint(0f)
    val x = joint(0f); val y = joint(0f); val scale = joint(1f)
    /** Lo afiladas que son sus curvas: más bajo, más puntiaguda. */
    val curve = joint(0.69f)
    val up = joint(1f); val right = joint(1f); val down = joint(1f); val left = joint(1f)

    // Reacciones que se suman a lo que esté haciendo (un toque, una tarea hecha, mirar al dedo).
    val joyArc = joint(0f); val joySquash = joint(0f); val joyY = joint(0f); val joySpin = joint(0f)
    val glance = joint(0f); val glanceX = joint(0f); val glanceY = joint(0f)

    // Sus estrellitas: cuánto se ven (0..1) y por dónde van (en vueltas). El dibujo sale solo de aquí.
    val juggle = joint(0f); val juggleAt = joint(0f)
    val moon = joint(0f); val moonAt = joint(0f)
    val dream = joint(0f)

    suspend fun settle(p: Pose, ms: Int = 320) = together(
        { gx.to(p.gx, ms) }, { gy.to(p.gy, ms) }, { openL.to(p.openL, ms) }, { openR.to(p.openR, ms) },
        { arc.to(p.arc, ms) }, { slant.to(p.slant, ms) }, { eye.to(p.eye, ms) }, { peek.to(0f, 160) },
        { tilt.bounce(p.tilt, 0.6f) }, { squash.bounce(p.squash) }, { curve.to(p.curve, ms) }, { scale.bounce(p.scale, 0.6f) },
        { x.bounce(0f, 0.7f) }, { y.bounce(0f, 0.6f) },
        { up.bounce(1f) }, { right.bounce(1f) }, { down.bounce(1f) }, { left.bounce(1f) },
        { juggle.to(0f, 200) }, { moon.to(0f, 200) }, { dream.snapTo(0f) },
        // La estrella es igual cada 90°: se queda en el giro más cercano sin deshacer vueltas.
        { spin.to(Math.round(spin.value / 90f) * 90f, 260); spin.snapTo(0f) },
    )

    // ---- Gestos sueltos ----

    suspend fun blink() { lid.to(0.06f, 70); lid.to(1f, 120) }

    suspend fun jump(high: Float = 0.42f, turns: Int = 0) {
        squash.to(0.22f, 130)
        together(
            { y.to(-high, 210, LinearOutSlowInEasing); y.to(0f, 190, Easing { it * it }) },
            { squash.to(-0.16f, 140); squash.to(-0.04f, 240) },
            { if (turns != 0) spin.to(spin.value + 90f * turns, 400, LinearOutSlowInEasing) },
        )
        squash.to(0.2f, 70)
        squash.bounce(0f)
    }

    suspend fun lookAround() {
        gx.to(-1f, 240); delay(520)
        together({ gx.to(1f, 320) }, { tilt.to(5f, 320) }); delay(480)
        together({ gx.to(0f, 220) }, { tilt.to(0f, 260) })
    }

    suspend fun stretch() {
        together({ openL.to(0.35f, 300) }, { openR.to(0.35f, 300) }, { squash.to(0.14f, 260) })
        together({ squash.to(-0.26f, 420) }, { up.to(1.18f, 420) }, { left.to(1.1f, 420) }, { right.to(1.1f, 420) }, { curve.to(0.58f, 420) })
        delay(260)
        together(
            { squash.bounce(0f, 0.35f) }, { up.bounce(1f) }, { left.bounce(1f) }, { right.bounce(1f) }, { curve.to(0.69f, 260) },
            { openL.to(1f, 160) }, { openR.to(1f, 160) },
        )
    }

    suspend fun twirl() = together(
        { spin.to(spin.value + 180f, 720) },
        { squash.to(-0.1f, 260); squash.bounce(0f) },
        { gx.to(0.8f, 220); gx.snapTo(-0.8f); gx.to(0f, 360) },
    )

    suspend fun curious(side: Float) {
        together({ tilt.bounce(16f * side, 0.55f, 200f) }, { eye.to(1.14f, 240) }, { gx.to(0.45f * side, 240) })
        delay(900)
        blink()
        together({ tilt.bounce(0f, 0.5f, 240f) }, { eye.to(1f, 240) }, { gx.to(0f, 240) })
    }

    /** Saluda con la punta derecha y ojos contentos. */
    suspend fun wave() {
        together({ tilt.to(-9f, 200) }, { arc.to(1f, 200) })
        repeat(3) { right.to(1.34f, 130); right.to(0.98f, 130) }
        together({ right.bounce(1f) }, { tilt.bounce(0f) }, { arc.to(0f, 220) })
    }

    suspend fun wink() {
        together({ openR.to(0.05f, 90) }, { tilt.to(9f, 160) }, { left.to(1.12f, 160) })
        delay(260)
        together({ openR.to(1f, 140) }, { tilt.bounce(0f) }, { left.bounce(1f) })
    }

    suspend fun yawn() {
        together({ openL.to(0.05f, 420) }, { openR.to(0.05f, 420) }, { squash.to(-0.24f, 700) }, { curve.to(0.84f, 700) }, { gy.to(-0.4f, 500) })
        delay(520)
        together({ squash.to(0.12f, 380) }, { curve.to(0.69f, 420) }, { openL.to(0.6f, 420) }, { openR.to(0.6f, 420) }, { gy.to(0.2f, 420) })
        squash.bounce(0f, 0.6f, 200f)
    }

    suspend fun sigh() {
        together({ squash.to(-0.1f, 480) }, { gy.to(-0.3f, 480) })
        together({ squash.to(0.2f, 620) }, { gy.to(0.8f, 620) }, { gx.to(0.4f, 620) }, { up.to(0.9f, 620) })
        delay(700)
        together({ squash.bounce(0f, 0.6f, 160f) }, { gy.to(0.1f, 400) }, { gx.to(0f, 400) }, { up.bounce(1f) })
    }

    /** Se le cierran los ojos, se vence hacia un lado… y se sobresalta. */
    suspend fun nodOff() {
        together({ openL.to(0.12f, 1100) }, { openR.to(0.08f, 1300) }, { tilt.to(15f, 1300) }, { squash.to(0.12f, 1200) })
        delay(420)
        together({ openL.to(1.15f, 80) }, { openR.to(1.15f, 80) }, { tilt.bounce(-4f, 0.35f, 500f) }, { squash.bounce(-0.05f) })
        gx.to(-0.7f, 140); delay(160); gx.to(0.7f, 180); delay(160)
        together({ gx.to(0f, 160) }, { tilt.bounce(0f) }, { openL.to(0.62f, 500) }, { openR.to(0.62f, 500) }, { squash.bounce(0f) })
    }

    suspend fun rock() {
        for (s in listOf(1f, -1f, 0.7f, -0.7f)) together({ tilt.to(18f * s, 420) }, { x.to(0.16f * s, 420) }, { gx.to(0.6f * s, 420) })
        together({ tilt.bounce(0f) }, { x.bounce(0f) }, { gx.to(0f, 300) })
    }

    /** Respira muy despacio, a 12 fotogramas por segundo: no se nota la diferencia y gasta una fracción. */
    suspend fun breathe() {
        suspend fun slowly(to: Float, ms: Int) {
            val from = squash.value; val n = ms / 80
            for (i in 1..n) { squash.snapTo(from + (to - from) * FastOutSlowInEasing.transform(i / n.toFloat())); delay(80) }
        }
        slowly(-0.07f, 1500); slowly(0.05f, 1700)
    }

    /** Malabares con tres estrellitas. */
    suspend fun juggle() {
        together({ y.to(0.16f, 260) }, { scale.to(0.84f, 260) }, { gy.to(-0.85f, 220) })
        juggleAt.snapTo(0f)
        val calm = untilTouched { together({ juggle.to(1f, 300) }, { juggleAt.to(3.5f, 4_700, LinearEasing) }) }
        juggle.to(0f, 220)
        if (calm) together({ arc.to(1f, 120) }, { gy.to(0f, 160) }, { jump(0.26f) })
        together({ y.bounce(0f) }, { scale.bounce(1f, 0.6f) }, { gy.to(0f, 200) }, { if (calm) delay(500); arc.to(0f, 200) })
    }

    /** Una estrellita le da un par de vueltas y ella la sigue con la mirada. */
    suspend fun satellite() {
        moonAt.snapTo(0f)
        untilTouched { together({ moon.to(1f, 400) }, { moonAt.to(2f, 7_200, LinearEasing) }) }
        moon.to(0f, 300)
        blink()
    }

    /** Dormida, se le escapan estrellitas. Al ritmo de la respiración y a los mismos 12 fotogramas. */
    suspend fun dreamStars() {
        val n = 3_200 / 80
        for (i in 1..n) { dream.snapTo(i / n.toFloat()); delay(80) }
        dream.snapTo(0f)
    }

    /** Señala hacia abajo con su punta: «aquí, escríbeme aquí». */
    suspend fun pointDown() {
        together({ gy.to(1f, 200) }, { tilt.to(5f, 200) })
        repeat(2) {
            together({ down.to(1.42f, 170) }, { y.to(0.06f, 170) }); together({ down.to(1.05f, 170) }, { y.to(-0.08f, 170) })
        }
        together({ down.bounce(1f) }, { y.bounce(0f) }, { gy.to(0f, 200) }, { eye.to(1.18f, 200) }, { tilt.to(-6f, 200) })
        delay(650)
        together({ eye.to(1.06f, 240) }, { tilt.bounce(0f) })
    }

    /** Se acerca a la pantalla para mirarte bien. */
    suspend fun leanIn() {
        together({ scale.bounce(1.2f, 0.6f, 220f) }, { eye.to(1.2f, 260) })
        delay(420); blink(); delay(420)
        together({ scale.bounce(1f, 0.5f, 220f) }, { eye.to(1.06f, 240) })
    }

    /** Abre los ojos de golpe, mira a los lados y se despereza. */
    suspend fun wake() {
        together({ arc.to(0f, 90) }, { peek.snapTo(0f) }, { eye.to(1.28f, 110) }, { openL.to(1.1f, 110) }, { openR.to(1.1f, 110) }, { tilt.bounce(0f) }, { jump(0.22f) })
        gx.to(-0.8f, 130); delay(140); gx.to(0.8f, 170); delay(140)
        together({ gx.to(0f, 140) }, { eye.to(1f, 260) })
        stretch()
    }
}

/** Hace [move] hasta el final, o lo deja en cuanto tocas la pantalla (y entonces devuelve false). */
private suspend fun untilTouched(move: suspend () -> Unit): Boolean = coroutineScope {
    val job = launch { move() }
    val touch = launch { AnLife.touch.drop(1).first(); job.cancel() }
    job.join()
    touch.cancel()
    !job.isCancelled
}

/** Repite gestos al azar sin hacer dos veces seguidas el mismo, con pausas en las que no se mueve nada. */
private suspend fun loop(pause: LongRange, vararg gestures: suspend () -> Unit): Nothing {
    var last = -1
    var done = 0
    while (true) {
        // Al principio está muy activa; si sigues sin hacer nada, se va calmando (y gastando menos).
        delay(pause.random() * if (done++ < 7) 1 else 3)
        var k = Random.nextInt(gestures.size)
        if (k == last) k = (k + 1) % gestures.size
        last = k
        gestures[k]()
    }
}


/**
 * El patio de An: la pantalla entera. [home] es el centro de su sitio, [area] el tamaño de la pantalla y
 * [floor] la altura en la que puede posarse (encima de la barra de menús). [roam] la mueve desde su sitio.
 */
class Yard(val body: Float) {
    var home: Offset = Offset.Zero
    var area: Size = Size.Zero
    var floor: Float = 0f
    val roam = Animatable(Offset.Zero, Offset.VectorConverter)

    /** Lo que hay que moverse desde casa para estar en ese punto de la pantalla. */
    fun at(x: Float, y: Float) = Offset(x, y) - home
}

/** Corre hasta un punto a saltitos, rodando si [turns] no es cero. */
private suspend fun Rig.runTo(yard: Yard, to: Offset, ms: Int, hops: Int = 3, turns: Int = 0) {
    val way = if (to.x < yard.roam.value.x) -1f else 1f
    together(
        { yard.roam.animateTo(to, tween(ms, easing = LinearEasing)) },
        { gx.to(0.9f * way, 120) }, { tilt.to(12f * way, 140) },
        { if (turns != 0) spin.to(spin.value + 90f * turns * way, ms, LinearEasing) },
        {
            repeat(hops) {
                y.to(-0.34f, ms / hops / 2, LinearOutSlowInEasing)
                y.to(0f, ms / hops / 2, Easing { t -> t * t })
                launchSquash()
            }
        },
    )
    together({ tilt.bounce(0f) }, { squash.bounce(0f) })
}

private suspend fun Rig.launchSquash() { squash.to(0.14f, 45); squash.to(0f, 70) }

/** Se deja caer hasta el suelo, rebota y se queda un poco aturdida. */
private suspend fun Rig.dropTo(yard: Yard, x: Float) {
    together({ gy.to(1f, 160) }, { eye.to(1.2f, 160) }, { squash.to(0.18f, 180) })
    jump(0.3f)
    together(
        { yard.roam.animateTo(yard.at(x, yard.floor), tween(560, easing = Easing { t -> t * t })) },
        { squash.to(-0.2f, 420) }, { spin.to(spin.value + 180f, 560) },
    )
    squash.to(0.34f, 60)
    together({ squash.bounce(0f, 0.3f) }, { gy.to(0f, 260) }, { eye.to(1f, 260) }, { yard.roam.animateTo(yard.at(x, yard.floor - yard.body * 0.35f), tween(150)); yard.roam.animateTo(yard.at(x, yard.floor), tween(150)) })
}

private suspend fun Rig.goHome(yard: Yard) {
    together({ gy.to(-0.9f, 160) }, { squash.to(0.26f, 170) })
    together(
        { yard.roam.animateTo(Offset.Zero, spring(0.72f, 90f)) }, { squash.to(-0.16f, 180); squash.bounce(0f) },
        { spin.to(spin.value + 360f, 620, LinearOutSlowInEasing) }, { gy.to(0f, 420) }, { gx.to(0f, 300) },
    )
}

/** De día, si la dejas a su aire, juega con la pantalla. Cada vuelta, un juego distinto. */
private suspend fun Rig.playTogether(yard: Yard) {
    val w = yard.area.width; val r = yard.body / 2
    loop(
        2_200L..4_500L,
        // Salta al suelo, corretea por encima de la barra de menús, choca con el borde y saluda.
        {
            dropTo(yard, w * 0.72f)
            delay(300)
            runTo(yard, yard.at(r * 0.75f, yard.floor), 1_500, hops = 5)
            together({ squash.to(-0.3f, 70); squash.bounce(0f, 0.3f) }, { gx.to(0f, 160) })
            delay(250); wave()
            runTo(yard, yard.at(w * 0.5f, yard.floor), 1_000, turns = 4)
            goHome(yard)
        },
        // Pelota: rebota de lado a lado.
        {
            val top = yard.area.height
            for ((x, y) in listOf(r * 0.7f to top * 0.42f, w - r * 0.7f to top * 0.6f, r * 0.7f to top * 0.72f, w - r * 0.7f to top * 0.45f)) {
                together(
                    { yard.roam.animateTo(yard.at(x, y), tween(620, easing = LinearEasing)) }, { spin.to(spin.value + 270f, 620, LinearEasing) },
                    { gx.to(if (x < w / 2) -1f else 1f, 120) }, { arc.to(1f, 140) },
                )
                squash.to(-0.3f, 55); squash.to(0f, 90)
            }
            goHome(yard)
            arc.to(0f, 200)
        },
        // Escondite: se va por la derecha, se asoma, y vuelve a aparecer por la izquierda.
        {
            val y = yard.area.height * 0.5f
            runTo(yard, yard.at(w + r * 1.4f, y), 900)
            delay(900)
            suspend fun peekFrom(x: Float, lean: Float) {
                together({ yard.roam.animateTo(yard.at(x, y), tween(420, easing = FastOutSlowInEasing)) }, { tilt.to(lean, 420) }, { gx.to(if (lean < 0) -1f else 1f, 200) }, { eye.to(1.16f, 240) })
                delay(500); blink(); delay(450)
            }
            peekFrom(w - r * 0.15f, -24f)
            yard.roam.animateTo(yard.at(w + r * 1.4f, y), tween(260))
            yard.roam.snapTo(yard.at(-r * 1.4f, y))
            delay(700)
            peekFrom(r * 0.15f, 24f)
            together({ arc.to(1f, 160) }, { tilt.to(0f, 200) }, { eye.to(1f, 200) })
            goHome(yard)
            arc.to(0f, 220)
        },
        // Se pega al cristal para mirarte, resbala despacio y se despega.
        {
            val c = Offset(w / 2, yard.area.height * 0.4f)
            together({ yard.roam.animateTo(c - yard.home, tween(620, easing = FastOutSlowInEasing)) }, { scale.to(1.9f, 620) }, { spin.to(spin.value + 180f, 620) })
            together({ squash.to(0.24f, 90) }, { eye.to(1.14f, 90) })
            delay(650); blink(); delay(300)
            together(
                { yard.roam.animateTo(yard.at(w / 2, yard.area.height * 0.6f), tween(1_500, easing = LinearEasing)) },
                { squash.to(-0.12f, 1_500) }, { gx.to(-0.8f, 300); delay(300); gx.to(0.8f, 420); delay(250); gx.to(0f, 200) },
            )
            together({ scale.bounce(1f, 0.55f) }, { squash.bounce(0f) }, { eye.to(1f, 200) }, { goHome(yard) })
        },
        // Sin moverse de su sitio.
        { juggle() }, { satellite() },
        // Un descanso entre juegos.
        { lookAround() }, { stretch() },
    )
}
/** El guion de cada ánimo. Se corta en cuanto cambia y el siguiente parte de donde se quedó. */
private suspend fun Rig.act(mood: Mood, from: Mood?, yard: Yard?, look: () -> Offset?) {
    // Si la pillas jugando lejos de su sitio, vuelve corriendo.
    if (yard != null && mood != Mood.Playing && yard.roam.value != Offset.Zero) together(
        { yard.roam.animateTo(Offset.Zero, spring(dampingRatio = 0.75f, stiffness = 190f)) }, { settle(Pose(eye = 1.18f), 200) },
    )
    if (from == Mood.Sleep && mood != Mood.Sleep) wake()
    when (mood) {
        Mood.Idle -> {
            settle(Pose())
            loop(
                2_800L..5_500L, { lookAround() }, { stretch() }, { jump() }, { twirl() }, { curious(1f) }, { curious(-1f) }, { wave() }, { wink() },
                { gy.to(1f, 220); delay(700); gy.to(0f, 200); blink() }, // mira su bocadillo
                { juggle() }, { satellite() },
            )
        }
        Mood.Playing -> { settle(Pose()); if (yard != null) playTogether(yard) else loop(2_800L..5_500L, { jump() }, { twirl() }, { lookAround() }) }
        Mood.Bored -> {
            settle(Pose(openL = 0.62f, openR = 0.62f, gy = 0.15f), 600)
            loop(2_600L..4_800L, { yawn() }, { sigh() }, { nodOff() }, { rock() }, { gx.to(0.9f, 500); delay(1_100); gx.to(0f, 500) })
        }
        Mood.Sleep -> {
            settle(Pose(arc = -1f, tilt = 8f, squash = 0.05f, curve = 0.77f), 700)
            var side = 1f
            var n = 0
            while (true) {
                together({ breathe() }, { dreamStars() })
                delay(if (n < 6) 1_400 else 6_000)
                n++
                if (n % 3 != 0) continue
                when (Random.nextInt(3)) {
                    // Se da la vuelta.
                    0 -> { side = -side; together({ tilt.to(9f * side, 900) }, { squash.to(0.14f, 450); squash.to(0.05f, 450) }) }
                    // Sueña: se le escapan unos respingos.
                    1 -> { repeat(2) { together({ right.to(1.1f, 90) }, { left.to(0.94f, 90) }); together({ right.to(1f, 120) }, { left.to(1f, 120) }) } }
                    // Abre un ojo, comprueba que todo sigue ahí y vuelve a dormir.
                    else -> { peek.to(1f, 320); delay(700); peek.to(0f, 420) }
                }
            }
        }
        Mood.Proud -> {
            together({ settle(Pose(arc = 1f, scale = 1.04f)) }, { jump(0.4f, turns = 2) })
            loop(
                2_600L..5_000L, { jump(0.34f) },
                { for (s in listOf(1f, -1f, 1f, -1f)) tilt.to(10f * s, 260); tilt.bounce(0f) },
                { spin.to(spin.value + 180f, 640) },
                { arc.to(0f, 200); eye.to(1.1f, 160); delay(900); blink(); eye.to(1f, 160); arc.to(1f, 200) },
                { together({ up.to(1.2f, 260) }, { squash.to(-0.12f, 260) }); together({ up.bounce(1f) }, { squash.bounce(0f) }) },
            )
        }
        Mood.Inviting -> {
            settle(Pose(eye = 1.06f))
            loop(2_000L..4_200L, { pointDown() }, { leanIn() }, { jump(0.26f); jump(0.36f) }, { curious(1f) }, { curious(-1f) }, { wave() }, { wink() })
        }
        Mood.Reading -> {
            together({ settle(Pose(gy = 0.9f, eye = 1.04f), 200) })
            coroutineScope {
                // Los ojos van con el cursor…
                launch {
                    snapshotFlow(look).collectLatest { p ->
                        if (p == null) return@collectLatest
                        together({ gx.to(p.x, 150) }, { gy.to(p.y, 150) }, { tilt.to(p.x * 7f, 260) })
                        // …y, si te paras a medias, te mira un momento: «¿y…?».
                        delay(3_200)
                        together({ gx.to(0f, 220) }, { gy.to(-0.1f, 220) }, { eye.to(1.16f, 220) }); delay(900); blink()
                        together({ gx.to(p.x, 200) }, { gy.to(p.y, 200) }, { eye.to(1.04f, 200) })
                    }
                }
                // …y con cada letra da un botecito casi invisible.
                launch { snapshotFlow(look).drop(1).collectLatest { squash.to(0.05f, 50); squash.bounce(0f, 0.5f, 500f) } }
            }
        }
        Mood.Listening -> {
            settle(Pose(eye = 1.16f, squash = -0.04f), 200)
            loop(1_600L..3_000L, { tilt.to(7f, 200); tilt.bounce(0f) }, { curious(-1f) }, { together({ y.to(0.05f, 140) }, { squash.to(0.08f, 140) }); together({ y.bounce(0f) }, { squash.bounce(0f) }) })
        }
        Mood.Thinking -> {
            settle(Pose(gx = -0.7f, gy = -0.85f, openL = 0.86f, openR = 0.86f, curve = 0.63f, tilt = -5f), 220)
            var side = 1f
            while (true) {
                // La estrella da cuartos de vuelta detrás de los ojos, que buscan la respuesta arriba.
                together(
                    { spin.to(spin.value + 90f, 620) }, { gx.to(0.75f * side, 460) }, { tilt.to(6f * side, 520) },
                    { squash.to(0.08f, 240); squash.to(-0.05f, 300) },
                )
                if (Random.nextInt(3) == 0) together({ openL.to(0.45f, 140) }, { openR.to(0.45f, 140) }, { gy.to(-0.5f, 140) })
                delay(110)
                together({ openL.to(0.86f, 160) }, { openR.to(0.86f, 160) }, { gy.to(-0.85f, 160) })
                side = -side
            }
        }
        Mood.Found -> {
            // «¡Lo tengo!»: ojos enormes, salto con vuelta entera y a mirar lo que ha apuntado.
            settle(Pose(eye = 1.3f, squash = -0.1f, scale = 1.06f), 140)
            together({ arc.to(1f, 160) }, { jump(0.62f, turns = 4) })
            jump(0.24f)
            together({ arc.to(0f, 200) }, { gy.to(-0.9f, 220) }, { eye.to(1.08f, 200) })
            delay(700)
            together({ gy.to(0f, 220) }, { arc.to(1f, 260) }, { tilt.to(7f, 260) })
            delay(500)
            tilt.bounce(0f)
        }
        Mood.Puzzled -> {
            settle(Pose(gx = 0.3f, openL = 0.55f, openR = 1.2f, slant = 10f, tilt = 17f, curve = 0.77f), 260)
            delay(700)
            repeat(3) { x.to(0.12f, 90); x.to(-0.12f, 120) }
            x.bounce(0f)
        }
    }
}

/**
 * An: la estrella de Ango. No tiene más cara que los ojos; todo lo demás lo dice con su forma, que se
 * estira, se aplasta, se inclina, gira y mueve cada punta. Mira adonde tocas y se ríe si la tocas a ella.
 * Es decoración: no se anuncia al lector de pantalla.
 *
 * [look]: hacia dónde mira mientras lee (−1..1 en cada eje). [level]: el volumen de tu voz (0..1).
 * [cheer]: cada vez que cambia, da un salto de alegría.
 * [yard]: la pantalla por la que puede corretear cuando juega.
 */
@Composable
fun An(
    modifier: Modifier = Modifier, size: Dp = 64.dp, mood: Mood = Mood.Idle,
    look: () -> Offset? = { null }, level: () -> Float = { 0f }, cheer: Any? = null, yard: Yard? = null,
) {
    val cs = MaterialTheme.colorScheme
    // En tema oscuro el color principal ya es claro; en el claro se aclara un poco para que los ojos se vean.
    val colors = if (cs.primary.luminance() > 0.4f) listOf(cs.primary, cs.tertiary)
    else listOf(lerp(cs.primary, cs.primaryContainer, 0.62f), lerp(cs.tertiary, cs.tertiaryContainer, 0.62f))
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val rig = remember { Rig() }
    val pop = remember { Animatable(0f) }
    val forced by AnLife.forced.collectAsState()
    val now = forced ?: mood
    val lookNow by rememberUpdatedState(look)
    var before by remember { mutableStateOf<Mood?>(null) }
    var center by remember { mutableStateOf(Offset.Unspecified) }

    // Aparece brotando.
    LaunchedEffect(Unit) { pop.animateTo(1f, spring(dampingRatio = 0.5f, stiffness = 220f)) }
    LaunchedEffect(now) {
        val from = before
        before = now
        rig.act(now, from, yard) { lookNow() }
    }
    // Parpadea a ratos, haga lo que haga (dormida, no).
    LaunchedEffect(now == Mood.Sleep) {
        rig.lid.snapTo(1f)
        if (now == Mood.Sleep) return@LaunchedEffect
        while (true) {
            delay(Random.nextLong(2_600, 6_200))
            rig.blink()
            if (Random.nextInt(4) == 0) { delay(120); rig.blink() }
        }
    }
    // Echa un vistazo adonde acabas de tocar.
    val watches by rememberUpdatedState(now == Mood.Idle || now == Mood.Bored || now == Mood.Inviting || now == Mood.Proud)
    LaunchedEffect(Unit) {
        AnLife.touch.drop(1).collectLatest { t ->
            val c = center
            if (!watches || c == Offset.Unspecified) { rig.glance.to(0f, 120); return@collectLatest }
            val d = t.at - c
            val far = d.getDistance().coerceAtLeast(1f)
            val k = (far / 500f).coerceIn(0.45f, 1f)
            together({ rig.glanceX.to(d.x / far * k, 130) }, { rig.glanceY.to(d.y / far * k, 130) }, { rig.glance.to(1f, 130) })
            delay(900)
            rig.glance.to(0f, 260)
        }
    }

    var joy by remember { mutableStateOf<Job?>(null) }
    fun rejoice(turns: Int, high: Float) {
        joy?.cancel()
        joy = scope.launch {
            rig.joySquash.snapTo(0.3f)
            together(
                { rig.joyArc.to(1f, 90) }, { rig.joySquash.bounce(0f, 0.32f, 380f) },
                { rig.joyY.to(-high, 180, LinearOutSlowInEasing); rig.joyY.bounce(0f, 0.45f, 300f) },
                { rig.joySpin.to(90f * turns, 460, LinearOutSlowInEasing); rig.joySpin.snapTo(0f) },
            )
            delay(650)
            rig.joyArc.to(0f, 200)
        }
    }
    val firstCheer = remember { cheer }
    LaunchedEffect(cheer) { if (cheer != firstCheer) rejoice(4, 0.5f) }

    Canvas(
        modifier
            .size(size)
            .graphicsLayer { yard?.let { translationX = it.roam.value.x; translationY = it.roam.value.y } }
            .onGloballyPositioned { center = it.boundsInWindow().center }
            .graphicsLayer { } // en su propia capa: al moverse no obliga a redibujar lo de alrededor
            .clearAndSetSemantics { }
            // Jugando no estorba: el toque pasa a lo que haya debajo.
            .clickable(remember { MutableInteractionSource() }, indication = null, enabled = now != Mood.Playing) {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                rejoice(turns = Random.nextInt(0, 3), high = 0.3f)
            },
    ) { an(rig, pop.value, colors, level()) }
}

// ---------------------------------------------------------------- el dibujo

private fun DrawScope.an(g: Rig, pop: Float, colors: List<Color>, level: Float) {
    val s = size.minDimension
    val r = s * 0.35f * (0.4f + 0.6f * pop) * g.scale.value
    val c = Offset(s * 0.5f + g.x.value * r, s * 0.53f + (g.y.value + g.joyY.value) * r)
    val sq = g.squash.value + g.joySquash.value - 0.05f * level
    // Conserva el volumen: lo que pierde de alto lo gana de ancho.
    val sx = 1f + sq; val sy = 1f / (1f + sq)

    // El vaivén de los malabares, y por dónde va el satélite (detrás de ella la mitad de cada vuelta, y por delante más abajo, sin taparle los ojos).
    val toss = g.juggle.value
    val sway = sin(g.juggleAt.value * TURN) * toss
    val moon = g.moon.value
    val orbit = g.moonAt.value * TURN
    val base = s * 0.35f
    val satellite = {
        mini(Offset(c.x + cos(orbit) * base * 1.6f, c.y + sin(orbit) * base * (if (sin(orbit) < 0f) 0.46f else 0.78f)), base * (0.19f + 0.04f * sin(orbit)), orbit * 50f, moon, colors)
    }
    if (moon > 0f && sin(orbit) < 0f) satellite()

    // Halo suave detrás.
    drawCircle(Brush.radialGradient(listOf(colors.first().copy(alpha = 0.2f * pop.coerceIn(0f, 1f)), Color.Transparent), c, r * 1.9f), r * 1.9f, c)

    withTransform({
        rotate(g.tilt.value + 5f * sway, Offset(c.x, c.y + r * 0.6f))
        scale(sx, sy, Offset(c.x, c.y + r))
    }) {
        val pulse = 1f + 0.2f * level
        val star = star(
            c, r, g.curve.value,
            up = g.up.value * pulse, right = (g.right.value + 0.14f * sway.coerceAtLeast(0f)) * pulse,
            down = g.down.value * pulse, left = (g.left.value + 0.14f * (-sway).coerceAtLeast(0f)) * pulse,
        )
        val fill = Brush.linearGradient(colors, Offset(c.x - r, c.y - r), Offset(c.x + r, c.y + r))
        // Se gira la forma, no el color: así, al acabar una vuelta, no se nota ningún salto.
        star.transform(Matrix().apply { translate(c.x, c.y); rotateZ(g.spin.value + g.joySpin.value); translate(-c.x, -c.y) })
        drawPath(star, fill, alpha = pop.coerceIn(0f, 1f))
        // El borde del mismo color y redondeado ablanda las puntas.
        drawPath(star, fill, alpha = pop.coerceIn(0f, 1f), style = Stroke(r * 0.2f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        eyes(g, c, r, Offset(0.5f * sway + 0.95f * cos(orbit) * moon, 0.5f * sin(orbit) * moon))
    }

    if (moon > 0f && sin(orbit) >= 0f) satellite()
    if (toss > 0f) for (i in 0 until 3) {
        // Se cruzan en el aire: de izquierda a derecha y vuelta, un poco más bajo.
        val p = (g.juggleAt.value + i / 3f) % 1f * 2f
        val k = p % 1f
        val side = if (p < 1f) 1f else -1f
        val at = Offset(c.x + side * base * (-0.9f + 1.8f * k), c.y - base * (0.1f + 4f * (if (p < 1f) 1.5f else 1.2f) * k * (1f - k)))
        mini(at, base * 0.18f * toss, g.juggleAt.value * 215f + i * 40f, toss, colors)
    }
    val dream = g.dream.value
    if (dream > 0f) for (i in 0 until 3) {
        val k = dream * 1.6f - i * 0.3f
        if (k <= 0f || k >= 1f) continue
        val at = Offset(c.x + base * (0.7f + 0.42f * k + 0.1f * sin(k * 9f)), c.y - base * (0.6f + 1.1f * k))
        mini(at, base * (0.08f + 0.12f * k), k * 120f, sin(k * PI.toFloat()), colors)
    }
}

private const val TURN = 2f * PI.toFloat()

/** Una estrellita como ella, sin ojos. */
private fun DrawScope.mini(at: Offset, r: Float, spin: Float, alpha: Float, colors: List<Color>) {
    val shape = star(at, r, 0.69f, 1f, 1f, 1f, 1f)
    val fill = Brush.linearGradient(colors, Offset(at.x - r, at.y - r), Offset(at.x + r, at.y + r))
    rotate(spin, at) {
        drawPath(shape, fill, alpha = alpha.coerceIn(0f, 1f))
        drawPath(shape, fill, alpha = alpha.coerceIn(0f, 1f), style = Stroke(r * 0.2f, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

/** La estrella, con cada punta de su largo y curvas más o menos afiladas. */
private fun star(c: Offset, r: Float, k: Float, up: Float, right: Float, down: Float, left: Float) = Path().apply {
    val b = k * r
    moveTo(c.x, c.y - r * up)
    cubicTo(c.x, c.y - b, c.x + b, c.y, c.x + r * right, c.y)
    cubicTo(c.x + b, c.y, c.x, c.y + b, c.x, c.y + r * down)
    cubicTo(c.x, c.y + b, c.x - b, c.y, c.x - r * left, c.y)
    cubicTo(c.x - b, c.y, c.x, c.y - b, c.x, c.y - r * up)
    close()
}

private val Ink = Color(0xFF1A1B24)

/** [follow]: lo que se desvía la mirada por seguir a sus estrellitas. */
private fun DrawScope.eyes(g: Rig, c: Offset, r: Float, follow: Offset) {
    val k = g.glance.value
    val gx = (g.gx.value * (1 - k) + g.glanceX.value * k + follow.x).coerceIn(-1f, 1f)
    val gy = (g.gy.value * (1 - k) + g.glanceY.value * k + follow.y).coerceIn(-1f, 1f)
    val w = r * 0.129f * g.eye.value
    val h = r * 0.22f * g.eye.value
    val gap = r * 0.265f * (1f - 0.1f * abs(gx))
    val at = Offset(c.x + gx * r * 0.15f, c.y + gy * r * 0.14f)
    for (side in listOf(-1f, 1f)) {
        // El toque la hace sonreír; dormida, puede entreabrir el izquierdo.
        var arc = g.arc.value
        if (g.joyArc.value > 0f) arc += (1f - arc) * g.joyArc.value
        val peek = if (side < 0) g.peek.value else 0f
        arc *= 1f - peek
        val open = (if (side < 0) g.openL.value else g.openR.value) * g.lid.value * (if (peek > 0f) 1f - 0.45f * peek else 1f)
        // El ojo al que mira se ve un pelín mayor que el otro.
        val near = 1f + 0.07f * gx * side
        val p = Offset(at.x + side * gap, at.y)
        val bend = abs(arc)
        rotate(g.slant.value * side, p) {
            if (bend < 0.5f) {
                val hh = (h * open * (1f - 1.7f * bend) * near).coerceAtLeast(r * 0.028f)
                val ww = w * near
                drawOval(Ink, Offset(p.x - ww, p.y - hh), Size(2 * ww, 2 * hh))
                if (hh > h * 0.45f) drawCircle(Color.White, ww * 0.41f, Offset(p.x - ww * 0.3f + gx * ww * 0.2f, p.y - hh * 0.42f + gy * hh * 0.12f))
            } else {
                // «^» o «‿», según el signo.
                val lift = h * 0.85f * (bend - 0.5f) * 2f * (if (arc > 0) -1f else 1f)
                val path = Path().apply {
                    moveTo(p.x - w * 1.2f, p.y - lift * 0.4f); quadraticTo(p.x, p.y + lift * 1.2f, p.x + w * 1.2f, p.y - lift * 0.4f)
                }
                drawPath(path, Ink, style = Stroke(r * 0.085f, cap = StrokeCap.Round))
            }
        }
    }
}
