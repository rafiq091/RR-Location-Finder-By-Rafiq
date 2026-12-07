package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val TacticalColorScheme = darkColorScheme(
    primary = TacticalEmerald,
    onPrimary = TacticalEmeraldOnPrimary,
    primaryContainer = TacticalEmeraldDark,
    onPrimaryContainer = TacticalEmeraldBright,
    secondary = TacticalAmber,
    onSecondary = TacticalAmberOnSecondary,
    secondaryContainer = TacticalAmberDark,
    onSecondaryContainer = TacticalAmberBright,
    tertiary = TacticalCyan,
    onTertiary = TacticalSlate950,
    background = TacticalSlate900,
    onBackground = TacticalWhite,
    surface = TacticalSlate800,
    onSurface = TacticalWhite,
    surfaceVariant = TacticalSlate700,
    onSurfaceVariant = TacticalSlate400,
    surfaceContainerLowest = TacticalSlate950,
    surfaceContainerLow = TacticalSlate900,
    surfaceContainer = TacticalSlate800,
    surfaceContainerHigh = ColorTokens.Slate750,
    outline = TacticalSlate700,
    outlineVariant = TacticalSlate600,
    error = TacticalRed,
    onError = TacticalWhite,
    errorContainer = TacticalRedDark,
    onErrorContainer = TacticalRed
)

private object ColorTokens {
    val Slate750 = androidx.compose.ui.graphics.Color(0xFF273549)
}

val TacticalShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

@Composable
fun SigLinkTacTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = TacticalColorScheme,
        typography = TacticalTypography,
        shapes = TacticalShapes,
        content = content
    )
}
