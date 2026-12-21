package dev.sputnik.radio

import android.content.Context
import android.os.Build
import android.provider.Settings
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.ui.platform.LocalContext
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

// Ink on a quiet ground: the pictures of stations and shows carry the colour, the app itself stays out of their way.
private val Ink = Color(0xFF161A2E)
private val Paper = Color(0xFFF2F3F5)

private val Night = darkColorScheme(
    background = Color(0xFF0F1117),
    onBackground = Paper,
    surface = Color(0xFF1A1D27),
    onSurface = Paper,
    surfaceContainerLowest = Color(0xFF0F1117),
    surfaceContainerLow = Color(0xFF1A1D27),
    surfaceContainer = Color(0xFF20232F),
    surfaceContainerHigh = Color(0xFF20232F),
    surfaceContainerHighest = Color(0xFF1A1D27),
    surfaceVariant = Color(0xFF282C3A),
    onSurfaceVariant = Color(0xFFB7BCCB),
    outline = Color(0xFF50566A),
    outlineVariant = Color(0xFF2E3242),
    primary = Paper,
    onPrimary = Ink,
    secondaryContainer = Color(0xFF32374A),
    onSecondaryContainer = Paper,
)
private val Day = lightColorScheme(
    background = Paper,
    onBackground = Ink,
    surface = Color.White,
    onSurface = Ink,
    surfaceContainerLowest = Paper,
    surfaceContainerLow = Color.White,
    surfaceContainer = Color.White,
    surfaceContainerHigh = Color.White,
    surfaceContainerHighest = Color.White,
    surfaceVariant = Color(0xFFE2E4EA),
    onSurfaceVariant = Color(0xFF4D5263),
    outline = Color(0xFF9FA4B3),
    outlineVariant = Color(0xFFDFE1E7),
    primary = Ink,
    onPrimary = Color.White,
    secondaryContainer = Color(0xFFE2E4EA),
    onSecondaryContainer = Ink,
)

/** Background and text colour of a station placeholder or recommendation tile. */
data class Tint(val container: Color, val content: Color)

private val nightTints = listOf(
    Tint(Color(0xFF1C3A5E), Color(0xFF9CCBFF)), Tint(Color(0xFF3F2A5C), Color(0xFFD5B8FF)),
    Tint(Color(0xFF14483F), Color(0xFF8FF2D2)), Tint(Color(0xFF5C2A3A), Color(0xFFFFB8C9)),
    Tint(Color(0xFF4A3A14), Color(0xFFFFDE8A)), Tint(Color(0xFF1E3F52), Color(0xFFA5E4FF)),
)
private val dayTints = listOf(
    Tint(Color(0xFFD7E8FF), Color(0xFF1B4F8F)), Tint(Color(0xFFEADCFF), Color(0xFF5B2E9E)),
    Tint(Color(0xFFCFF5E9), Color(0xFF0B6B55)), Tint(Color(0xFFFFD9E2), Color(0xFF8C2743)),
    Tint(Color(0xFFFFEBB8), Color(0xFF6B4E00)), Tint(Color(0xFFCFEFFF), Color(0xFF0F5573)),
)

/** The placeholder colours of the dark look, for pictures drawn outside the screen such as shortcut icons. */
internal val shortcutTints get() = nightTints

internal val LocalTints = staticCompositionLocalOf { nightTints }

@OptIn(ExperimentalTextApi::class)
private fun manrope(weight: FontWeight) = Font(
    R.font.manrope, weight,
    variationSettings = FontVariation.Settings(FontVariation.weight(weight.weight)),
)

/** One typeface for everything. It has Latin and Cyrillic letters, so German, English and Russian look alike. */
private val Manrope = FontFamily(
    manrope(FontWeight.Normal), manrope(FontWeight.Medium), manrope(FontWeight.SemiBold), manrope(FontWeight.Bold), manrope(FontWeight.ExtraBold),
)

private val type = Typography().run {
    fun TextStyle.set(weight: FontWeight? = null) = copy(fontFamily = Manrope, fontWeight = weight ?: fontWeight).flowing()
    copy(
        displayLarge = displayLarge.set(), displayMedium = displayMedium.set(), displaySmall = displaySmall.set(),
        headlineLarge = headlineLarge.set(FontWeight.ExtraBold),
        headlineMedium = headlineMedium.set(FontWeight.ExtraBold).copy(letterSpacing = (-0.5).sp),
        headlineSmall = headlineSmall.set(FontWeight.ExtraBold).copy(letterSpacing = (-0.5).sp),
        titleLarge = titleLarge.set(FontWeight.ExtraBold),
        titleMedium = titleMedium.set(FontWeight.ExtraBold).copy(fontSize = 20.sp, letterSpacing = (-0.2).sp),
        titleSmall = titleSmall.set(FontWeight.Bold),
        bodyLarge = bodyLarge.set(), bodyMedium = bodyMedium.set(), bodySmall = bodySmall.set(),
        labelLarge = labelLarge.set(FontWeight.Bold), labelMedium = labelMedium.set(FontWeight.SemiBold), labelSmall = labelSmall.set(FontWeight.SemiBold),
    )
}

/**
 * Text that has to wrap does so at syllables and hyphens, never in the middle of a word. Long German and
 * Russian words meet narrow phones and enlarged type every day; without this they are chopped at any letter.
 */
private fun TextStyle.flowing() = copy(hyphens = Hyphens.Auto, lineBreak = LineBreak.Paragraph)

@Composable
internal fun SputnikTheme(dark: Boolean, black: Boolean = false, calm: Boolean = false, wallpaper: Boolean = false, content: @Composable () -> Unit) {
    val context = LocalContext.current
    // Material You: on Android 12+ the listener may let the wallpaper set the colours; Sputnik's own are the default.
    val fromWallpaper = wallpaper && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val colours = when {
        fromWallpaper && dark && black -> dynamicDarkColorScheme(context).onBlack()
        fromWallpaper && dark -> dynamicDarkColorScheme(context)
        fromWallpaper -> dynamicLightColorScheme(context)
        dark && black -> Blackout
        dark -> Night
        else -> Day
    }
    // "Remove animations" in the system's accessibility settings asks for the same as the app's own switch.
    val still = calm || remember(context) { animationsRemoved(context) }
    CompositionLocalProvider(LocalTints provides if (dark) nightTints else dayTints, LocalCalm provides still) {
        MaterialTheme(colorScheme = colours, typography = type, content = content)
    }
}

internal fun animationsRemoved(context: Context): Boolean =
    Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f

private fun ColorScheme.onBlack() = copy(background = Color.Black, surface = Color(0xFF0C0C0C), surfaceContainerLowest = Color.Black)

/** The dark theme on a pure black ground: on OLED screens black pixels are switched off. */
private val Blackout = Night.copy(
    background = Color.Black,
    surface = Color(0xFF0C0C0C),
    surfaceContainerLowest = Color.Black,
    surfaceContainerLow = Color(0xFF0C0C0C),
    surfaceContainer = Color(0xFF141414),
    surfaceContainerHigh = Color(0xFF141414),
    surfaceContainerHighest = Color(0xFF0C0C0C),
    surfaceVariant = Color(0xFF1A1A1A),
)

/** True when the listener asked for less motion: no running titles, no sparkle. */
internal val LocalCalm = staticCompositionLocalOf { false }
