package com.fadetechs.conviene.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fadetechs.conviene.R

/** Native, compact adaptation of the dark canvas and outlined controls in DESIGN.md. */
internal data class AppPalette(
    val canvas:Color = Color(0xff0e100f),
    val panel:Color = Color(0xff191919),
    val cream:Color = Color(0xfffffce1),
    val muted:Color = Color(0xffb1b1a4),
    val line:Color = Color(0xff42433d),
    val green:Color = Color(0xffabff84),
    val orange:Color = Color(0xffff8709),
    val pink:Color = Color(0xfffec5fb),
    val lilac:Color = Color(0xff9d95ff),
    val blue:Color = Color(0xff00bae2)
)
private val LocalPalette=staticCompositionLocalOf { AppPalette() }
internal object AppColors {
    val canvas:Color @Composable get()=LocalPalette.current.canvas
    val panel:Color @Composable get()=LocalPalette.current.panel
    val cream:Color @Composable get()=LocalPalette.current.cream
    val muted:Color @Composable get()=LocalPalette.current.muted
    val line:Color @Composable get()=LocalPalette.current.line
    val green:Color @Composable get()=LocalPalette.current.green
    val orange:Color @Composable get()=LocalPalette.current.orange
    val pink:Color @Composable get()=LocalPalette.current.pink
    val lilac:Color @Composable get()=LocalPalette.current.lilac
    val blue:Color @Composable get()=LocalPalette.current.blue
}

private val appFont = FontFamily(Font(R.font.dm_sans, FontWeight.Normal), Font(R.font.dm_sans, FontWeight.SemiBold), Font(R.font.dm_sans, FontWeight.Bold))
private fun type(size: Int, line: Int, weight: FontWeight = FontWeight.Normal) = TextStyle(
    fontFamily = appFont, fontSize = size.sp, lineHeight = line.sp, fontWeight = weight,
    letterSpacing = if(size >= 32) (-0.8).sp else 0.sp)

@Composable internal fun ConvieneTheme(mode:String="SYSTEM",content: @Composable () -> Unit) {
    val dark=when(mode){"DARK"->true;"LIGHT"->false;else->isSystemInDarkTheme()}
    val palette=if(dark) AppPalette() else AppPalette(Color(0xfffffdf4),Color.White,Color(0xff20251e),Color(0xff586052),Color(0xffb9c1b2),Color(0xff256133),Color(0xffa84800),Color(0xff932567),Color(0xff6247a0),Color(0xff006477))
    CompositionLocalProvider(LocalPalette provides palette) {
    MaterialTheme(
        colorScheme = if(!dark) lightColorScheme(primary=palette.cream,onPrimary=palette.canvas,secondary=palette.green,onSecondary=Color.White,
            background=palette.canvas,onBackground=palette.cream,surface=palette.canvas,onSurface=palette.cream,
            surfaceVariant=palette.panel,onSurfaceVariant=palette.muted,surfaceContainer=palette.panel,outline=palette.line) else darkColorScheme(
            primary = AppColors.cream, onPrimary = AppColors.canvas, primaryContainer = AppColors.panel, onPrimaryContainer = AppColors.cream,
            secondary = AppColors.green, onSecondary = AppColors.canvas, secondaryContainer = Color(0xff283021), onSecondaryContainer = AppColors.green,
            tertiary = AppColors.lilac, onTertiary = AppColors.canvas,
            background = AppColors.canvas, onBackground = AppColors.cream,
            surface = AppColors.canvas, onSurface = AppColors.cream, surfaceVariant = AppColors.panel, onSurfaceVariant = AppColors.muted,
            surfaceContainerLowest = AppColors.canvas, surfaceContainerLow = AppColors.panel, surfaceContainer = AppColors.panel,
            surfaceContainerHigh = AppColors.panel, surfaceContainerHighest = Color(0xff24251f),
            surfaceTint = Color.Transparent, outline = AppColors.cream, outlineVariant = AppColors.line,
            error = Color(0xffff9c91), onError = AppColors.canvas, errorContainer = Color(0xff531b16), onErrorContainer = Color(0xffffd9d3)),
        typography = Typography(
            displayLarge = type(52, 56, FontWeight.SemiBold), displayMedium = type(44, 48, FontWeight.SemiBold), displaySmall = type(38, 42, FontWeight.SemiBold),
            headlineLarge = type(34, 38, FontWeight.SemiBold), headlineMedium = type(30, 36, FontWeight.SemiBold), headlineSmall = type(26, 32, FontWeight.SemiBold),
            titleLarge = type(24, 30, FontWeight.SemiBold), titleMedium = type(19, 25, FontWeight.SemiBold), titleSmall = type(16, 22, FontWeight.SemiBold),
            bodyLarge = type(17, 25), bodyMedium = type(16, 23), bodySmall = type(14, 21),
            labelLarge = type(16, 22, FontWeight.SemiBold), labelMedium = type(14, 19, FontWeight.SemiBold), labelSmall = type(12, 17, FontWeight.SemiBold)),
        shapes = Shapes(extraSmall = RoundedCornerShape(8.dp), small = RoundedCornerShape(8.dp), medium = RoundedCornerShape(8.dp), large = RoundedCornerShape(24.dp), extraLarge = RoundedCornerShape(28.dp)),
        content = content)
    }
}

@Composable internal fun ActionButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, content: @Composable RowScope.() -> Unit) {
    OutlinedButton(onClick, modifier.heightIn(min = 52.dp), enabled = enabled,
        shape = RoundedCornerShape(100.dp), border = BorderStroke(1.dp, AppColors.cream.copy(alpha = if(enabled) 1f else 0.3f)),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp), content = content)
}

@Composable internal fun PageTitle(title: String, eyebrow: String, accent: Color) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp, bottom = 8.dp)) {
        Text("{ $eyebrow }", color = accent, style = MaterialTheme.typography.labelLarge)
        Text(title, style = MaterialTheme.typography.headlineLarge)
    }
}

@Composable internal fun MetricTile(label: String, value: String, modifier: Modifier = Modifier, color: Color = AppColors.cream) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, color = AppColors.muted, style = MaterialTheme.typography.bodySmall)
        Text(value, color = color, style = MaterialTheme.typography.headlineSmall)
    }
}
