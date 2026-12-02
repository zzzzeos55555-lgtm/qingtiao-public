package com.qingtiao.app

import android.app.Activity
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat

val BrandBrown = Color(0xFF574336)
val BrandAmber = Color(0xFFF5C767)
val AppBackground = Color(0xFFF5F4F0)
val Paper = AppBackground
val PageBoard = Color(0xFFECEBE7)
val SurfaceWhite = Color(0xFFFFFFFF)
val SurfaceAlt = Color(0xFFFAF9F6)
val Ink = Color(0xFF221E1B)
val BodyInk = Color(0xFF4F4944)
val Muted = Color(0xFF756E67)
val OnDarkMuted = Color(0xFFE8DED6)
val Faint = Color(0xFFAAA39C)
val Line = Color(0xFFE5E0D9)
val LineStrong = Color(0xFFD6CFC6)
val Accent = BrandAmber
val FocusRingOnLight = Color(0xFFA97D00)
val FocusRingOnDark = Color(0xFFFFF9EB)
val AccentDeep = Color(0xFFD99A28)
val AccentSoft = Color(0xFFFFF4D8)
val Brown = BrandBrown
val BrownSoft = Color(0xFFEFE7E0)
val Green = Color(0xFF2F7D5A)
val GreenStrong = Color(0xFF225E44)
val GreenSoft = Color(0xFFE8F3EC)
val GreenPale = Color(0xFFF3F8F4)
val Coral = Color(0xFFA74630)
val CoralSoft = Color(0xFFF8E9E3)
val Blue = Color(0xFF567AA8)
val BlueSoft = Color(0xFFEBF0F6)

internal const val TabularNumberFeature = "tnum"

internal fun TextStyle.tabularNumbers(): TextStyle =
    copy(fontFeatureSettings = TabularNumberFeature)

private fun qingtiaoTypography(): Typography = Typography(
    displayLarge = TextStyle(fontFamily = FontFamily.Default, fontSize = 38.sp, lineHeight = 46.sp),
    displayMedium = TextStyle(fontFamily = FontFamily.Default, fontSize = 32.sp, lineHeight = 40.sp),
    headlineLarge = TextStyle(fontFamily = FontFamily.Default, fontSize = 28.sp, lineHeight = 36.sp),
    headlineMedium = TextStyle(fontFamily = FontFamily.Default, fontSize = 22.sp, lineHeight = 30.sp),
    headlineSmall = TextStyle(fontFamily = FontFamily.Default, fontSize = 19.sp, lineHeight = 27.sp),
    titleLarge = TextStyle(fontFamily = FontFamily.Default, fontSize = 18.sp, lineHeight = 26.sp),
    titleMedium = TextStyle(fontFamily = FontFamily.Default, fontSize = 15.sp, lineHeight = 22.sp),
    titleSmall = TextStyle(fontFamily = FontFamily.Default, fontSize = 13.sp, lineHeight = 19.sp),
    bodyLarge = TextStyle(fontFamily = FontFamily.Default, fontSize = 15.sp, lineHeight = 23.sp),
    bodyMedium = TextStyle(fontFamily = FontFamily.Default, fontSize = 13.sp, lineHeight = 20.sp),
    bodySmall = TextStyle(fontFamily = FontFamily.Default, fontSize = 11.sp, lineHeight = 17.sp),
    labelLarge = TextStyle(fontFamily = FontFamily.Default, fontSize = 14.sp, lineHeight = 20.sp),
    labelMedium = TextStyle(fontFamily = FontFamily.Default, fontSize = 12.sp, lineHeight = 18.sp),
    labelSmall = TextStyle(fontFamily = FontFamily.Default, fontSize = 10.sp, lineHeight = 15.sp),
)

private val QingtiaoColors = lightColorScheme(
    primary = Brown,
    onPrimary = SurfaceWhite,
    primaryContainer = AccentSoft,
    onPrimaryContainer = Brown,
    secondary = Accent,
    onSecondary = Brown,
    secondaryContainer = AccentSoft,
    onSecondaryContainer = Brown,
    tertiary = Green,
    onTertiary = SurfaceWhite,
    background = Paper,
    onBackground = Ink,
    surface = SurfaceWhite,
    onSurface = Ink,
    surfaceVariant = SurfaceAlt,
    onSurfaceVariant = Muted,
    outline = Line,
    error = Coral,
    onError = SurfaceWhite,
)

@Composable
fun QingtiaoTheme(
    content: @Composable () -> Unit,
) {
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = true
                isAppearanceLightNavigationBars = true
            }
        }
    }
    MaterialTheme(
        colorScheme = QingtiaoColors,
        typography = qingtiaoTypography(),
        content = content,
    )
}
