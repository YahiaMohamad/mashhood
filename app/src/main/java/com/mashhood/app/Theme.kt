package com.mashhood.app

import android.app.Activity
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat

val Plex = FontFamily(
    Font(R.font.plex_regular, FontWeight.Normal), Font(R.font.plex_medium, FontWeight.Medium), Font(R.font.plex_bold, FontWeight.Bold),
)

private val Light = lightColorScheme(
    primary = Color(0xFF1D5FC4), onPrimary = Color.White, primaryContainer = Color(0xFFDCE8FB), onPrimaryContainer = Color(0xFF0C3A80),
    secondary = Color(0xFF4A5A75), onSecondary = Color.White, secondaryContainer = Color(0xFFDCE8FB), onSecondaryContainer = Color(0xFF0C3A80),
    background = Color(0xFFF4F7FC), onBackground = Color(0xFF172033), surface = Color(0xFFF4F7FC), onSurface = Color(0xFF172033),
    surfaceVariant = Color(0xFFE6ECF6), onSurfaceVariant = Color(0xFF51607A), outline = Color(0xFF8391AA), outlineVariant = Color(0xFFD5DDEA),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color.White, surfaceContainer = Color.White,
    surfaceContainerHigh = Color.White, surfaceContainerHighest = Color(0xFFE6ECF6),
    error = Color(0xFFB3261E), errorContainer = Color(0xFFFBE4E1), onErrorContainer = Color(0xFF7A1610),
)
private val Dark = darkColorScheme(
    primary = Color(0xFF8DB8F7), onPrimary = Color(0xFF07295C), primaryContainer = Color(0xFF1C3C6E), onPrimaryContainer = Color(0xFFD7E6FE),
    secondary = Color(0xFFB5C3DB), onSecondary = Color(0xFF1D2A40), secondaryContainer = Color(0xFF1C3C6E), onSecondaryContainer = Color(0xFFD7E6FE),
    background = Color(0xFF0E1420), onBackground = Color(0xFFE5EAF4), surface = Color(0xFF0E1420), onSurface = Color(0xFFE5EAF4),
    surfaceVariant = Color(0xFF263147), onSurfaceVariant = Color(0xFFA9B6CD), outline = Color(0xFF7584A0), outlineVariant = Color(0xFF2B374E),
    surfaceContainerLowest = Color(0xFF172032), surfaceContainerLow = Color(0xFF172032), surfaceContainer = Color(0xFF172032),
    surfaceContainerHigh = Color(0xFF1C273C), surfaceContainerHighest = Color(0xFF263147),
    error = Color(0xFFF2B8B5), errorContainer = Color(0xFF5C1D19), onErrorContainer = Color(0xFFFADAD7),
)

val LocalDark = staticCompositionLocalOf { false }

/** لون الصلاة: شروق للفجر، وغروب للمغرب، وليل للعشاء */
@Composable
fun Prayer.color(): Color = if (LocalDark.current) when (this) {
    Prayer.FAJR -> Color(0xFF6FC7DC); Prayer.MAGHRIB -> Color(0xFFF3A478); Prayer.ISHA -> Color(0xFFB0B1F5); Prayer.TARAWEEH -> Color(0xFF8FD3A6); Prayer.TAHAJJUD -> Color(0xFFD9A6E8); Prayer.ANY -> Color(0xFFB5C3DB)
} else when (this) {
    Prayer.FAJR -> Color(0xFF10748F); Prayer.MAGHRIB -> Color(0xFFB9501C); Prayer.ISHA -> Color(0xFF4B4DB5); Prayer.TARAWEEH -> Color(0xFF2B7A4B); Prayer.TAHAJJUD -> Color(0xFF8A3FA0); Prayer.ANY -> Color(0xFF4A5A75)
}

@Composable
fun MashhoodTheme(mode: ThemeMode, content: @Composable () -> Unit) {
    val dark = when (mode) { ThemeMode.SYSTEM -> isSystemInDarkTheme(); ThemeMode.LIGHT -> false; ThemeMode.DARK -> true }
    val view = LocalView.current
    if (!view.isInEditMode) SideEffect {
        (view.context as? Activity)?.window?.let {
            WindowCompat.getInsetsController(it, view).run { isAppearanceLightStatusBars = !dark; isAppearanceLightNavigationBars = !dark }
        }
    }
    val base = Typography()
    fun TextStyle.p(w: FontWeight? = null, s: Int? = null) = copy(
        fontFamily = Plex, fontWeight = w ?: fontWeight, letterSpacing = 0.sp,
        fontSize = s?.sp ?: fontSize, lineHeight = ((s?.toFloat() ?: fontSize.value) * 1.55f).sp,
    )
    val type = Typography(
        displaySmall = base.displaySmall.p(FontWeight.Bold, 36), headlineMedium = base.headlineMedium.p(FontWeight.Bold, 26),
        headlineSmall = base.headlineSmall.p(FontWeight.Bold, 22), titleLarge = base.titleLarge.p(FontWeight.Bold, 19),
        titleMedium = base.titleMedium.p(FontWeight.Bold, 16), titleSmall = base.titleSmall.p(FontWeight.Medium),
        bodyLarge = base.bodyLarge.p(), bodyMedium = base.bodyMedium.p(), bodySmall = base.bodySmall.p(s = 13),
        labelLarge = base.labelLarge.p(FontWeight.Medium), labelMedium = base.labelMedium.p(FontWeight.Medium), labelSmall = base.labelSmall.p(s = 12),
    )
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl, LocalDark provides dark) {
        MaterialTheme(if (dark) Dark else Light, typography = type, shapes = Shapes(
            small = RoundedCornerShape(10.dp), medium = RoundedCornerShape(16.dp), large = RoundedCornerShape(20.dp),
        ), content = content)
    }
}

/** علامة اللوجو نفسها: خطين بطول الركعتين. الأطول هو الأطول فعلًا. */
@Composable
fun RakahBars(share: Float, color: Color, modifier: Modifier = Modifier) {
    val label = "الركعة الأولى ${ar(Math.round(share * 100))}٪ من الطول"
    Canvas(modifier.size(44.dp, 18.dp).semantics { contentDescription = label }) {
        val w = 5.dp.toPx(); val longest = maxOf(share, 1 - share)
        fun bar(part: Float, y: Float, c: Color) {
            val len = (size.width - w) * (part / longest)
            drawLine(c, Offset(size.width - w / 2, y), Offset(size.width - w / 2 - len, y), w, StrokeCap.Round)
        }
        bar(share, w / 2 + 1.dp.toPx(), color)
        bar(1 - share, size.height - w / 2 - 1.dp.toPx(), color.copy(alpha = 0.55f))
    }
}

@Composable
fun Tag(text: String, color: Color, modifier: Modifier = Modifier) {
    Box(modifier.background(color.copy(alpha = if (LocalDark.current) 0.2f else 0.11f), RoundedCornerShape(8.dp)).padding(horizontal = 8.dp, vertical = 2.dp), Alignment.Center) {
        Text(text, color = color, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Medium, maxLines = 1)
    }
}
