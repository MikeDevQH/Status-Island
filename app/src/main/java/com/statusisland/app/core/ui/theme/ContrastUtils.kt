package com.statusisland.app.core.ui.theme

import androidx.annotation.StringRes
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import com.statusisland.app.R
import kotlin.math.max
import kotlin.math.min

/**
 * Curated harmonious color themes guaranteed to maintain crisp legibility.
 */
data class IslandThemePreset(
    @param:StringRes val nameRes: Int,
    val backgroundArgb: Long,
    val accentArgb: Long,
)

val CuratedThemePresets: List<IslandThemePreset> = listOf(
    IslandThemePreset(R.string.theme_preset_monochrome, 0xFF000000L, 0xFFFFFFFFL),
    IslandThemePreset(R.string.theme_preset_obsidian, 0xFF07080BL, 0xFF7C5CFFL),
    IslandThemePreset(R.string.theme_preset_cobalt, 0xFF090D16L, 0xFF60A5FAL),
    IslandThemePreset(R.string.theme_preset_emerald, 0xFF07110CL, 0xFF4ADE80L),
    IslandThemePreset(R.string.theme_preset_amber, 0xFF100C07L, 0xFFFBBF24L),
    IslandThemePreset(R.string.theme_preset_titanium, 0xFF121418L, 0xFFE2E8F0L),
    IslandThemePreset(R.string.theme_preset_light, 0xFFF1F5F9L, 0xFF0F172AL),
)

/**
 * Computes crisp dark or light foreground ink for any background surface.
 */
fun contrastOn(background: Color): Color {
    val opaque = background.copy(alpha = 1f)
    return if (opaque.luminance() > 0.36f) Color(0xFF0B0E14) else Color(0xFFF8FAFC)
}

/**
 * WCAG contrast ratio between two opaque colors.
 */
fun contrastRatio(a: Color, b: Color): Float {
    val l1 = a.copy(alpha = 1f).luminance() + 0.05f
    val l2 = b.copy(alpha = 1f).luminance() + 0.05f
    return max(l1, l2) / min(l1, l2)
}

/**
 * Harmonizes and adjusts an accent color so icons/text drawn on [surface] always pass
 * strong contrast regardless of what background/accent combination the user picks.
 */
fun ensureVisibleOn(accent: Color, surface: Color, minRatio: Float = 4.0f): Color {
    val opaqueAccent = accent.copy(alpha = 1f)
    val opaqueSurface = surface.copy(alpha = 1f)
    if (contrastRatio(opaqueAccent, opaqueSurface) >= minRatio) return opaqueAccent

    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(opaqueAccent.toArgb(), hsv)
    val surfaceIsLight = opaqueSurface.luminance() > 0.36f

    // Iteratively step luminance away from surface while preserving hue harmony
    var best = opaqueAccent
    for (step in 1..6) {
        val candidateV = if (surfaceIsLight) {
            (hsv[2] * (1f - step * 0.14f)).coerceIn(0.10f, 0.50f)
        } else {
            (hsv[2] + step * 0.14f).coerceIn(0.60f, 1.0f)
        }
        val candidateS = if (surfaceIsLight) {
            hsv[1].coerceAtLeast(if (hsv[1] > 0.08f) 0.55f else 0f)
        } else {
            (hsv[1] * (1f - step * 0.08f)).coerceAtLeast(if (hsv[1] > 0.08f) 0.35f else 0f)
        }
        val candidate = Color(android.graphics.Color.HSVToColor(255, floatArrayOf(hsv[0], candidateS, candidateV)))
        best = candidate
        if (contrastRatio(candidate, opaqueSurface) >= minRatio) {
            return candidate
        }
    }
    return if (contrastRatio(best, opaqueSurface) >= 3.0f) best else contrastOn(opaqueSurface)
}

@Immutable
data class IslandColors(
    val background: Color = Color(0xFF000000),
    val surfaceSecondary: Color = Color(0xFF141416),
    val onSurface: Color = Color(0xFFFFFFFF),
    val onSurfaceMuted: Color = Color(0xFFFFFFFF).copy(alpha = 0.68f),
    val onSurfaceSubtle: Color = Color(0xFFFFFFFF).copy(alpha = 0.40f),
    val chipBackground: Color = Color.White.copy(alpha = 0.10f),
    val borderColor: Color = Color.White.copy(alpha = 0.12f),
    val accent: Color = Color(0xFFFFFFFF),
    val accentOnSurface: Color = Color(0xFFFFFFFF),
    val onAccent: Color = Color(0xFF0B0E14),
    val isLightSurface: Boolean = false,
)

val LocalIslandColors = staticCompositionLocalOf { IslandColors() }

fun buildIslandColors(background: Color, accent: Color): IslandColors {
    val opaqueBg = background.copy(alpha = 1f)
    val isLightBg = opaqueBg.luminance() > 0.36f
    val onSurface = contrastOn(opaqueBg)
    val visibleAccent = ensureVisibleOn(accent, opaqueBg, minRatio = 4.0f)
    val chipBg = if (isLightBg) {
        Color.Black.copy(alpha = 0.075f)
    } else {
        Color.White.copy(alpha = 0.11f)
    }
    val secondarySurface = if (isLightBg) {
        lerp(opaqueBg, Color(0xFF0F172A), 0.06f)
    } else {
        lerp(opaqueBg, Color.White, 0.06f)
    }
    val border = if (isLightBg) {
        Color.Black.copy(alpha = 0.10f)
    } else {
        Color.White.copy(alpha = 0.11f)
    }
    return IslandColors(
        background = background,
        surfaceSecondary = secondarySurface,
        onSurface = onSurface,
        onSurfaceMuted = onSurface.copy(alpha = if (isLightBg) 0.72f else 0.66f),
        onSurfaceSubtle = onSurface.copy(alpha = if (isLightBg) 0.48f else 0.38f),
        chipBackground = chipBg,
        borderColor = border,
        accent = accent,
        accentOnSurface = visibleAccent,
        onAccent = contrastOn(accent),
        isLightSurface = isLightBg,
    )
}
