package de.ble1st.galerie.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

private val Teal80 = Color(0xFFB0F1E8)
private val Teal40 = Color(0xFF00504A)
private val Ink90 = Color(0xFFEAF3F2)
private val Ink10 = Color(0xFF191C1C)

private val LightColors = lightColorScheme(
    primary = Color(0xFF006A61),
    onPrimary = Color.White,
    primaryContainer = Teal80,
    onPrimaryContainer = Color(0xFF00201C),
    secondary = Color(0xFF4A6360),
    background = Ink90,
    surface = Ink90,
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF83D5CA),
    onPrimary = Teal40,
    primaryContainer = Color(0xFF00504A),
    onPrimaryContainer = Teal80,
    secondary = Color(0xFFB0CCC8),
    background = Ink10,
    surface = Ink10,
)

/** Gleiche Begründung wie im Dateimanager-Projekt: [androidx.compose.material3.MaterialExpressiveTheme]
 * ist in material3 1.4.0 intern, daher wird der expressive Look über großzügigere Ecken-Radien
 * auf Basis der öffentlichen [MaterialTheme]-Composable nachgebildet. */
private val ExpressiveShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp),
)

@Composable
fun GalerieTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = true,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        darkTheme -> DarkColors
        else -> LightColors
    }

    MaterialTheme(
        colorScheme = colorScheme,
        shapes = ExpressiveShapes,
        typography = GalerieTypography,
        content = content,
    )
}
