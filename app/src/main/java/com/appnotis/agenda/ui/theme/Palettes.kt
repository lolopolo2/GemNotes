package com.appnotis.agenda.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp

/**
 * Paletas de acento elegibles en Ajustes. "Sistema" usa Material You tal cual; el resto
 * conserva los neutros del sistema y cambia los acentos, con su versión clara y oscura.
 */
enum class Palette(val key: String, val label: String, val swatch: Color) {
    SYSTEM("system", "Sistema", Color(0xFF8E9099)),
    BLUE("azul", "Azul", Color(0xFF2F6FED)),
    LAVENDER("lavanda", "Lavanda", Color(0xFF7C5FD3)),
    GREEN("verde", "Verde", Color(0xFF2E8B60)),
    PINK("rosa", "Rosa", Color(0xFFC44A83)),
    AMBER("ambar", "Ámbar", Color(0xFFC77A16));

    companion object {
        fun of(key: String?) = entries.firstOrNull { it.key == key } ?: BLUE
    }
}

private data class Accent(
    val primary: Color, val onPrimary: Color, val pc: Color, val onPc: Color,
    val tertiary: Color, val onTertiary: Color, val tc: Color, val onTc: Color,
)

private fun accent(p: Palette, dark: Boolean): Accent? = when (p) {
    Palette.SYSTEM -> null
    Palette.BLUE -> if (!dark) Accent(Color(0xFF1F5BD8), Color.White, Color(0xFFDAE2FF), Color(0xFF001849), Color(0xFF7457C4), Color.White, Color(0xFFEBDDFF), Color(0xFF2A0A59))
    else Accent(Color(0xFFB1C5FF), Color(0xFF002C71), Color(0xFF0B47B0), Color(0xFFDAE2FF), Color(0xFFD3BBFF), Color(0xFF3F1D86), Color(0xFF5B3BA6), Color(0xFFEBDDFF))
    Palette.LAVENDER -> if (!dark) Accent(Color(0xFF6A4FB6), Color.White, Color(0xFFE9DDFF), Color(0xFF23005B), Color(0xFF9A4A7E), Color.White, Color(0xFFFFD8EE), Color(0xFF3B0A2D))
    else Accent(Color(0xFFD0BCFF), Color(0xFF3A1A85), Color(0xFF51369C), Color(0xFFE9DDFF), Color(0xFFFFAEDD), Color(0xFF5E1A4C), Color(0xFF7B3364), Color(0xFFFFD8EE))
    Palette.GREEN -> if (!dark) Accent(Color(0xFF2E6B4F), Color.White, Color(0xFFB1F1CE), Color(0xFF002114), Color(0xFF3C6472), Color.White, Color(0xFFC0E9FA), Color(0xFF001F28))
    else Accent(Color(0xFF95D5B2), Color(0xFF003824), Color(0xFF125138), Color(0xFFB1F1CE), Color(0xFFA4CDDD), Color(0xFF053542), Color(0xFF234C59), Color(0xFFC0E9FA))
    Palette.PINK -> if (!dark) Accent(Color(0xFFA23C6E), Color.White, Color(0xFFFFD8E7), Color(0xFF3D0024), Color(0xFF7D5734), Color.White, Color(0xFFFFDCBE), Color(0xFF2D1600))
    else Accent(Color(0xFFFFB0CE), Color(0xFF600F3E), Color(0xFF822555), Color(0xFFFFD8E7), Color(0xFFEFBE95), Color(0xFF472A0B), Color(0xFF62401F), Color(0xFFFFDCBE))
    Palette.AMBER -> if (!dark) Accent(Color(0xFF8A5100), Color.White, Color(0xFFFFDCBD), Color(0xFF2C1600), Color(0xFF5B6300), Color.White, Color(0xFFDFEA8A), Color(0xFF1A1D00))
    else Accent(Color(0xFFFFB86F), Color(0xFF4A2800), Color(0xFF693C00), Color(0xFFFFDCBD), Color(0xFFC3CE70), Color(0xFF2F3300), Color(0xFF444B00), Color(0xFFDFEA8A))
}

/** Aplica la paleta sobre el esquema dinámico del sistema (y tiñe un poco los neutros). */
fun ColorScheme.withPalette(p: Palette, dark: Boolean): ColorScheme {
    val a = accent(p, dark) ?: return this
    val tint = a.pc
    val k = if (dark) 0.06f else 0.10f
    fun t(c: Color, amount: Float = k) = lerp(c, tint, amount)
    return copy(
        primary = a.primary, onPrimary = a.onPrimary,
        primaryContainer = a.pc, onPrimaryContainer = a.onPc,
        inversePrimary = if (dark) a.pc else a.primary.copy(alpha = 1f),
        secondary = lerp(a.primary, onSurfaceVariant, 0.45f), onSecondary = a.onPrimary,
        secondaryContainer = lerp(a.pc, surfaceVariant, 0.45f), onSecondaryContainer = a.onPc,
        tertiary = a.tertiary, onTertiary = a.onTertiary,
        tertiaryContainer = a.tc, onTertiaryContainer = a.onTc,
        surfaceTint = a.primary,
        surface = t(surface), background = t(background),
        surfaceContainerLowest = t(surfaceContainerLowest, k * 0.5f),
        surfaceContainerLow = t(surfaceContainerLow),
        surfaceContainer = t(surfaceContainer),
        surfaceContainerHigh = t(surfaceContainerHigh),
        surfaceContainerHighest = t(surfaceContainerHighest),
        surfaceVariant = t(surfaceVariant),
    )
}
