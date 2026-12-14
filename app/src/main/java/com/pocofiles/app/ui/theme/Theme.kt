package com.pocofiles.app.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat

private val HyperDarkColorScheme = darkColorScheme(
    primary = XiaomiBluePrimaryDark,
    onPrimary = Color.White,
    primaryContainer = XiaomiBlueContainerDark,
    onPrimaryContainer = Color(0xFFDBEAFE),
    secondary = Color(0xFF60A5FA),
    onSecondary = Color(0xFF0F172A),
    secondaryContainer = HyperDarkCardElevated,
    onSecondaryContainer = HyperDarkTextPrimary,
    background = HyperDarkBackground,
    onBackground = HyperDarkTextPrimary,
    surface = HyperDarkSurface,
    onSurface = HyperDarkTextPrimary,
    surfaceVariant = HyperDarkCard,
    onSurfaceVariant = HyperDarkTextSecondary,
    surfaceContainer = HyperDarkCard,
    surfaceContainerHigh = HyperDarkCardElevated,
    surfaceContainerLow = HyperDarkBackground,
    outline = HyperDarkBorder,
    outlineVariant = Color(0xFF262626),
    error = HyperError,
    onError = Color.White
)

private val HyperLightColorScheme = lightColorScheme(
    primary = XiaomiBluePrimaryLight,
    onPrimary = Color.White,
    primaryContainer = XiaomiBlueContainerLight,
    onPrimaryContainer = Color(0xFF0D47A1),
    secondary = Color(0xFF1976D2),
    onSecondary = Color.White,
    secondaryContainer = HyperLightCardElevated,
    onSecondaryContainer = HyperLightTextPrimary,
    background = HyperLightBackground,
    onBackground = HyperLightTextPrimary,
    surface = HyperLightSurface,
    onSurface = HyperLightTextPrimary,
    surfaceVariant = HyperLightCard,
    onSurfaceVariant = HyperLightTextSecondary,
    surfaceContainer = HyperLightCard,
    surfaceContainerHigh = HyperLightCardElevated,
    surfaceContainerLow = HyperLightBackground,
    outline = HyperLightBorder,
    outlineVariant = Color(0xFFEAEAEF),
    error = HyperError,
    onError = Color.White
)

@Immutable
data class HyperExtendedColors(
    val cardBackground: Color,
    val cardElevated: Color,
    val translucentBar: Color,
    val divider: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val folderYellow: Color,
    val photosColor: Color,
    val videosColor: Color,
    val audioColor: Color,
    val docsColor: Color,
    val apksColor: Color,
    val archivesColor: Color,
    val otherColor: Color
)

val LocalHyperColors = staticCompositionLocalOf {
    HyperExtendedColors(
        cardBackground = HyperDarkCard,
        cardElevated = HyperDarkCardElevated,
        translucentBar = HyperDarkBackground.copy(alpha = 0.88f),
        divider = HyperDarkBorder,
        textPrimary = HyperDarkTextPrimary,
        textSecondary = HyperDarkTextSecondary,
        folderYellow = FolderIconTint,
        photosColor = CategoryPhotosColor,
        videosColor = CategoryVideosColor,
        audioColor = CategoryAudioColor,
        docsColor = CategoryDocsColor,
        apksColor = CategoryApksColor,
        archivesColor = CategoryArchivesColor,
        otherColor = CategoryOtherColor
    )
}

val HyperShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),   // Thumbnails & kleine Badges
    small = RoundedCornerShape(12.dp),       // Kontext-Popups & Buttons
    medium = RoundedCornerShape(16.dp),      // Standard HyperOS Container-Karten
    large = RoundedCornerShape(20.dp),       // BottomSheets & Dialoge
    extraLarge = RoundedCornerShape(24.dp)
)

// Kompakte, gut lesbare Typografie für 120Hz High-Density UI
val HyperTypography = Typography(
    titleLarge = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 19.sp,
        lineHeight = 24.sp,
        letterSpacing = (-0.2).sp
    ),
    titleMedium = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.sp,
        lineHeight = 20.sp
    ),
    titleSmall = TextStyle(
        fontWeight = FontWeight.Medium,
        fontSize = 13.sp,
        lineHeight = 18.sp
    ),
    bodyLarge = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 19.sp
    ),
    bodyMedium = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 17.sp
    ),
    bodySmall = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 11.5.sp,
        lineHeight = 15.sp
    ),
    labelLarge = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 13.sp,
        lineHeight = 16.sp
    ),
    labelMedium = TextStyle(
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 14.sp
    ),
    labelSmall = TextStyle(
        fontWeight = FontWeight.Medium,
        fontSize = 10.sp,
        lineHeight = 12.sp
    )
)

@Composable
fun PocoFilesTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) HyperDarkColorScheme else HyperLightColorScheme
    val extendedColors = if (darkTheme) {
        HyperExtendedColors(
            cardBackground = HyperDarkCard,
            cardElevated = HyperDarkCardElevated,
            translucentBar = HyperDarkBackground.copy(alpha = 0.88f),
            divider = HyperDarkBorder,
            textPrimary = HyperDarkTextPrimary,
            textSecondary = HyperDarkTextSecondary,
            folderYellow = FolderIconTint,
            photosColor = CategoryPhotosColor,
            videosColor = CategoryVideosColor,
            audioColor = CategoryAudioColor,
            docsColor = CategoryDocsColor,
            apksColor = CategoryApksColor,
            archivesColor = CategoryArchivesColor,
            otherColor = CategoryOtherColor
        )
    } else {
        HyperExtendedColors(
            cardBackground = HyperLightCard,
            cardElevated = HyperLightCardElevated,
            translucentBar = HyperLightBackground.copy(alpha = 0.88f),
            divider = HyperLightBorder,
            textPrimary = HyperLightTextPrimary,
            textSecondary = HyperLightTextSecondary,
            folderYellow = FolderIconTint,
            photosColor = CategoryPhotosColor,
            videosColor = CategoryVideosColor,
            audioColor = CategoryAudioColor,
            docsColor = CategoryDocsColor,
            apksColor = CategoryApksColor,
            archivesColor = CategoryArchivesColor,
            otherColor = CategoryOtherColor
        )
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as Activity).window
            val insetsController = WindowCompat.getInsetsController(window, view)
            insetsController.isAppearanceLightStatusBars = !darkTheme
            insetsController.isAppearanceLightNavigationBars = !darkTheme
        }
    }

    CompositionLocalProvider(LocalHyperColors provides extendedColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = HyperTypography,
            shapes = HyperShapes,
            content = content
        )
    }
}
