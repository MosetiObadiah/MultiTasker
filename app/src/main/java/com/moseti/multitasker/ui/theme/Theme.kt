package com.moseti.multitasker.ui.theme

import android.app.Activity
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

/**
 * Design direction: a focused-work timer, not a generic "blue Material app."
 * Palette is warm amber/terracotta (the "mango" in multimango) against a deep
 * charcoal — evokes warmth and energy without the default Material-blue look.
 * Signature element: the circular countdown ring is the one bold, saturated
 * shape on an otherwise quiet, low-chroma surface.
 */

// Light theme
private val MangoAmber = Color(0xFFE08A3C)      // primary — warm mango/terracotta
private val MangoAmberDark = Color(0xFF8A4A14)
private val DeepCharcoal = Color(0xFF1C1B1A)
private val SoftCream = Color(0xFFFAF6F0)
private val SageGreen = Color(0xFF5C7A5E)        // secondary — calm complement, used for "completed"
private val ClayRed = Color(0xFFB3413A)          // error/stop

private val LightColors = lightColorScheme(
    primary = MangoAmber,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFFDCB8),
    onPrimaryContainer = MangoAmberDark,
    secondary = SageGreen,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFDCEADD),
    onSecondaryContainer = Color(0xFF1F3320),
    error = ClayRed,
    onError = Color.White,
    background = SoftCream,
    onBackground = DeepCharcoal,
    surface = Color.White,
    onSurface = DeepCharcoal,
    surfaceVariant = Color(0xFFF0E9DF),
    onSurfaceVariant = Color(0xFF534A3F),
    outline = Color(0xFFD8CCBC),
    surfaceContainer = Color(0xFFF5EFE6),
    surfaceContainerHigh = Color(0xFFF0E9DF),
    surfaceContainerLow = Color(0xFFFAF6F0)
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFFFFB877),
    onPrimary = Color(0xFF4A2800),
    primaryContainer = MangoAmberDark,
    onPrimaryContainer = Color(0xFFFFDCB8),
    secondary = Color(0xFFA8C6A8),
    onSecondary = Color(0xFF1F3320),
    secondaryContainer = Color(0xFF324834),
    onSecondaryContainer = Color(0xFFDCEADD),
    error = Color(0xFFFFB4AA),
    onError = Color(0xFF690500),
    background = Color(0xFF15130F),
    onBackground = Color(0xFFEAE2D8),
    surface = Color(0xFF1F1C17),
    onSurface = Color(0xFFEAE2D8),
    surfaceVariant = Color(0xFF2B2620),
    onSurfaceVariant = Color(0xFFCDC2B3),
    outline = Color(0xFF4A4338),
    surfaceContainer = Color(0xFF252019),
    surfaceContainerHigh = Color(0xFF2B2620),
    surfaceContainerLow = Color(0xFF1A1712)
)

@Composable
fun MultiTaskerTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = false, // off by default — this app has an intentional palette
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        darkTheme -> DarkColors
        else -> LightColors
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as Activity).window
            WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = !darkTheme
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = MultiTaskerTypography,
        content = content
    )
}