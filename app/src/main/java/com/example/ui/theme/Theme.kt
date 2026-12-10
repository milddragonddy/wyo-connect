package com.example.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

private val DarkColorScheme = darkColorScheme(
    primary = CyanPulse,
    onPrimary = Color(0xFF002430),
    primaryContainer = Color(0xFF0B3B59),
    onPrimaryContainer = CyanGlow,
    secondary = InfoSky,
    onSecondary = Color(0xFF002236),
    secondaryContainer = SlateSurfaceElevated,
    onSecondaryContainer = Color(0xFFD6EEFF),
    tertiary = SignalOnlineEmerald,
    onTertiary = Color(0xFF00291B),
    background = MidnightNavy,
    onBackground = Color(0xFFEAF2FA),
    surface = SlateSurface,
    onSurface = Color(0xFFEAF2FA),
    surfaceVariant = SlateSurfaceElevated,
    onSurfaceVariant = Color(0xFF9DB4CE),
    outline = SlateBorder,
    error = AlertCrimson,
    onError = Color.White
)

private val LightColorScheme = lightColorScheme(
    primary = CobaltPrimaryLight,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD6EAFF),
    onPrimaryContainer = Color(0xFF001E3C),
    secondary = CyanSecondaryLight,
    onSecondary = Color.White,
    secondaryContainer = IceSurfaceVariant,
    onSecondaryContainer = Color(0xFF0E2A47),
    tertiary = SignalOnlineEmerald,
    onTertiary = Color.White,
    background = IceCanvas,
    onBackground = Color(0xFF0B192C),
    surface = IceCard,
    onSurface = Color(0xFF0B192C),
    surfaceVariant = IceSurfaceVariant,
    onSurfaceVariant = Color(0xFF435B77),
    outline = Color(0xFFC0D3E8),
    error = AlertCrimson,
    onError = Color.White
)

val AppShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp)
)

@Composable
fun WyoConnectTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> DarkColorScheme
        else -> LightColorScheme
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        shapes = AppShapes,
        content = content
    )
}
