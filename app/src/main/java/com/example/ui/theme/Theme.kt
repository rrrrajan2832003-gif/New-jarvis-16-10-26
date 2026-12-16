package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val JarvisDarkColorScheme = darkColorScheme(
    primary = JarvisCyan,
    onPrimary = JarvisVoidBlack,
    primaryContainer = JarvisHudSurfaceElevated,
    onPrimaryContainer = JarvisCyanSoft,
    secondary = JarvisCobalt,
    onSecondary = JarvisTextPrimary,
    secondaryContainer = JarvisHudSurface,
    onSecondaryContainer = JarvisTextPrimary,
    tertiary = JarvisEmerald,
    onTertiary = JarvisVoidBlack,
    background = JarvisVoidBlack,
    onBackground = JarvisTextPrimary,
    surface = JarvisDeepNavy,
    onSurface = JarvisTextPrimary,
    surfaceVariant = JarvisHudSurface,
    onSurfaceVariant = JarvisTextSecondary,
    outline = JarvisHudBorder,
    outlineVariant = JarvisHudBorder.copy(alpha = 0.5f),
    error = JarvisCrimson,
    onError = JarvisTextPrimary,
    errorContainer = JarvisCrimson.copy(alpha = 0.16f),
    onErrorContainer = JarvisCrimson
)

private val JarvisShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun JarvisTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = JarvisDarkColorScheme,
        typography = JarvisTypography,
        shapes = JarvisShapes,
        content = content
    )
}
