@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package dev.savar.rivedi

import android.content.Context
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.core.view.WindowCompat

/**
 * Look preferences (prefs `ui`), observable so the look switches immediately. Rivedi is dark only since 0.93.12 (the
 * owner's call: "a dark cinema, and the films are the light"; posters look wrong on white, and two looks doubled the
 * work on every screen). The one choice left is Pure black. An old `theme` pref (Auto / Light / Dark) is ignored.
 */
object ThemePrefs {
    var pureBlack by mutableStateOf(false)
        private set
    private var loaded = false

    private fun p(ctx: Context) = ctx.getSharedPreferences("ui", Context.MODE_PRIVATE)

    fun load(ctx: Context) {
        if (loaded) return
        loaded = true
        pureBlack = p(ctx).getBoolean("pure_black", false)
    }

    fun setPureBlack(ctx: Context, on: Boolean) {
        pureBlack = on
        p(ctx).edit().putBoolean("pure_black", on).apply()
    }

    /** Screenshots only. */
    fun force(pureBlack: Boolean) {
        loaded = true
        this.pureBlack = pureBlack
    }
}

/*
 * Rivedi's one scheme (0.48; dark only since 0.93.12), hand-picked, not seeded: the story cards' ink, cream and a touch
 * of coral. Surfaces carry no hue (`Brand.Ink` and neutral greys, each layer a step lighter: cards, windows, the search
 * bar), primary is cream (Log, Add, Save, selected chips and tabs), secondary and tertiary the same neutral grey. Coral
 * is in the scheme only as the error colour: otherwise it's the accent ([Accent]), for scores, pins, the mic,
 * waveforms, insights and small highlights. Text is cream, never pure white; muted text clears WCAG AA on every
 * surface. The rules and every hex value are in DESIGN.md. 0.47's coral-seeded tonal scheme tinted every surface pink
 * and peach; don't seed again.
 */
private val CreamText = Color(0xFFEDEBE7)

/** Only for what can't be undone (1.1.0): "Delete for good" and "Empty bin". Delete and Remove go to the bin, in cream. */
internal val DangerRed = Color(0xFFFF5C5C)

internal val RivediDark: ColorScheme = darkColorScheme(
    primary = Brand.Cream,
    onPrimary = Brand.Ink,
    primaryContainer = Color(0xFF2E2E31),
    onPrimaryContainer = CreamText,
    inversePrimary = Brand.Ink,
    secondary = Color(0xFFB4B3B0),
    onSecondary = Color(0xFF1A1A1C),
    secondaryContainer = Color(0xFF2C2C2F),
    onSecondaryContainer = CreamText,
    tertiary = Color(0xFFB4B3B0),
    onTertiary = Color(0xFF1A1A1C),
    tertiaryContainer = Color(0xFF2C2C2F),
    onTertiaryContainer = CreamText,
    background = Brand.Ink,
    onBackground = CreamText,
    surface = Brand.Ink,
    onSurface = CreamText,
    surfaceVariant = Color(0xFF2C2C2F),
    onSurfaceVariant = Color(0xFFAAA9A6),
    surfaceTint = Color.Transparent,
    inverseSurface = CreamText,
    inverseOnSurface = Color(0xFF1A1A1C),
    error = Brand.Coral,
    onError = Brand.Ink,
    errorContainer = Color(0xFF2C2C2F),
    onErrorContainer = Brand.Coral,
    outline = Color(0xFF7C7C7F),
    outlineVariant = Color(0xFF3A3A3D),
    scrim = Color.Black,
    surfaceBright = Color(0xFF353538),
    surfaceDim = Brand.Ink,
    surfaceContainerLowest = Color(0xFF0A0A0B),
    surfaceContainerLow = Color(0xFF151517),
    surfaceContainer = Color(0xFF1B1B1E),
    surfaceContainerHigh = Color(0xFF252528),
    surfaceContainerHighest = Color(0xFF303033),
)

/**
 * The accent and the selected look, beside the scheme: coral for scores, pins and small highlights, and cream for
 * whatever is selected and for the main action. The signature moments (mic,
 * recording, waveforms, insights, story cards) use `Brand` directly. One look only since 0.50 (no dynamic colour).
 */
@androidx.compose.runtime.Immutable
class Accents(
    val fill: Color, val onFill: Color, val text: Color,
    val selected: Color, val onSelected: Color,
    val action: Color, val onAction: Color,
)

internal val LocalAccents = androidx.compose.runtime.staticCompositionLocalOf {
    Accents(Brand.Coral, Brand.Ink, Brand.Coral, Brand.Cream, Brand.Ink, Brand.Cream, Brand.Ink)
}

object Accent {
    /** Fills, icons and large text: badges, pins. */
    val fill: Color @Composable get() = LocalAccents.current.fill
    /** Content on [fill]. */
    val onFill: Color @Composable get() = LocalAccents.current.onFill
    /** Small text in the accent: scores, highlight labels. */
    val text: Color @Composable get() = LocalAccents.current.text
    /** Selected chips, segments and tabs. */
    val selected: Color @Composable get() = LocalAccents.current.selected
    val onSelected: Color @Composable get() = LocalAccents.current.onSelected
    /** The main action (Log, Add): cream, ink on it. */
    val action: Color @Composable get() = LocalAccents.current.action
    val onAction: Color @Composable get() = LocalAccents.current.onAction
}

/** Filter chips in the selected look (cream, ink on it). */
@Composable
internal fun chipColors() = androidx.compose.material3.FilterChipDefaults.filterChipColors(
    selectedContainerColor = Accent.selected,
    selectedLabelColor = Accent.onSelected,
    selectedLeadingIconColor = Accent.onSelected,
    selectedTrailingIconColor = Accent.onSelected,
)

/** Segmented buttons in the selected look. */
@Composable
internal fun segmentColors() = androidx.compose.material3.SegmentedButtonDefaults.colors(
    activeContainerColor = Accent.selected,
    activeContentColor = Accent.onSelected,
)

/**
 * Pure black (Settings → Look, off by default): the page #000, the raised layers darkened to match but each still a
 * clear step above black (0.93.12: lighter than the siblings' recipe, so cards and windows stay distinguishable).
 * Glows and everything else unchanged.
 */
internal fun ColorScheme.pureBlack(): ColorScheme = copy(
    background = Color.Black,
    surface = Color.Black,
    surfaceDim = Color.Black,
    surfaceContainerLowest = Color.Black,
    surfaceContainerLow = lerp(Color.Black, surfaceContainerLow, 0.6f),
    surfaceContainer = lerp(Color.Black, surfaceContainer, 0.72f),
    surfaceContainerHigh = lerp(Color.Black, surfaceContainerHigh, 0.8f),
    surfaceContainerHighest = lerp(Color.Black, surfaceContainerHighest, 0.85f),
    surfaceVariant = lerp(Color.Black, surfaceVariant, 0.8f),
)

/**
 * The chosen sans on every style, the Expressive "emphasized" ones too (0.52): the Expressive components use those,
 * and before they kept the system font.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
private fun Typography.withFont(f: FontFamily): Typography {
    fun TextStyle.f() = copy(fontFamily = f)
    return copy(
        displayLarge = displayLarge.f(), displayMedium = displayMedium.f(), displaySmall = displaySmall.f(),
        headlineLarge = headlineLarge.f(), headlineMedium = headlineMedium.f(), headlineSmall = headlineSmall.f(),
        titleLarge = titleLarge.f(), titleMedium = titleMedium.f(), titleSmall = titleSmall.f(),
        bodyLarge = bodyLarge.f(), bodyMedium = bodyMedium.f(), bodySmall = bodySmall.f(),
        labelLarge = labelLarge.f(), labelMedium = labelMedium.f(), labelSmall = labelSmall.f(),
        displayLargeEmphasized = displayLargeEmphasized.f(), displayMediumEmphasized = displayMediumEmphasized.f(),
        displaySmallEmphasized = displaySmallEmphasized.f(), headlineLargeEmphasized = headlineLargeEmphasized.f(),
        headlineMediumEmphasized = headlineMediumEmphasized.f(), headlineSmallEmphasized = headlineSmallEmphasized.f(),
        titleLargeEmphasized = titleLargeEmphasized.f(), titleMediumEmphasized = titleMediumEmphasized.f(),
        titleSmallEmphasized = titleSmallEmphasized.f(), bodyLargeEmphasized = bodyLargeEmphasized.f(),
        bodyMediumEmphasized = bodyMediumEmphasized.f(), bodySmallEmphasized = bodySmallEmphasized.f(),
        labelLargeEmphasized = labelLargeEmphasized.f(), labelMediumEmphasized = labelMediumEmphasized.f(),
        labelSmallEmphasized = labelSmallEmphasized.f(),
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun RivediTheme(content: @Composable () -> Unit) {
    val ctx = LocalContext.current
    ThemePrefs.load(ctx)
    Fonts.load(ctx)
    // One look (0.50: no dynamic colour), and dark only (0.93.12): the same scheme whatever the phone's setting.
    val scheme = if (ThemePrefs.pureBlack) RivediDark.pureBlack() else RivediDark
    val accents = Accents(Brand.Coral, Brand.Ink, Brand.Coral, scheme.primary, scheme.onPrimary, scheme.primary, scheme.onPrimary)
    val font = Fonts.fontFamily
    val typography = remember(font) { font?.let { Typography().withFont(it) } ?: Typography() }
    val activity = ctx as? android.app.Activity
    val view = LocalView.current
    SideEffect {
        activity?.window?.let { w ->
            w.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(scheme.background.toArgb()))
            WindowCompat.getInsetsController(w, view).apply {
                // Light icons on the dark bars, always.
                isAppearanceLightStatusBars = false
                isAppearanceLightNavigationBars = false
            }
        }
    }
    MaterialExpressiveTheme(
        colorScheme = scheme,
        motionScheme = MotionScheme.expressive(),
        typography = typography,
    ) {
        androidx.compose.runtime.CompositionLocalProvider(LocalAccents provides accents, content = content)
    }
}
