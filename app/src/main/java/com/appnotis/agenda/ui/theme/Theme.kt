package com.appnotis.agenda.ui.theme

import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import kotlinx.coroutines.flow.map
import android.graphics.Typeface
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Typography
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * Colores de la app. Los neutros y el color principal salen del tema del sistema
 * (Material You: fondo de pantalla, claro/oscuro). El degradado Gemini se reserva
 * para lo que hace la IA, igual que en las apps de Google.
 */
object Nx {
    // ---- Acentos: tonos del tema (nada de arcoíris; homogéneo y neutro) ----
    val Blue: Color @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.primary
    val Violet: Color @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.tertiary
    val Pink: Color @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.tertiary
    val Teal: Color @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.secondary
    /** Degradado de acento (destellos, titulares). */
    val gemini: List<Color> @Composable @ReadOnlyComposable get() = listOf(MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.tertiary)
    /** Reflejo plateado que recorre los bordes: neutro, con un toque del acento. */
    val geminiLoop: List<Color> @Composable @ReadOnlyComposable get() {
        val cs = MaterialTheme.colorScheme
        val sheen = if (isDark) Color.White.copy(alpha = 0.85f) else Color.White
        val base = cs.outlineVariant.copy(alpha = 0.35f)
        return listOf(base, cs.primary.copy(alpha = 0.55f), sheen, cs.tertiary.copy(alpha = 0.45f), base, base, base)
    }
    @Composable fun geminiBrush() = Brush.linearGradient(gemini)

    private val scheme: ColorScheme @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme

    val isDark: Boolean @Composable @ReadOnlyComposable get() = scheme.surface.luminance() < 0.5f

    // ---- Del tema del sistema ----
    /** Fondo de página: gris liso en claro (como la app de Claude), superficie en oscuro. */
    val Bg: Color @Composable @ReadOnlyComposable get() = if (isDark) scheme.surface else scheme.surfaceContainer
    /** Tarjeta: blanca en claro, un tono por encima en oscuro. */
    val Card: Color @Composable @ReadOnlyComposable get() = if (isDark) scheme.surfaceContainer else scheme.surfaceContainerLowest
    val Text: Color @Composable @ReadOnlyComposable get() = scheme.onSurface
    val TextDim: Color @Composable @ReadOnlyComposable get() = scheme.onSurfaceVariant
    val TextFaint: Color @Composable @ReadOnlyComposable get() = scheme.onSurfaceVariant.copy(alpha = 0.72f)
    /** Tinta para velos y bordes translúcidos (blanco en oscuro, negro en claro). */
    val Ink: Color @Composable @ReadOnlyComposable get() = scheme.onSurface
    // Tarjetas planas: color liso y borde fino, sin cristal, degradados ni brillos.
    val Glass: Color @Composable @ReadOnlyComposable get() = Card
    val GlassHi: Color @Composable @ReadOnlyComposable get() = Card
    val RimTop: Color @Composable @ReadOnlyComposable get() = scheme.outlineVariant.copy(alpha = if (isDark) 0.5f else 0.7f)
    val RimBottom: Color @Composable @ReadOnlyComposable get() = RimTop
    val Stroke: Color @Composable @ReadOnlyComposable get() = scheme.outlineVariant.copy(alpha = 0.55f)
    /** Superficie casi opaca para cosas que flotan (barra, píldoras, tarjeta sobre otras apps). */
    val Float: Color @Composable @ReadOnlyComposable get() = Card

    val SoftBlue: Color @Composable @ReadOnlyComposable get() = scheme.primary
    val OnAccent: Color @Composable @ReadOnlyComposable get() = scheme.onPrimary
    val AccentContainer: Color @Composable @ReadOnlyComposable get() = scheme.primaryContainer
    val OnAccentContainer: Color @Composable @ReadOnlyComposable get() = scheme.onPrimaryContainer
    val Tertiary: Color @Composable @ReadOnlyComposable get() = scheme.tertiary
    val Green: Color @Composable @ReadOnlyComposable get() = if (isDark) Color(0xFF81C995) else Color(0xFF188038)
    val OnGreen: Color @Composable @ReadOnlyComposable get() = if (isDark) Color(0xFF0B2A14) else Color.White
    val Amber: Color @Composable @ReadOnlyComposable get() = if (isDark) Color(0xFFFDD663) else Color(0xFFB06000)
}

private fun systemFamily(name: String): FontFamily? = runCatching {
    val tf = Typeface.create(name, Typeface.NORMAL)
    if (tf == Typeface.DEFAULT) null else FontFamily(tf)
}.getOrNull()

// En un Pixel existen las familias de sistema "google-sans" / "google-sans-text".
private val Display = systemFamily("google-sans-flex") ?: systemFamily("google-sans") ?: FontFamily.SansSerif
private val Body = systemFamily("google-sans-text") ?: systemFamily("google-sans") ?: FontFamily.SansSerif

private val typography = Typography(
    displaySmall = TextStyle(fontFamily = Display, fontWeight = FontWeight.Bold, fontSize = 34.sp, lineHeight = 40.sp, letterSpacing = (-0.5).sp),
    headlineMedium = TextStyle(fontFamily = Display, fontWeight = FontWeight.SemiBold, fontSize = 28.sp, lineHeight = 34.sp),
    headlineSmall = TextStyle(fontFamily = Display, fontWeight = FontWeight.Medium, fontSize = 24.sp, lineHeight = 30.sp),
    titleLarge = TextStyle(fontFamily = Display, fontWeight = FontWeight.Medium, fontSize = 20.sp, lineHeight = 26.sp),
    titleMedium = TextStyle(fontFamily = Display, fontWeight = FontWeight.Medium, fontSize = 16.sp, lineHeight = 22.sp),
    titleSmall = TextStyle(fontFamily = Display, fontWeight = FontWeight.Medium, fontSize = 14.sp, lineHeight = 20.sp),
    bodyLarge = TextStyle(fontFamily = Body, fontSize = 16.sp, lineHeight = 22.sp),
    bodyMedium = TextStyle(fontFamily = Body, fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = TextStyle(fontFamily = Body, fontSize = 12.sp, lineHeight = 16.sp),
    labelLarge = TextStyle(fontFamily = Display, fontWeight = FontWeight.Medium, fontSize = 14.sp),
    labelMedium = TextStyle(fontFamily = Body, fontWeight = FontWeight.Medium, fontSize = 12.sp, letterSpacing = 0.4.sp),
    labelSmall = TextStyle(fontFamily = Body, fontWeight = FontWeight.Medium, fontSize = 11.sp, letterSpacing = 0.8.sp),
)

/** Tema Material You (colores del fondo de pantalla) + movimiento Expressive. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AppNotisTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    val ctx = LocalContext.current
    val palette by com.appnotis.agenda.AppNotisApp.store.state
        .map { Palette.of(it.settings.themeColor) }
        .collectAsState(Palette.of(com.appnotis.agenda.AppNotisApp.store.current.settings.themeColor))
    val scheme = (if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)).withPalette(palette, dark)
    MaterialExpressiveTheme(
        colorScheme = scheme,
        motionScheme = MotionScheme.expressive(),
        typography = typography,
        content = content,
    )
}
