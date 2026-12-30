package com.ahmedbadr.myai.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// ZUNO identity: true black canvas, deep blue-black surfaces, electric-blue accents.
private val ZunoDarkColorScheme = darkColorScheme(
    primary = Color(0xFF2F9BFF),
    onPrimary = Color(0xFF001B33),
    primaryContainer = Color(0xFF073B70),
    onPrimaryContainer = Color(0xFFD9ECFF),
    inversePrimary = Color(0xFF78BDFF),
    secondary = Color(0xFF75C8FF),
    onSecondary = Color(0xFF002B45),
    secondaryContainer = Color(0xFF073653),
    onSecondaryContainer = Color(0xFFD4F0FF),
    tertiary = Color(0xFF4D83FF),
    onTertiary = Color(0xFF001A42),
    tertiaryContainer = Color(0xFF173B79),
    onTertiaryContainer = Color(0xFFDFE8FF),
    background = Color(0xFF000000),
    onBackground = Color(0xFFF1F6FF),
    surface = Color(0xFF080D16),
    onSurface = Color(0xFFF1F6FF),
    surfaceVariant = Color(0xFF101B2B),
    onSurfaceVariant = Color(0xFFB9CBE0),
    surfaceTint = Color(0xFF2F9BFF),
    inverseSurface = Color(0xFFE4F1FF),
    inverseOnSurface = Color(0xFF101722),
    error = Color(0xFFFF6B6B),
    onError = Color.White,
    errorContainer = Color(0xFF3A1219),
    onErrorContainer = Color(0xFFFFD6D6),
    outline = Color(0xFF52708F),
    outlineVariant = Color(0xFF26384D),
    scrim = Color(0xFF000000),
    surfaceBright = Color(0xFF1B2A40),
    surfaceDim = Color(0xFF000000),
    surfaceContainerLowest = Color(0xFF000000),
    surfaceContainerLow = Color(0xFF070C14),
    surfaceContainer = Color(0xFF0B1320),
    surfaceContainerHigh = Color(0xFF101B2B),
    surfaceContainerHighest = Color(0xFF16243A)
)

internal object ZunoDesignTokens {
    val CtaPrimaryContainer = Color(0xFF1D72E8)
    val CtaPrimaryContent = Color.White
    val CtaDestructiveContainer = Color(0xFFEF4444)
    val CtaDestructiveContent = Color.White
    val ElevatedMenuContainer = Color(0xFF1B2A40)
    val ElevatedMenuBorder = Color.White.copy(alpha = 0.12f)
    val ElevatedMenuShadowElevation = 12.dp
    val DialogScrim = Color.Black.copy(alpha = 0.78f)
    val DrawerScrim = Color.Black.copy(alpha = 0.72f)
    val DropdownBackdropScrim = Color.Black.copy(alpha = 0.48f)
    val HairlineDivider = Color.White.copy(alpha = 0.08f)
    val PillShape = RoundedCornerShape(50)
}

private val ZunoShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(26.dp)
)

private val ZunoTypography = Typography().let { base ->
    base.copy(
        headlineSmall = base.headlineSmall.copy(fontWeight = FontWeight.SemiBold),
        titleMedium = base.titleMedium.copy(fontWeight = FontWeight.SemiBold),
        titleSmall = base.titleSmall.copy(fontWeight = FontWeight.SemiBold),
        bodyLarge = base.bodyLarge.copy(fontSize = 15.5.sp, lineHeight = 23.sp),
        bodyMedium = base.bodyMedium.copy(fontSize = 14.sp, lineHeight = 20.sp),
        labelMedium = base.labelMedium.copy(fontWeight = FontWeight.Medium),
        labelSmall = base.labelSmall.copy(fontWeight = FontWeight.Medium)
    )
}

@Composable
fun MyAiTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = ZunoDarkColorScheme,
        shapes = ZunoShapes,
        typography = ZunoTypography,
        content = content
    )
}
