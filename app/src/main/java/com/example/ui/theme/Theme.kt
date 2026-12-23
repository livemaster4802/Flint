package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

private val ArcadeColorScheme = darkColorScheme(
    primary = NesMarioRed,
    secondary = NesQuestionGold,
    tertiary = NesLuigiGreen,
    background = NesBlack,
    surface = NesSurfaceObsidian,
    surfaceVariant = NesSurfaceElevated,
    onPrimary = NesHudWhite,
    onSecondary = NesBlack,
    onTertiary = NesHudWhite,
    onBackground = NesHudWhite,
    onSurface = NesHudWhite
)

@Composable
fun SuperMarioBrosTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = ArcadeColorScheme,
        typography = ArcadeTypography,
        content = content
    )
}
