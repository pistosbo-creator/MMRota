package com.mmrota.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mmrota.data.model.ProfitabilityLevel

// ──────────────────────────────────────────────────────────────
// Paleta da marca
// ──────────────────────────────────────────────────────────────

object Brand {
    val Emerald = Color(0xFF00C48C)
    val EmeraldDark = Color(0xFF00875F)
    val Cyan = Color(0xFF22D3EE)
    val Amber = Color(0xFFFBBF24)
    val Coral = Color(0xFFF87171)
    val Ink = Color(0xFF06110D)

    val High = Color(0xFF22C55E)
    val Medium = Color(0xFF38BDF8)
    val Low = Color(0xFFFBBF24)
    val Loss = Color(0xFFF87171)
    val Star = Color(0xFFFBBF24)

    val HeaderGradient = listOf(Color(0xFF00875F), Color(0xFF00B894), Color(0xFF0891B2))
    val HeaderGradientDark = listOf(Color(0xFF003D2E), Color(0xFF006B54), Color(0xFF0E4C63))
}

fun ProfitabilityLevel.composeColor(): Color = Color(color)

fun levelGradient(level: ProfitabilityLevel): List<Color> = when (level) {
    ProfitabilityLevel.HIGH -> listOf(Color(0xFF047857), Color(0xFF10B981))
    ProfitabilityLevel.MEDIUM -> listOf(Color(0xFF0369A1), Color(0xFF0EA5E9))
    ProfitabilityLevel.LOW -> listOf(Color(0xFFB45309), Color(0xFFF59E0B))
    ProfitabilityLevel.LOSS -> listOf(Color(0xFFB91C1C), Color(0xFFEF4444))
}

// ──────────────────────────────────────────────────────────────
// Schemas claro / escuro
// ──────────────────────────────────────────────────────────────

private val DarkColorScheme = darkColorScheme(
    primary = Color(0xFF3DE0B0),
    onPrimary = Color(0xFF00382A),
    primaryContainer = Color(0xFF00513C),
    onPrimaryContainer = Color(0xFFA7F5D8),
    secondary = Color(0xFF67E8F9),
    onSecondary = Color(0xFF003640),
    secondaryContainer = Color(0xFF155E75),
    onSecondaryContainer = Color(0xFFCFFAFE),
    tertiary = Color(0xFFFCD34D),
    onTertiary = Color(0xFF3D2E00),
    tertiaryContainer = Color(0xFF5C4500),
    onTertiaryContainer = Color(0xFFFFF0B4),
    background = Color(0xFF07110E),
    onBackground = Color(0xFFE6F2EE),
    surface = Color(0xFF0E1A16),
    onSurface = Color(0xFFE6F2EE),
    surfaceVariant = Color(0xFF182A24),
    onSurfaceVariant = Color(0xFFB7C9C2),
    surfaceContainerLowest = Color(0xFF091410),
    surfaceContainerLow = Color(0xFF0C1713),
    surfaceContainer = Color(0xFF0E1A16),
    surfaceContainerHigh = Color(0xFF14221D),
    surfaceContainerHighest = Color(0xFF1A2B25),
    outline = Color(0xFF3E564E),
    outlineVariant = Color(0xFF253A33),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
    inverseSurface = Color(0xFFE6F2EE),
    inverseOnSurface = Color(0xFF0E1A16),
    inversePrimary = Color(0xFF00875F),
    scrim = Color(0xFF000000)
)

private val LightColorScheme = lightColorScheme(
    primary = Color(0xFF007A5E),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFC7F5E4),
    onPrimaryContainer = Color(0xFF00281E),
    secondary = Color(0xFF0E7490),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFCFFAFE),
    onSecondaryContainer = Color(0xFF003640),
    tertiary = Color(0xFFB45309),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFFEF3C7),
    onTertiaryContainer = Color(0xFF3D2E00),
    background = Color(0xFFF4F8F6),
    onBackground = Color(0xFF0E1B18),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF0E1B18),
    surfaceVariant = Color(0xFFE6EFEC),
    onSurfaceVariant = Color(0xFF43554F),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF7FBFA),
    surfaceContainer = Color(0xFFF0F6F4),
    surfaceContainerHigh = Color(0xFFEAF2EF),
    surfaceContainerHighest = Color(0xFFE3EDE9),
    outline = Color(0xFF7A8F88),
    outlineVariant = Color(0xFFC6D5CF),
    error = Color(0xFFB3261E),
    onError = Color.White,
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
    inverseSurface = Color(0xFF0E1B18),
    inverseOnSurface = Color(0xFFE6F2EE),
    inversePrimary = Color(0xFF3DE0B0),
    scrim = Color(0xFF000000)
)

private val MMRotaShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(26.dp),
    extraLarge = RoundedCornerShape(34.dp)
)

@Composable
fun MMRotaTheme(
    darkTheme: Boolean = false,
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        shapes = MMRotaShapes,
        content = content
    )
}

/** Gradiente do cabeçalho conforme o tema. */
fun headerBrush(darkTheme: Boolean): Brush = Brush.linearGradient(
    if (darkTheme) Brand.HeaderGradientDark else Brand.HeaderGradient
)

val Typography = Typography(
    displayLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 52.sp,
        lineHeight = 58.sp,
        letterSpacing = (-1).sp
    ),
    displayMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 42.sp,
        lineHeight = 48.sp,
        letterSpacing = (-0.5).sp
    ),
    displaySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 34.sp,
        lineHeight = 40.sp,
        letterSpacing = (-0.25).sp
    ),
    headlineLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 30.sp,
        lineHeight = 36.sp
    ),
    headlineMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 26.sp,
        lineHeight = 32.sp
    ),
    headlineSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 22.sp,
        lineHeight = 28.sp
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 20.sp,
        lineHeight = 26.sp
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp,
        letterSpacing = 0.1.sp
    ),
    titleSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.1.sp
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 16.sp,
        lineHeight = 24.sp,
        letterSpacing = 0.2.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.15.sp
    ),
    bodySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.3.sp
    ),
    labelLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.1.sp
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.4.sp
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 15.sp,
        letterSpacing = 0.4.sp
    )
)
