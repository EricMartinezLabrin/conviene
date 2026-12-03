package com.fadetechs.conviene.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fadetechs.conviene.R

private val appFont = FontFamily(Font(R.font.dm_sans, FontWeight.Normal), Font(R.font.dm_sans, FontWeight.SemiBold), Font(R.font.dm_sans, FontWeight.Bold))
private fun type(size: Int, line: Int, weight: FontWeight = FontWeight.Normal) = TextStyle(fontFamily = appFont, fontSize = size.sp, lineHeight = line.sp, fontWeight = weight)

@Suppress("UNUSED_PARAMETER")
@Composable internal fun ConvieneTheme(mode: String = "SYSTEM", content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = AppColors.green, onPrimary = AppColors.canvas,
            primaryContainer = AppColors.surface, onPrimaryContainer = AppColors.cream,
            secondary = AppColors.blue, onSecondary = AppColors.canvas,
            secondaryContainer = AppColors.surface, onSecondaryContainer = AppColors.blue,
            tertiary = AppColors.orange, onTertiary = AppColors.canvas,
            background = AppColors.canvas, onBackground = AppColors.cream,
            surface = AppColors.panel, onSurface = AppColors.cream,
            surfaceVariant = AppColors.surface, onSurfaceVariant = AppColors.muted,
            surfaceContainerLowest = AppColors.canvas, surfaceContainerLow = AppColors.panel,
            surfaceContainer = AppColors.panel, surfaceContainerHigh = AppColors.surface,
            surfaceContainerHighest = AppColors.line, surfaceTint = Color.Transparent,
            outline = AppColors.line, outlineVariant = AppColors.line,
            error = AppColors.red, onError = AppColors.canvas,
            errorContainer = Color(0xFF35181D), onErrorContainer = Color(0xFFFFB4AB)
        ),
        typography = Typography(
            displayLarge = type(40, 46, FontWeight.Bold), displayMedium = type(34, 40, FontWeight.Bold), displaySmall = type(30, 36, FontWeight.Bold),
            headlineLarge = type(28, 34, FontWeight.Bold), headlineMedium = type(24, 30, FontWeight.Bold), headlineSmall = type(22, 28, FontWeight.SemiBold),
            titleLarge = type(18, 24, FontWeight.SemiBold), titleMedium = type(16, 22, FontWeight.SemiBold), titleSmall = type(14, 20, FontWeight.SemiBold),
            bodyLarge = type(15, 22), bodyMedium = type(14, 20), bodySmall = type(12, 18),
            labelLarge = type(13, 18, FontWeight.SemiBold), labelMedium = type(12, 16, FontWeight.SemiBold), labelSmall = type(10, 14, FontWeight.SemiBold)
        ),
        shapes = Shapes(extraSmall = RoundedCornerShape(12.dp), small = RoundedCornerShape(12.dp), medium = RoundedCornerShape(16.dp), large = RoundedCornerShape(24.dp), extraLarge = RoundedCornerShape(24.dp)),
        content = content
    )
}

@Composable internal fun ActionButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, content: @Composable RowScope.() -> Unit) {
    OutlinedButton(onClick, modifier.heightIn(min = 48.dp), enabled = enabled,
        shape = RoundedCornerShape(14.dp), border = BorderStroke(1.dp, if(enabled) AppColors.line else AppColors.line.copy(alpha=.5f)),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp), content = content)
}
@Composable internal fun PageTitle(title: String, eyebrow: String, accent: Color) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(eyebrow, color = accent, style = MaterialTheme.typography.labelSmall)
        Text(title, style = MaterialTheme.typography.headlineMedium)
    }
}
@Composable internal fun MetricTile(label: String, value: String, modifier: Modifier = Modifier, color: Color = AppColors.cream) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, color = AppColors.muted, style = MaterialTheme.typography.bodySmall)
        Text(value, color = color, style = MaterialTheme.typography.headlineSmall)
    }
}
