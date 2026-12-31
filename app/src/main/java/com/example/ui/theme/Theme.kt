package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

private val QuranWarmLightColorScheme = lightColorScheme(
    primary = PrimaryBrown,
    onPrimary = Color.White,
    primaryContainer = BrownContainer,
    onPrimaryContainer = OnBrownContainer,
    secondary = AccentGold,
    onSecondary = Color.White,
    secondaryContainer = GoldContainer,
    onSecondaryContainer = OnGoldContainer,
    tertiary = AccentGold,
    onTertiary = TextPrimary,
    background = WarmBackground,
    onBackground = TextPrimary,
    surface = PureWhiteSurface,
    onSurface = TextPrimary,
    surfaceVariant = BrownContainer,
    onSurfaceVariant = TextSecondary,
    surfaceContainerLowest = PureWhiteSurface,
    surfaceContainerLow = CreamSurface,
    surfaceContainer = PlayingRowGold,
    outline = CardBorderSubtle,
    outlineVariant = DividerSubtle,
    error = ErrorCrimson,
    onError = Color.White,
    errorContainer = ErrorSoftContainer,
    onErrorContainer = ErrorCrimson
)

private val QuranShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun QuranAudioTheme(
    content: @Composable () -> Unit
) {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        MaterialTheme(
            colorScheme = QuranWarmLightColorScheme,
            typography = Typography,
            shapes = QuranShapes,
            content = content
        )
    }
}
