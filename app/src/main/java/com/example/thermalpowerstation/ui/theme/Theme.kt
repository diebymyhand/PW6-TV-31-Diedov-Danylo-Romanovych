package com.example.thermalpowerstation.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val LightStationColors = lightColorScheme(
    primary = Copper,
    onPrimary = Color.White,
    primaryContainer = CopperContainer,
    onPrimaryContainer = Color(0xFF341100),
    secondaryContainer = WarmGray,
    onSecondaryContainer = Iron,
    background = WarmWhite,
    surface = WarmWhite,
    surfaceContainer = WarmGray,
    onBackground = Iron,
    onSurface = Iron,
    inverseSurface = Iron,
    inverseOnSurface = WarmWhite,
    inversePrimary = Ember
)

private val DarkStationColors = darkColorScheme(
    primary = Ember,
    onPrimary = Color(0xFF502200),
    primaryContainer = DarkCopper,
    onPrimaryContainer = CopperContainer,
    secondaryContainer = Steel,
    onSecondaryContainer = WarmWhite,
    background = Color(0xFF181B1F),
    surface = Color(0xFF181B1F),
    surfaceContainer = Iron,
    onBackground = WarmWhite,
    onSurface = WarmWhite,
    inverseSurface = WarmGray,
    inverseOnSurface = Iron,
    inversePrimary = Copper
)

@Composable
fun ThermalPowerStationTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkStationColors else LightStationColors,
        typography = StationTypography,
        content = content
    )
}
