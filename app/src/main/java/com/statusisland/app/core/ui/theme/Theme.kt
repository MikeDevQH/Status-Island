package com.statusisland.app.core.ui.theme

import android.app.Activity
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat

val StatusBg = Color(0xFF000000)
val StatusSurface = Color(0xFF0E0E10)
val StatusSurfaceElevated = Color(0xFF18181B)
val StatusPrimary = Color(0xFFFFFFFF)
val StatusSecondary = Color(0xFFE4E4E7)
val StatusTertiary = Color(0xFF22C55E)
val StatusWarning = Color(0xFFF59E0B)
val StatusError = Color(0xFFEF4444)
val StatusTextPrimary = Color(0xFFFFFFFF)
val StatusTextSecondary = Color(0xFFA1A1AA)

private val StatusTypography = Typography(
    headlineMedium = TextStyle(
        fontSize = 24.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.5).sp,
    ),
    titleLarge = TextStyle(
        fontSize = 18.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.3).sp,
    ),
    titleMedium = TextStyle(
        fontSize = 14.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.1).sp,
    ),
    bodyMedium = TextStyle(
        fontSize = 13.sp,
        lineHeight = 19.sp,
    ),
    labelMedium = TextStyle(
        fontSize = 11.sp,
        fontWeight = FontWeight.Medium,
    ),
)

@Composable
fun StatusTheme(
    accentColor: Color = StatusPrimary,
    content: @Composable () -> Unit,
) {
    val visiblePrimary = ensureVisibleOn(accentColor, StatusSurface, minRatio = 3.2f)
    val onPrimary = contrastOn(visiblePrimary)
    val primaryContainer = lerp(StatusSurfaceElevated, visiblePrimary, 0.24f)
    val onPrimaryContainer = contrastOn(primaryContainer)

    val colorScheme = darkColorScheme(
        primary = visiblePrimary,
        onPrimary = onPrimary,
        primaryContainer = primaryContainer,
        onPrimaryContainer = onPrimaryContainer,
        secondary = visiblePrimary,
        onSecondary = onPrimary,
        secondaryContainer = lerp(StatusSurface, visiblePrimary, 0.20f),
        onSecondaryContainer = StatusTextPrimary,
        tertiary = StatusTertiary,
        onTertiary = Color(0xFF042611),
        background = StatusBg,
        onBackground = StatusTextPrimary,
        surface = StatusSurface,
        onSurface = StatusTextPrimary,
        surfaceVariant = StatusSurfaceElevated,
        onSurfaceVariant = StatusTextSecondary,
        outline = Color(0xFF27272A),
        outlineVariant = Color(0xFF18181B),
        error = StatusError,
    )

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = false
                isAppearanceLightNavigationBars = false
            }
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = StatusTypography,
        content = content,
    )
}
