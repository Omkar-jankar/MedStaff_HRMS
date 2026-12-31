package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val MedStaffLightScheme = lightColorScheme(
    primary = NavyPrimary,
    onPrimary = PureWhite,
    primaryContainer = NavyContainer,
    onPrimaryContainer = OnNavyContainer,
    secondary = NavySecondary,
    onSecondary = PureWhite,
    secondaryContainer = MedicalTealContainer,
    onSecondaryContainer = OnMedicalTealContainer,
    tertiary = MedicalTeal,
    onTertiary = PureWhite,
    background = IceBackground,
    onBackground = TextPrimary,
    surface = SurfaceCard,
    onSurface = TextPrimary,
    surfaceVariant = SurfaceMuted,
    onSurfaceVariant = TextSecondary,
    outline = OutlineSubtle,
)

private val MedStaffDarkScheme = darkColorScheme(
    primary = NavyDarkPrimary,
    onPrimary = NavyDarkOnPrimary,
    primaryContainer = NavyDarkContainer,
    onPrimaryContainer = NavyDarkText,
    secondary = MedicalTeal,
    onSecondary = PureWhite,
    secondaryContainer = NavyDarkSurfaceHigh,
    onSecondaryContainer = NavyDarkText,
    tertiary = MedicalTeal,
    onTertiary = PureWhite,
    background = NavyDarkBackground,
    onBackground = NavyDarkText,
    surface = NavyDarkSurface,
    onSurface = NavyDarkText,
    surfaceVariant = NavyDarkSurfaceHigh,
    onSurfaceVariant = NavyDarkTextMuted,
    outline = NavyDarkOutline,
)

val MedStaffShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
)

@Composable
fun MedStaffTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    isMarathi: Boolean = false,
    content: @Composable () -> Unit,
) {
    val colorScheme = if (darkTheme) MedStaffDarkScheme else MedStaffLightScheme
    MaterialTheme(
        colorScheme = colorScheme,
        typography = medStaffTypography(isMarathi = isMarathi),
        shapes = MedStaffShapes,
        content = content,
    )
}
