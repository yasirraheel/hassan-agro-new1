package com.example.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import com.example.data.local.ThemeAppearanceMode
import kotlin.math.roundToInt

/**
 * Adaptive semantic colors that maintain crisp contrast in both Light and Dark modes
 * so status chips, P&L indicators, and warning banners never wash out or blend into surfaces.
 * Values follow the Mizan palette: green = positive, gold = warning, magenta = negative.
 */
data class AppSemanticColors(
    val positiveFg: Color,
    val positiveBg: Color,
    val warningFg: Color,
    val warningBg: Color,
    val negativeFg: Color,
    val negativeBg: Color,
    val scrim: Color,
    val onScrim: Color,
    val isDark: Boolean
) {
    // Short aliases used by the Mizan-style components.
    val positive: Color get() = positiveFg
    val warning: Color get() = warningFg
    val negative: Color get() = negativeFg
}

/**
 * Semantic colors are DERIVED from the active theme option (after brand
 * overrides), never fixed values: green family = positive, gold family =
 * warning, magenta family = negative, so a brand color change in
 * Settings flows into every status chip and indicator automatically.
 */
fun AppThemeOption.semanticColors(dark: Boolean): AppSemanticColors = if (dark) {
    AppSemanticColors(
        positiveFg = darkPrimaryColor,
        positiveBg = darkPrimaryContainerColor,
        warningFg = darkSecondaryColor,
        warningBg = darkSecondaryContainerColor,
        negativeFg = darkErrorColor,
        negativeBg = darkErrorContainerColor,
        scrim = darkBackgroundColor,
        onScrim = darkInkColor,
        isDark = true
    )
} else {
    AppSemanticColors(
        positiveFg = primaryColor,
        positiveBg = primaryContainerColor,
        warningFg = secondaryColor.darken(0.42f),
        warningBg = secondaryContainerColor,
        negativeFg = errorColor.darken(0.22f),
        negativeBg = errorContainerColor,
        scrim = darkBackgroundColor,
        onScrim = darkInkColor,
        isDark = false
    )
}

// ---- Color helpers (single place where shades are derived) ----

fun Color.darken(fraction: Float): Color {
    val f = fraction.coerceIn(0f, 1f)
    return Color(
        red = red * (1f - f),
        green = green * (1f - f),
        blue = blue * (1f - f),
        alpha = alpha
    )
}

fun Color.lighten(fraction: Float): Color {
    val f = fraction.coerceIn(0f, 1f)
    return Color(
        red = red + (1f - red) * f,
        green = green + (1f - green) * f,
        blue = blue + (1f - blue) * f,
        alpha = alpha
    )
}

/** Readable text color to place on top of this color. */
fun Color.readableOnColor(): Color =
    if (luminance() > 0.45f) Color(0xFF053523) else Color.White

fun Color.toHexString(): String =
    "%02X%02X%02X".format(
        (red * 255).roundToInt(),
        (green * 255).roundToInt(),
        (blue * 255).roundToInt()
    )

fun parseHexColor(hex: String?): Color? {
    val cleaned = hex?.trim()?.removePrefix("#").orEmpty()
    if (cleaned.length != 6) return null
    val value = cleaned.toLongOrNull(16) ?: return null
    return Color(0xFF000000L or value)
}

/**
 * One full color theme for the app. The default preset (key "OCEAN", the key
 * every existing business already has stored) is the Mizan palette, the same
 * locked brand colors as the Mizan app: green #04E762, gold #F5B700,
 * blue #00A1E4, magenta #DC0073, lime #89FC00. The other presets remain as
 * alternative looks a business can pick.
 *
 * Nothing here is the final word for the main brand colors: a user can
 * override the Primary, Accent, Info and Danger slots at runtime from
 * Settings > Brand Colors (stored in PreferencesStore), and
 * [withBrandOverrides] rebuilds the whole theme from those picks, so no
 * color in the app is ever hardcoded beyond this one file.
 */
data class AppThemeOption(
    val key: String,
    val label: String,
    val primaryColor: Color,
    val primaryContainerColor: Color,
    val onPrimaryContainerColor: Color,
    val darkPrimaryColor: Color,
    val darkPrimaryContainerColor: Color,
    val darkOnPrimaryContainerColor: Color,
    val secondaryColor: Color,
    val secondaryContainerColor: Color,
    val onSecondaryContainerColor: Color,
    val darkSecondaryColor: Color,
    val darkSecondaryContainerColor: Color,
    val tertiaryColor: Color,
    val tertiaryContainerColor: Color,
    val onTertiaryContainerColor: Color,
    val darkTertiaryColor: Color,
    val darkTertiaryContainerColor: Color,
    val backgroundColor: Color,
    val surfaceVariantColor: Color,
    val outlineVariantColor: Color,
    val heroStart: Color,
    val heroEnd: Color,
    val darkHeroStart: Color,
    val darkHeroEnd: Color,
    // Neutral system (ink, surfaces, outlines). Defaults keep the original
    // slate neutrals for the legacy presets; the Mizan preset overrides them
    // with its green ink family so text and surfaces match the brand.
    val surfaceColor: Color = PureCardSurface,
    val inkColor: Color = Color(0xFF111827),
    val inkMutedColor: Color = Color(0xFF475569),
    val outlineStrongColor: Color = Color(0xFF64748B),
    val onPrimaryColor: Color = Color.White,
    val onSecondaryColor: Color = Color.White,
    val onTertiaryColor: Color = Color.White,
    val errorColor: Color = CrimsonError,
    val onErrorColor: Color = CrimsonOnError,
    val errorContainerColor: Color = CrimsonErrorContainer,
    val onErrorContainerColor: Color = CrimsonOnErrorContainer,
    val darkBackgroundColor: Color = Color(0xFF0B1017),
    val darkSurfaceColor: Color = Color(0xFF141B25),
    val darkSurfaceVariantColor: Color = Color(0xFF1E2837),
    val darkInkColor: Color = Color(0xFFF1F5F9),
    val darkInkMutedColor: Color = Color(0xFF9FB0C7),
    val darkOutlineColor: Color = Color(0xFF475569),
    val darkOutlineVariantColor: Color = Color(0xFF2B3749),
    val darkOnPrimaryColor: Color = Color(0xFF07111E),
    val darkOnSecondaryColor: Color = Color(0xFF07111E),
    val darkOnTertiaryColor: Color = Color(0xFF061614),
    val darkErrorColor: Color = Color(0xFFF87171),
    val darkOnErrorColor: Color = Color(0xFF2D0A0A),
    val darkErrorContainerColor: Color = Color(0xFF47191D),
    val darkOnErrorContainerColor: Color = Color(0xFFFECACA)
) {
    fun toColorScheme(darkTheme: Boolean = false): ColorScheme =
        if (darkTheme) toDarkColorScheme() else toLightColorScheme()

    private fun toLightColorScheme(): ColorScheme = lightColorScheme(
        primary = primaryColor,
        onPrimary = onPrimaryColor,
        primaryContainer = primaryContainerColor,
        onPrimaryContainer = onPrimaryContainerColor,
        secondary = secondaryColor,
        onSecondary = onSecondaryColor,
        secondaryContainer = secondaryContainerColor,
        onSecondaryContainer = onSecondaryContainerColor,
        tertiary = tertiaryColor,
        onTertiary = onTertiaryColor,
        tertiaryContainer = tertiaryContainerColor,
        onTertiaryContainer = onTertiaryContainerColor,
        error = errorColor,
        onError = onErrorColor,
        errorContainer = errorContainerColor,
        onErrorContainer = onErrorContainerColor,
        background = backgroundColor,
        onBackground = inkColor,
        surface = surfaceColor,
        onSurface = inkColor,
        surfaceVariant = surfaceVariantColor,
        onSurfaceVariant = inkMutedColor,
        outline = outlineStrongColor,
        outlineVariant = outlineVariantColor,
        surfaceContainerLowest = surfaceColor,
        surfaceContainerLow = backgroundColor,
        surfaceContainer = surfaceVariantColor
    )

    private fun toDarkColorScheme(): ColorScheme = darkColorScheme(
        primary = darkPrimaryColor,
        onPrimary = darkOnPrimaryColor,
        primaryContainer = darkPrimaryContainerColor,
        onPrimaryContainer = darkOnPrimaryContainerColor,
        secondary = darkSecondaryColor,
        onSecondary = darkOnSecondaryColor,
        secondaryContainer = darkSecondaryContainerColor,
        onSecondaryContainer = darkInkColor,
        tertiary = darkTertiaryColor,
        onTertiary = darkOnTertiaryColor,
        tertiaryContainer = darkTertiaryContainerColor,
        onTertiaryContainer = darkInkColor,
        error = darkErrorColor,
        onError = darkOnErrorColor,
        errorContainer = darkErrorContainerColor,
        onErrorContainer = darkOnErrorContainerColor,
        // Carefully tiered dark surfaces so cards, dialogs, and chips NEVER merge with background
        background = darkBackgroundColor,
        onBackground = darkInkColor,
        surface = darkSurfaceColor,
        onSurface = darkInkColor,
        surfaceVariant = darkSurfaceVariantColor,
        onSurfaceVariant = darkInkMutedColor,
        outline = darkOutlineColor,
        outlineVariant = darkOutlineVariantColor,
        surfaceContainerLowest = darkSurfaceColor,
        surfaceContainerLow = darkSurfaceColor,
        surfaceContainer = darkSurfaceVariantColor,
        surfaceContainerHigh = darkSurfaceVariantColor.lighten(0.07f),
        surfaceContainerHighest = darkSurfaceVariantColor.lighten(0.14f)
    )

    fun primaryAndroidColorInt(): Int = primaryColor.toArgb()
    fun softAndroidColorInt(): Int = primaryContainerColor.toArgb()
    fun paperAndroidColorInt(): Int = surfaceColor.toArgb()
    fun backdropAndroidColorInt(): Int = backgroundColor.toArgb()
    fun surfaceAltAndroidColorInt(): Int = surfaceVariantColor.toArgb()
    fun inkAndroidColorInt(): Int = inkColor.toArgb()
    fun inkMutedAndroidColorInt(): Int = inkMutedColor.toArgb()
    fun borderAndroidColorInt(): Int = outlineVariantColor.toArgb()
    fun borderStrongAndroidColorInt(): Int = outlineStrongColor.toArgb()
    fun positiveAndroidColorInt(): Int = primaryColor.toArgb()
    fun positiveBgAndroidColorInt(): Int = primaryContainerColor.toArgb()
    fun warningAndroidColorInt(): Int = secondaryColor.darken(0.42f).toArgb()
    fun warningBgAndroidColorInt(): Int = secondaryContainerColor.toArgb()
    fun negativeAndroidColorInt(): Int = errorColor.darken(0.22f).toArgb()
    fun negativeBgAndroidColorInt(): Int = errorContainerColor.toArgb()

    /** The effective color of one brand slot, for the Settings swatch UI. */
    fun brandSlotColor(slot: String, dark: Boolean): Color = when (slot) {
        BrandSlotPrimary -> if (dark) darkPrimaryColor else primaryColor
        BrandSlotSecondary -> if (dark) darkSecondaryColor else secondaryColor
        BrandSlotTertiary -> if (dark) darkTertiaryColor else tertiaryColor
        BrandSlotError -> if (dark) darkErrorColor else errorColor
        else -> primaryColor
    }

    /**
     * Returns a copy of this theme rebuilt around the user's brand color
     * picks (slot key -> "RRGGBB"). Containers, hero gradients and readable
     * on-colors are derived from the picked color, so one pick re-skins the
     * whole app coherently in both light and dark themes.
     */
    fun withBrandOverrides(overrides: Map<String, String>): AppThemeOption {
        if (overrides.isEmpty()) return this
        var result = this
        parseHexColor(overrides[BrandSlotPrimary])?.let { c ->
            result = result.copy(
                primaryColor = c,
                primaryContainerColor = c.lighten(0.86f),
                onPrimaryContainerColor = c.darken(0.55f),
                darkPrimaryColor = c.lighten(0.18f),
                darkPrimaryContainerColor = c.darken(0.62f),
                darkOnPrimaryContainerColor = c.lighten(0.82f),
                onPrimaryColor = c.readableOnColor(),
                darkOnPrimaryColor = c.lighten(0.18f).readableOnColor(),
                heroStart = c.darken(0.45f),
                heroEnd = c,
                darkHeroStart = c.darken(0.78f),
                darkHeroEnd = c.darken(0.45f)
            )
        }
        parseHexColor(overrides[BrandSlotSecondary])?.let { c ->
            result = result.copy(
                secondaryColor = c,
                secondaryContainerColor = c.lighten(0.84f),
                onSecondaryContainerColor = c.darken(0.6f),
                darkSecondaryColor = c.lighten(0.12f),
                darkSecondaryContainerColor = c.darken(0.6f),
                onSecondaryColor = c.readableOnColor(),
                darkOnSecondaryColor = c.lighten(0.12f).readableOnColor()
            )
        }
        parseHexColor(overrides[BrandSlotTertiary])?.let { c ->
            result = result.copy(
                tertiaryColor = c,
                tertiaryContainerColor = c.lighten(0.86f),
                onTertiaryContainerColor = c.darken(0.58f),
                darkTertiaryColor = c.lighten(0.15f),
                darkTertiaryContainerColor = c.darken(0.6f),
                onTertiaryColor = c.readableOnColor(),
                darkOnTertiaryColor = c.lighten(0.15f).readableOnColor()
            )
        }
        parseHexColor(overrides[BrandSlotError])?.let { c ->
            result = result.copy(
                errorColor = c,
                onErrorColor = c.readableOnColor(),
                errorContainerColor = c.lighten(0.86f),
                onErrorContainerColor = c.darken(0.55f),
                darkErrorColor = c.lighten(0.16f),
                darkOnErrorColor = c.lighten(0.16f).readableOnColor(),
                darkErrorContainerColor = c.darken(0.6f),
                darkOnErrorContainerColor = c.lighten(0.82f)
            )
        }
        return result
    }

    companion object {
        // Default preset. The key stays "OCEAN" because every existing
        // business already stores that key; only the look changed, to the
        // Mizan palette.
        val OCEAN = AppThemeOption(
            key = "OCEAN",
            label = "Mizan Green",
            primaryColor = Color(0xFF038C3F),
            primaryContainerColor = Color(0xFFDFF7E8),
            onPrimaryContainerColor = Color(0xFF053523),
            darkPrimaryColor = Color(0xFF2BE37F),
            darkPrimaryContainerColor = Color(0xFF07492E),
            darkOnPrimaryContainerColor = Color(0xFFBFE9CF),
            secondaryColor = Color(0xFFF5B700),
            secondaryContainerColor = Color(0xFFFDEFC3),
            onSecondaryContainerColor = Color(0xFF3A2A00),
            darkSecondaryColor = Color(0xFFF5B700),
            darkSecondaryContainerColor = Color(0xFF4A3600),
            tertiaryColor = Color(0xFF00A1E4),
            tertiaryContainerColor = Color(0xFFD9F1FD),
            onTertiaryContainerColor = Color(0xFF063A52),
            darkTertiaryColor = Color(0xFF33B5EC),
            darkTertiaryContainerColor = Color(0xFF07374D),
            backgroundColor = Color(0xFFF2FDF4),
            surfaceVariantColor = Color(0xFFEAFBF0),
            outlineVariantColor = Color(0xFFF7D774),
            heroStart = Color(0xFF053523),
            heroEnd = Color(0xFF038C3F),
            darkHeroStart = Color(0xFF02180E),
            darkHeroEnd = Color(0xFF07492E),
            surfaceColor = Color(0xFFFDFFFD),
            inkColor = Color(0xFF053523),
            inkMutedColor = Color(0xFF47624F),
            outlineStrongColor = Color(0xFF6FA287),
            onSecondaryColor = Color(0xFF053523),
            darkBackgroundColor = Color(0xFF02180E),
            darkSurfaceColor = Color(0xFF053523),
            darkSurfaceVariantColor = Color(0xFF07492E),
            darkInkColor = Color(0xFFF2FDF4),
            darkInkMutedColor = Color(0xFFBFE9CF),
            darkOutlineColor = Color(0xFF3E7D5A),
            darkOutlineVariantColor = Color(0xFF8A6D1F),
            darkOnPrimaryColor = Color(0xFF02180E),
            darkOnSecondaryColor = Color(0xFF02180E),
            darkOnTertiaryColor = Color(0xFF02180E),
            darkErrorColor = Color(0xFFF06BA8),
            darkOnErrorColor = Color(0xFF2A0016),
            darkErrorContainerColor = Color(0xFF4D0A2C),
            darkOnErrorContainerColor = Color(0xFFFBDCEC)
        )
        // EMERALD carries the same Mizan palette as OCEAN: agriculture
        // businesses were created on this preset, so it must land on the
        // new look too, not stay on the old agri colors.
        val EMERALD = AppThemeOption(
            key = "EMERALD",
            label = "Emerald Green",
            primaryColor = Color(0xFF038C3F),
            primaryContainerColor = Color(0xFFDFF7E8),
            onPrimaryContainerColor = Color(0xFF053523),
            darkPrimaryColor = Color(0xFF2BE37F),
            darkPrimaryContainerColor = Color(0xFF07492E),
            darkOnPrimaryContainerColor = Color(0xFFBFE9CF),
            secondaryColor = Color(0xFFF5B700),
            secondaryContainerColor = Color(0xFFFDEFC3),
            onSecondaryContainerColor = Color(0xFF3A2A00),
            darkSecondaryColor = Color(0xFFF5B700),
            darkSecondaryContainerColor = Color(0xFF4A3600),
            tertiaryColor = Color(0xFF00A1E4),
            tertiaryContainerColor = Color(0xFFD9F1FD),
            onTertiaryContainerColor = Color(0xFF063A52),
            darkTertiaryColor = Color(0xFF33B5EC),
            darkTertiaryContainerColor = Color(0xFF07374D),
            backgroundColor = Color(0xFFF2FDF4),
            surfaceVariantColor = Color(0xFFEAFBF0),
            outlineVariantColor = Color(0xFFF7D774),
            heroStart = Color(0xFF053523),
            heroEnd = Color(0xFF038C3F),
            darkHeroStart = Color(0xFF02180E),
            darkHeroEnd = Color(0xFF07492E),
            surfaceColor = Color(0xFFFDFFFD),
            inkColor = Color(0xFF053523),
            inkMutedColor = Color(0xFF47624F),
            outlineStrongColor = Color(0xFF6FA287),
            onSecondaryColor = Color(0xFF053523),
            darkBackgroundColor = Color(0xFF02180E),
            darkSurfaceColor = Color(0xFF053523),
            darkSurfaceVariantColor = Color(0xFF07492E),
            darkInkColor = Color(0xFFF2FDF4),
            darkInkMutedColor = Color(0xFFBFE9CF),
            darkOutlineColor = Color(0xFF3E7D5A),
            darkOutlineVariantColor = Color(0xFF8A6D1F),
            darkOnPrimaryColor = Color(0xFF02180E),
            darkOnSecondaryColor = Color(0xFF02180E),
            darkOnTertiaryColor = Color(0xFF02180E),
            darkErrorColor = Color(0xFFF06BA8),
            darkOnErrorColor = Color(0xFF2A0016),
            darkErrorContainerColor = Color(0xFF4D0A2C),
            darkOnErrorContainerColor = Color(0xFFFBDCEC)
        )
        val INDIGO = AppThemeOption(
            key = "INDIGO",
            label = "Royal Indigo",
            primaryColor = Color(0xFF4338CA),
            primaryContainerColor = Color(0xFFE0E7FF),
            onPrimaryContainerColor = Color(0xFF1E1B4B),
            darkPrimaryColor = Color(0xFF818CF8),
            darkPrimaryContainerColor = Color(0xFF21204C),
            darkOnPrimaryContainerColor = Color(0xFFE0E7FF),
            secondaryColor = Color(0xFF7C3AED),
            secondaryContainerColor = Color(0xFFEDE9FE),
            onSecondaryContainerColor = Color(0xFF2E1065),
            darkSecondaryColor = Color(0xFFA78BFA),
            darkSecondaryContainerColor = Color(0xFF281C47),
            tertiaryColor = Color(0xFF0369A1),
            tertiaryContainerColor = Color(0xFFE0F2FE),
            onTertiaryContainerColor = Color(0xFF082F49),
            darkTertiaryColor = Color(0xFF38BDF8),
            darkTertiaryContainerColor = Color(0xFF102A3E),
            backgroundColor = Color(0xFFF6F6FC),
            surfaceVariantColor = Color(0xFFECECF8),
            outlineVariantColor = Color(0xFFD7D8EE),
            heroStart = Color(0xFF312E81),
            heroEnd = Color(0xFF5B4BDB),
            darkHeroStart = Color(0xFF1E1B4B),
            darkHeroEnd = Color(0xFF4338CA)
        )
        val AMBER = AppThemeOption(
            key = "AMBER",
            label = "Warm Amber",
            primaryColor = Color(0xFFB45309),
            primaryContainerColor = Color(0xFFFEF3C7),
            onPrimaryContainerColor = Color(0xFF451A03),
            darkPrimaryColor = Color(0xFFF59E0B),
            darkPrimaryContainerColor = Color(0xFF38240E),
            darkOnPrimaryContainerColor = Color(0xFFFEF3C7),
            secondaryColor = Color(0xFFC2410C),
            secondaryContainerColor = Color(0xFFFFEDD5),
            onSecondaryContainerColor = Color(0xFF431407),
            darkSecondaryColor = Color(0xFFFB923C),
            darkSecondaryContainerColor = Color(0xFF3B1E11),
            tertiaryColor = Color(0xFF0F766E),
            tertiaryContainerColor = Color(0xFFCCFBF1),
            onTertiaryContainerColor = Color(0xFF042F2E),
            darkTertiaryColor = Color(0xFF2DD4BF),
            darkTertiaryContainerColor = Color(0xFF10302E),
            backgroundColor = Color(0xFFFCF9F4),
            surfaceVariantColor = Color(0xFFF4EDE1),
            outlineVariantColor = Color(0xFFE6D8C3),
            heroStart = Color(0xFF92400E),
            heroEnd = Color(0xFFD97706),
            darkHeroStart = Color(0xFF542508),
            darkHeroEnd = Color(0xFFB45309)
        )
        val CRIMSON = AppThemeOption(
            key = "CRIMSON",
            label = "Ruby Red",
            primaryColor = Color(0xFFB91C1C),
            primaryContainerColor = Color(0xFFFEE2E2),
            onPrimaryContainerColor = Color(0xFF450A0A),
            darkPrimaryColor = Color(0xFFF87171),
            darkPrimaryContainerColor = Color(0xFF3F161A),
            darkOnPrimaryContainerColor = Color(0xFFFEE2E2),
            secondaryColor = Color(0xFFD97706),
            secondaryContainerColor = Color(0xFFFEF3C7),
            onSecondaryContainerColor = Color(0xFF451A03),
            darkSecondaryColor = Color(0xFFFBBF24),
            darkSecondaryContainerColor = Color(0xFF332610),
            tertiaryColor = Color(0xFF334155),
            tertiaryContainerColor = Color(0xFFE2E8F0),
            onTertiaryContainerColor = Color(0xFF0F172A),
            darkTertiaryColor = Color(0xFF94A3B8),
            darkTertiaryContainerColor = Color(0xFF1E293B),
            backgroundColor = Color(0xFFFCF6F6),
            surfaceVariantColor = Color(0xFFF5EAEA),
            outlineVariantColor = Color(0xFFE6D2D2),
            heroStart = Color(0xFF881337),
            heroEnd = Color(0xFFDC2626),
            darkHeroStart = Color(0xFF5C1124),
            darkHeroEnd = Color(0xFFB91C1C)
        )
        val TEAL = AppThemeOption(
            key = "TEAL",
            label = "Deep Teal",
            primaryColor = Color(0xFF0F766E),
            primaryContainerColor = Color(0xFFCCFBF1),
            onPrimaryContainerColor = Color(0xFF042F2E),
            darkPrimaryColor = Color(0xFF2DD4BF),
            darkPrimaryContainerColor = Color(0xFF103230),
            darkOnPrimaryContainerColor = Color(0xFFCCFBF1),
            secondaryColor = Color(0xFF0284C7),
            secondaryContainerColor = Color(0xFFE0F2FE),
            onSecondaryContainerColor = Color(0xFF0C4A6E),
            darkSecondaryColor = Color(0xFF38BDF8),
            darkSecondaryContainerColor = Color(0xFF102A3E),
            tertiaryColor = Color(0xFFB45309),
            tertiaryContainerColor = Color(0xFFFEF3C7),
            onTertiaryContainerColor = Color(0xFF451A03),
            darkTertiaryColor = Color(0xFFFBBF24),
            darkTertiaryContainerColor = Color(0xFF332610),
            backgroundColor = Color(0xFFF3FAF9),
            surfaceVariantColor = Color(0xFFE6F3F1),
            outlineVariantColor = Color(0xFFCDE2DF),
            heroStart = Color(0xFF115E59),
            heroEnd = Color(0xFF0D9488),
            darkHeroStart = Color(0xFF0B3B38),
            darkHeroEnd = Color(0xFF0F766E)
        )
        val VIOLET = AppThemeOption(
            key = "VIOLET",
            label = "Electric Violet",
            primaryColor = Color(0xFF7C3AED),
            primaryContainerColor = Color(0xFFEDE9FE),
            onPrimaryContainerColor = Color(0xFF2E1065),
            darkPrimaryColor = Color(0xFFA78BFA),
            darkPrimaryContainerColor = Color(0xFF2B1D4E),
            darkOnPrimaryContainerColor = Color(0xFFEDE9FE),
            secondaryColor = Color(0xFFDB2777),
            secondaryContainerColor = Color(0xFFFCE7F3),
            onSecondaryContainerColor = Color(0xFF500724),
            darkSecondaryColor = Color(0xFFF472B6),
            darkSecondaryContainerColor = Color(0xFF3E182B),
            tertiaryColor = Color(0xFF0284C7),
            tertiaryContainerColor = Color(0xFFE0F2FE),
            onTertiaryContainerColor = Color(0xFF0C4A6E),
            darkTertiaryColor = Color(0xFF38BDF8),
            darkTertiaryContainerColor = Color(0xFF102A3E),
            backgroundColor = Color(0xFFF9F7FD),
            surfaceVariantColor = Color(0xFFF0EBFA),
            outlineVariantColor = Color(0xFFDDD4F0),
            heroStart = Color(0xFF5B21B6),
            heroEnd = Color(0xFF8B5CF6),
            darkHeroStart = Color(0xFF3B157A),
            darkHeroEnd = Color(0xFF6D28D9)
        )
        val ROSE = AppThemeOption(
            key = "ROSE",
            label = "Velvet Rose",
            primaryColor = Color(0xFFBE185D),
            primaryContainerColor = Color(0xFFFCE7F3),
            onPrimaryContainerColor = Color(0xFF500724),
            darkPrimaryColor = Color(0xFFF472B6),
            darkPrimaryContainerColor = Color(0xFF3E162A),
            darkOnPrimaryContainerColor = Color(0xFFFCE7F3),
            secondaryColor = Color(0xFF9333EA),
            secondaryContainerColor = Color(0xFFF3E8FF),
            onSecondaryContainerColor = Color(0xFF3B0764),
            darkSecondaryColor = Color(0xFFC084FC),
            darkSecondaryContainerColor = Color(0xFF2D1942),
            tertiaryColor = Color(0xFF0F766E),
            tertiaryContainerColor = Color(0xFFCCFBF1),
            onTertiaryContainerColor = Color(0xFF042F2E),
            darkTertiaryColor = Color(0xFF2DD4BF),
            darkTertiaryContainerColor = Color(0xFF103230),
            backgroundColor = Color(0xFFFDF6F9),
            surfaceVariantColor = Color(0xFFF7EBF1),
            outlineVariantColor = Color(0xFFE8D1DD),
            heroStart = Color(0xFF831843),
            heroEnd = Color(0xFFDB2777),
            darkHeroStart = Color(0xFF54102D),
            darkHeroEnd = Color(0xFFBE185D)
        )
        val SLATE = AppThemeOption(
            key = "SLATE",
            label = "Obsidian Slate",
            primaryColor = Color(0xFF1E293B),
            primaryContainerColor = Color(0xFFE2E8F0),
            onPrimaryContainerColor = Color(0xFF0F172A),
            darkPrimaryColor = Color(0xFF94A3B8),
            darkPrimaryContainerColor = Color(0xFF232E3F),
            darkOnPrimaryContainerColor = Color(0xFFF1F5F9),
            secondaryColor = Color(0xFF0284C7),
            secondaryContainerColor = Color(0xFFE0F2FE),
            onSecondaryContainerColor = Color(0xFF0C4A6E),
            darkSecondaryColor = Color(0xFF38BDF8),
            darkSecondaryContainerColor = Color(0xFF102A3E),
            tertiaryColor = Color(0xFF0D9488),
            tertiaryContainerColor = Color(0xFFCCFBF1),
            onTertiaryContainerColor = Color(0xFF042F2E),
            darkTertiaryColor = Color(0xFF2DD4BF),
            darkTertiaryContainerColor = Color(0xFF103230),
            backgroundColor = Color(0xFFF6F7F9),
            surfaceVariantColor = Color(0xFFEAEEF3),
            outlineVariantColor = Color(0xFFD3DCE6),
            heroStart = Color(0xFF0F172A),
            heroEnd = Color(0xFF334155),
            darkHeroStart = Color(0xFF111827),
            darkHeroEnd = Color(0xFF273549)
        )
        val GOLD = AppThemeOption(
            key = "GOLD",
            label = "Royal Gold",
            primaryColor = Color(0xFF9A6700),
            primaryContainerColor = Color(0xFFFEF3C7),
            onPrimaryContainerColor = Color(0xFF3B2400),
            darkPrimaryColor = Color(0xFFFACC15),
            darkPrimaryContainerColor = Color(0xFF362B0E),
            darkOnPrimaryContainerColor = Color(0xFFFEF9C3),
            secondaryColor = Color(0xFF1E3A8A),
            secondaryContainerColor = Color(0xFFDBEAFE),
            onSecondaryContainerColor = Color(0xFF172554),
            darkSecondaryColor = Color(0xFF60A5FA),
            darkSecondaryContainerColor = Color(0xFF172B4D),
            tertiaryColor = Color(0xFF15803D),
            tertiaryContainerColor = Color(0xFFDCFCE7),
            onTertiaryContainerColor = Color(0xFF052E16),
            darkTertiaryColor = Color(0xFF4ADE80),
            darkTertiaryContainerColor = Color(0xFF11311E),
            backgroundColor = Color(0xFFFCFAF5),
            surfaceVariantColor = Color(0xFFF4EFE4),
            outlineVariantColor = Color(0xFFE4DAC6),
            heroStart = Color(0xFF713F12),
            heroEnd = Color(0xFFCA8A04),
            darkHeroStart = Color(0xFF4A2B09),
            darkHeroEnd = Color(0xFFA16207)
        )

        val entries: List<AppThemeOption> = listOf(
            OCEAN, EMERALD, INDIGO, AMBER, CRIMSON, TEAL, VIOLET, ROSE, SLATE, GOLD
        )

        fun fromKey(key: String?): AppThemeOption =
            entries.firstOrNull { it.key.equals(key?.trim(), ignoreCase = true) } ?: OCEAN
    }
}

// Brand color slots a user can override from Settings > Brand Colors.
const val BrandSlotPrimary = "primary"
const val BrandSlotSecondary = "secondary"
const val BrandSlotTertiary = "tertiary"
const val BrandSlotError = "error"

data class BrandColorSlot(
    val key: String,
    val label: String,
    val swatches: List<String>
)

val BrandColorSlots = listOf(
    BrandColorSlot(
        key = BrandSlotPrimary,
        label = "Primary",
        swatches = listOf("038C3F", "04E762", "1B6B3A", "0D47A1", "4338CA", "0F766E", "B45309", "B91C1C", "1E293B", "9A6700")
    ),
    BrandColorSlot(
        key = BrandSlotSecondary,
        label = "Accent",
        swatches = listOf("F5B700", "F59E0B", "B86B14", "DC0073", "0284C7", "7C3AED", "BE185D", "C2410C")
    ),
    BrandColorSlot(
        key = BrandSlotTertiary,
        label = "Info",
        swatches = listOf("00A1E4", "0284C7", "1E6570", "0F766E", "4338CA", "65A30D", "B45309")
    ),
    BrandColorSlot(
        key = BrandSlotError,
        label = "Danger",
        swatches = listOf("DC0073", "B91C1C", "C62828", "BE185D", "9F1239", "7C2D12")
    )
)

val LocalAppThemeOption = staticCompositionLocalOf { AppThemeOption.OCEAN }
val LocalSemanticColors = staticCompositionLocalOf { AppThemeOption.OCEAN.semanticColors(false) }

// One shape system for the whole app, Mizan style: slight rounding only,
// never pill-shaped controls.
val HassanAgroShapes = Shapes(
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(20.dp)
)

@Composable
fun HassanAgroTheme(
    themeKey: String = AppThemeOption.OCEAN.key,
    appearanceMode: ThemeAppearanceMode = ThemeAppearanceMode.SYSTEM,
    brandOverrides: Map<String, String> = emptyMap(),
    content: @Composable () -> Unit
) {
    val systemDark = isSystemInDarkTheme()
    val useDarkTheme = when (appearanceMode) {
        ThemeAppearanceMode.SYSTEM -> systemDark
        ThemeAppearanceMode.LIGHT -> false
        ThemeAppearanceMode.DARK -> true
    }
    val option = AppThemeOption.fromKey(themeKey).withBrandOverrides(brandOverrides)
    val semanticColors = option.semanticColors(useDarkTheme)
    val view = LocalView.current

    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = !useDarkTheme
                controller.isAppearanceLightNavigationBars = !useDarkTheme
            }
        }
    }

    CompositionLocalProvider(
        LocalAppThemeOption provides option,
        LocalSemanticColors provides semanticColors
    ) {
        MaterialTheme(
            colorScheme = option.toColorScheme(darkTheme = useDarkTheme),
            typography = Typography,
            shapes = HassanAgroShapes,
            content = content
        )
    }
}
