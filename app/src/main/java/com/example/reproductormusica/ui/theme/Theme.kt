package com.example.reproductormusica.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.example.reproductormusica.utils.AlbumCoverPalette

@Composable
fun ReproductorMusicaTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    greenAccent: Boolean = true,
    coverPalette: AlbumCoverPalette? = null,
    content: @Composable () -> Unit
) {
    val defaultPrimary = when {
        darkTheme && greenAccent -> LightGreenPrimary
        darkTheme -> LightPurpleSecondary
        greenAccent -> Color(0xFF26734D)
        else -> Color(0xFF6750A4)
    }
    val defaultSecondary = when {
        darkTheme && greenAccent -> LightPurpleSecondary
        darkTheme -> LightGreenPrimary
        greenAccent -> Color(0xFF6750A4)
        else -> Color(0xFF26734D)
    }
    val primary = coverPalette?.primary ?: defaultPrimary
    val secondary = coverPalette?.secondary ?: defaultSecondary
    val onPrimary = if (primary.luminance() > 0.48f) Color(0xFF101014) else Color.White
    val onSecondary = if (secondary.luminance() > 0.48f) Color(0xFF101014) else Color.White
    val colorScheme = if (darkTheme) {
        darkColorScheme(
            primary = primary,
            onPrimary = onPrimary,
            secondary = secondary,
            onSecondary = onSecondary,
            tertiary = LightPurpleTertiary,
            background = DeepBlack,
            onBackground = TextPrimaryDark,
            surface = SurfaceDark,
            onSurface = TextPrimaryDark,
            surfaceVariant = SurfaceVariantDark,
            onSurfaceVariant = TextSecondaryDark,
            error = ErrorRed
        )
    } else {
        lightColorScheme(
            primary = primary,
            onPrimary = onPrimary,
            secondary = secondary,
            onSecondary = onSecondary,
            tertiary = LightPurpleTertiary,
            background = SurfaceLight,
            onBackground = TextPrimaryLight,
            surface = SurfaceLight,
            onSurface = TextPrimaryLight,
            surfaceVariant = SurfaceVariantLight,
            onSurfaceVariant = TextSecondaryLight,
            error = ErrorRed
        )
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography(),
        content = content
    )
}
