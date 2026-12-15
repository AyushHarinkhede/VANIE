package com.vanie.ai.ui.theme

import android.app.Activity
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

private val VanieDarkColorScheme = darkColorScheme(
    primary = VanieVioletCore,
    onPrimary = Color.White,
    primaryContainer = VanieIndigoGlass,
    onPrimaryContainer = VanieTextPrimary,
    secondary = VaniePeriwinkleStart,
    onSecondary = Color.White,
    secondaryContainer = VanieObsidian,
    onSecondaryContainer = VanieTextSecondary,
    tertiary = VanieNeonViolet,
    onTertiary = Color.White,
    background = VanieVoidBlack,
    onBackground = VanieTextPrimary,
    surface = VanieObsidian,
    onSurface = VanieTextPrimary,
    surfaceVariant = VanieInputSurface,
    onSurfaceVariant = VanieTextMuted,
    outline = VanieBorderSubtle
)

@Composable
fun VANIETheme(
    content: @Composable () -> Unit
) {
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val activity = view.context as? Activity
            activity?.window?.let { window ->
                window.statusBarColor = Color.Transparent.toArgb()
                window.navigationBarColor = Color.Transparent.toArgb()
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = false
                controller.isAppearanceLightNavigationBars = false
            }
        }
    }

    MaterialTheme(
        colorScheme = VanieDarkColorScheme,
        typography = Typography,
        content = content
    )
}
