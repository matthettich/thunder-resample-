package xyz.matthettich.resample.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import xyz.matthettich.resample.R

/**
 * Thunder Plus "IDM pink & green" skin (thunder-plus index.html, data-skin="idmpg"):
 * IDM's paper and ink, pink where IDM has orange, green where it has blue.
 */
object Skin {
    val ink = Color(0xFF141414)      // --mx
    val ink2 = Color(0xFF505050)     // --mx2
    val dim = Color(0xFFBDBCB6)      // --mxdim
    val paper = Color(0xFFE9E8E3)    // --mxbg
    val panel = Color(0xFFF2F1EC)    // --mxpanel
    val panel2 = Color(0xFFDDDCD5)   // --mxpanel2
    val on = Color(0xFFFFFFFF)       // --mxon
    val pink = Color(0xFFFF2D8A)     // --mxsoft / play
    val green = Color(0xFF1F9E5A)    // --mxbus / EDIT
}

val Mono = FontFamily(
    Font(R.font.jetbrains_mono_regular, FontWeight.Normal),
    Font(R.font.jetbrains_mono_bold, FontWeight.Bold),
)

private val colors = lightColorScheme(
    primary = Skin.pink,
    onPrimary = Skin.ink,
    secondary = Skin.green,
    onSecondary = Skin.on,
    background = Skin.paper,
    onBackground = Skin.ink,
    surface = Skin.panel,
    onSurface = Skin.ink,
    surfaceVariant = Skin.panel2,
    onSurfaceVariant = Skin.ink2,
    outline = Skin.ink,
    error = Skin.pink,
    onError = Skin.ink,
)

private val base = TextStyle(fontFamily = Mono, color = Skin.ink)

private val type = Typography(
    displaySmall = base.copy(fontSize = 34.sp, fontWeight = FontWeight.Bold),
    titleLarge = base.copy(fontSize = 18.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp),
    titleMedium = base.copy(fontSize = 15.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp),
    bodyLarge = base.copy(fontSize = 15.sp),
    bodyMedium = base.copy(fontSize = 13.sp),
    bodySmall = base.copy(fontSize = 11.sp, color = Skin.ink2),
    labelLarge = base.copy(fontSize = 13.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp),
    labelMedium = base.copy(fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp),
)

@Composable
fun ResampleTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = colors, typography = type, content = content)
}
