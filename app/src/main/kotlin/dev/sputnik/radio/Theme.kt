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

private val Night = darkColorScheme(
    background = Color(0xFF0B1020),
    onBackground = Color(0xFFEEF1FA),
    surface = Color(0xFF151B30),
    onSurface = Color(0xFFEEF1FA),
    surfaceContainerLowest = Color(0xFF0B1020),
    surfaceContainerLow = Color(0xFF151B30),
    surfaceContainer = Color(0xFF1B2340),
    surfaceContainerHigh = Color(0xFF1B2340),
    surfaceContainerHighest = Color(0xFF151B30),
    surfaceVariant = Color(0xFF1F2745),
    onSurfaceVariant = Color(0xFFA6AFCB),
    outline = Color(0xFF3A4570),
    outlineVariant = Color(0xFF262E4A),
    primary = Color(0xFF67F3CB),
    onPrimary = Color(0xFF06231E),
    secondaryContainer = Color(0xFF12332D),
    onSecondaryContainer = Color(0xFF67F3CB),
)
private val Day = lightColorScheme(
    background = Color(0xFFF5F6FB),
    onBackground = Color(0xFF141A2E),
    surface = Color.White,
    onSurface = Color(0xFF141A2E),
    surfaceContainerLowest = Color(0xFFF5F6FB),
    surfaceContainerLow = Color.White,
    surfaceContainer = Color.White,
    surfaceContainerHigh = Color.White,
    surfaceContainerHighest = Color.White,
    surfaceVariant = Color(0xFFE9ECF6),
    onSurfaceVariant = Color(0xFF5A6482),
    outline = Color(0xFFB4BCD4),
    outlineVariant = Color(0xFFDDE2F0),
    primary = Color(0xFF00695A),
    onPrimary = Color.White,
    secondaryContainer = Color(0xFFCFF5E9),
    onSecondaryContainer = Color(0xFF00493F),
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
private fun grotesk(weight: FontWeight) = Font(
    R.font.space_grotesk, weight,
    variationSettings = FontVariation.Settings(FontVariation.weight(weight.weight)),
)

private val Display = FontFamily(grotesk(FontWeight.Medium), grotesk(FontWeight.Bold))

/** Space Grotesk has no Cyrillic letters; headings in those languages use the system typeface in the same weight. */
private val cyrillicLanguages = setOf("ru", "uk", "be", "bg", "sr", "kk")

private fun typography(display: FontFamily) = Typography().run {
    copy(
        headlineMedium = headlineMedium.copy(fontFamily = display, fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp).flowing(),
        headlineSmall = headlineSmall.copy(fontFamily = display, fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp).flowing(),
        titleLarge = titleLarge.copy(fontFamily = display, fontWeight = FontWeight.Bold).flowing(),
        titleMedium = titleMedium.copy(fontFamily = display, fontWeight = FontWeight.Bold, fontSize = 18.sp).flowing(),
        titleSmall = titleSmall.flowing(),
        bodyLarge = bodyLarge.flowing(), bodyMedium = bodyMedium.flowing(), bodySmall = bodySmall.flowing(),
        labelLarge = labelLarge.flowing(), labelMedium = labelMedium.flowing(), labelSmall = labelSmall.flowing(),
    )
}

/**
 * Text that has to wrap does so at syllables and hyphens, never in the middle of a word. Long German and
 * Russian words meet narrow phones and enlarged type every day; without this they are chopped at any letter.
 */
private fun TextStyle.flowing() = copy(hyphens = Hyphens.Auto, lineBreak = LineBreak.Paragraph)

@Composable
internal fun SputnikTheme(dark: Boolean, black: Boolean = false, calm: Boolean = false, wallpaper: Boolean = false, content: @Composable () -> Unit) {
    val language = LocalConfiguration.current.locales[0].language
    val type = remember(language) { typography(if (language in cyrillicLanguages) FontFamily.Default else Display) }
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
