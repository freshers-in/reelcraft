package com.reelcraft.photoreel.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

private val BrandPurple = Color(0xFF6C3BFF)
private val BrandPink = Color(0xFFFF4D8D)

private val LightColors: ColorScheme = lightColorScheme(
    primary = BrandPurple,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE7DEFF),
    onPrimaryContainer = Color(0xFF21005E),
    secondary = BrandPink,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFFFD9E2),
    onSecondaryContainer = Color(0xFF3E001D),
    background = Color(0xFFFCF8FF),
    surface = Color(0xFFFCF8FF),
)

private val DarkColors: ColorScheme = darkColorScheme(
    primary = Color(0xFFCBBEFF),
    onPrimary = Color(0xFF370096),
    primaryContainer = Color(0xFF5020D6),
    onPrimaryContainer = Color(0xFFE7DEFF),
    secondary = Color(0xFFFFB1C8),
    onSecondary = Color(0xFF650033),
    secondaryContainer = Color(0xFF8E004A),
    onSecondaryContainer = Color(0xFFFFD9E2),
    background = Color(0xFF141218),
    surface = Color(0xFF141218),
)

/** Brand colours for the share buttons. */
object ShareBrandColors {
    val Instagram = Color(0xFFE1306C)
    val YouTube = Color(0xFFFF0000)
    val Facebook = Color(0xFF1877F2)
}

@Composable
fun PhotoReelTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = true,
    content: @Composable () -> Unit,
) {
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> DarkColors
        else -> LightColors
    }
    MaterialTheme(colorScheme = colorScheme, content = content)
}
