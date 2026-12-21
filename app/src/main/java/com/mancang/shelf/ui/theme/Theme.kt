package com.mancang.shelf.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// 漫藏配色：暖橙主色 + 纸张感的暖白背景；深色模式用低饱和的暖棕底，夜间阅读不刺眼。
private val LightColors = lightColorScheme(
    primary = Color(0xFFB4531F),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFFFDBC8),
    onPrimaryContainer = Color(0xFF3A1300),
    secondary = Color(0xFF74594A),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFFBDDCB),
    onSecondaryContainer = Color(0xFF2B170B),
    tertiary = Color(0xFF2F6558),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFB3ECDA),
    onTertiaryContainer = Color(0xFF002019),
    background = Color(0xFFFFF8F4),
    onBackground = Color(0xFF221A15),
    surface = Color(0xFFFFF8F4),
    onSurface = Color(0xFF221A15),
    surfaceVariant = Color(0xFFF2DFD4),
    onSurfaceVariant = Color(0xFF51443C),
    outline = Color(0xFF847369),
    outlineVariant = Color(0xFFD6C3B8),
    error = Color(0xFFBA1A1A),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFFFFB68E),
    onPrimary = Color(0xFF5B2000),
    primaryContainer = Color(0xFF81390F),
    onPrimaryContainer = Color(0xFFFFDBC8),
    secondary = Color(0xFFE3BFAE),
    onSecondary = Color(0xFF422B1E),
    secondaryContainer = Color(0xFF5A4133),
    onSecondaryContainer = Color(0xFFFFDBC8),
    tertiary = Color(0xFF97D1BF),
    onTertiary = Color(0xFF00382E),
    tertiaryContainer = Color(0xFF145044),
    onTertiaryContainer = Color(0xFFB3ECDA),
    background = Color(0xFF1A120D),
    onBackground = Color(0xFFF0DFD6),
    surface = Color(0xFF1A120D),
    onSurface = Color(0xFFF0DFD6),
    surfaceVariant = Color(0xFF51443C),
    onSurfaceVariant = Color(0xFFD6C3B8),
    outline = Color(0xFF9F8D82),
    outlineVariant = Color(0xFF51443C),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
)

@Composable
fun ManCangTheme(darkTheme: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        content = content,
    )
}