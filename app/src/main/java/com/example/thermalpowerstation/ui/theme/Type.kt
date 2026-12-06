package com.example.thermalpowerstation.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.font.FontWeight

private val BaseTypography = Typography()

internal val StationTypography = BaseTypography.copy(
    headlineMedium = BaseTypography.headlineMedium.copy(fontWeight = FontWeight.SemiBold),
    titleLarge = BaseTypography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
    displayLarge = BaseTypography.displayLarge.copy(
        fontWeight = FontWeight.Bold,
        fontFeatureSettings = "tnum"
    )
)
