package app.nocturne.ui.theme

import androidx.compose.ui.graphics.luminance
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material.ripple.RippleAlpha
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.material3.RippleConfiguration
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.nocturne.data.DesignStyle
import app.nocturne.data.Settings
import app.nocturne.data.ThemeMode
import app.nocturne.ui.kit.LocalDesignStyle
import app.nocturne.ui.christian.christianSerif
import app.nocturne.ui.christian.palette
import app.nocturne.ui.kit.LocalPixelIcons
import com.materialkolor.PaletteStyle
import com.materialkolor.rememberDynamicColorScheme

val LocalDarkTheme = staticCompositionLocalOf { true }
val LocalBackdrop = staticCompositionLocalOf { false }
// the playing song's accent, so nested themes (player, mini player) keep it
val LocalSongAccent = staticCompositionLocalOf<Color?> { null }

val AccentPresets = listOf(
    0xFF7C5CFF, 0xFF4F7BFF, 0xFF00A6A6, 0xFF2E9E5B, 0xFFE0A100,
    0xFFFF6B3D, 0xFFE5397A, 0xFFB04EDB, 0xFF8D9AA5, 0xFFD32F2F,
)

@Composable
expect fun platformDynamicColorScheme(dark: Boolean): ColorScheme?

expect fun platformAccentColor(): Color?

private val NocturneShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(30.dp),
)

private val FluentShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(4.dp),
    medium = RoundedCornerShape(8.dp),
    large = RoundedCornerShape(8.dp),
    extraLarge = RoundedCornerShape(8.dp),
)

private val ArchShapes = Shapes(
    extraSmall = RoundedCornerShape(0.dp),
    small = RoundedCornerShape(0.dp),
    medium = RoundedCornerShape(0.dp),
    large = RoundedCornerShape(0.dp),
    extraLarge = RoundedCornerShape(0.dp),
)

// Arch: terminal look, monospace everywhere, flat weights, compact ramp.
private fun archTypography(font: String = "default"): Typography {
    val mono = (if (font == "default") null else fontFamilyOf(font)) ?: androidx.compose.ui.text.font.FontFamily.Monospace
    val p = Typography()
    fun TextStyle.tui(size: Int, line: Int, weight: FontWeight = FontWeight.Normal) =
        copy(fontFamily = mono, fontSize = size.sp, lineHeight = line.sp, fontWeight = weight, letterSpacing = 0.sp)
    return Typography(
        displayLarge = p.displayLarge.tui(40, 48, FontWeight.Bold),
        displayMedium = p.displayMedium.tui(32, 40, FontWeight.Bold),
        displaySmall = p.displaySmall.tui(28, 36, FontWeight.Bold),
        headlineLarge = p.headlineLarge.tui(24, 32, FontWeight.Bold),
        headlineMedium = p.headlineMedium.tui(22, 30, FontWeight.Bold),
        headlineSmall = p.headlineSmall.tui(18, 26, FontWeight.Bold),
        titleLarge = p.titleLarge.tui(17, 24, FontWeight.Bold),
        titleMedium = p.titleMedium.tui(14, 20, FontWeight.Bold),
        titleSmall = p.titleSmall.tui(13, 19, FontWeight.Bold),
        bodyLarge = p.bodyLarge.tui(14, 21),
        bodyMedium = p.bodyMedium.tui(13, 20),
        bodySmall = p.bodySmall.tui(12, 17),
        labelLarge = p.labelLarge.tui(13, 19),
        labelMedium = p.labelMedium.tui(12, 17),
        labelSmall = p.labelSmall.tui(11, 15),
    )
}

// Gruvbox: warm terminal palette; a user-picked accent replaces the yellow.
private fun archColorScheme(base: ColorScheme, dark: Boolean, accent: Color?): ColorScheme {
    val bg = if (dark) Color(0xFF282828) else Color(0xFFFBF1C7)
    val bg1 = if (dark) Color(0xFF32302F) else Color(0xFFF2E5BC)
    val bg2 = if (dark) Color(0xFF3C3836) else Color(0xFFEBDBB2)
    val bg3 = if (dark) Color(0xFF504945) else Color(0xFFD5C4A1)
    val fg = if (dark) Color(0xFFEBDBB2) else Color(0xFF3C3836)
    val fg2 = if (dark) Color(0xFFA89984) else Color(0xFF7C6F64)
    val yellow = accent ?: if (dark) Color(0xFFFABD2F) else Color(0xFFB57614)
    val orange = if (dark) Color(0xFFFE8019) else Color(0xFFAF3A03)
    val aqua = if (dark) Color(0xFF8EC07C) else Color(0xFF427B58)
    val red = if (dark) Color(0xFFFB4934) else Color(0xFF9D0006)
    val ink = if (dark) Color(0xFF282828) else Color(0xFFFBF1C7)
    return base.copy(
        primary = yellow, onPrimary = ink, primaryContainer = bg2, onPrimaryContainer = yellow, inversePrimary = yellow,
        secondary = orange, onSecondary = ink, secondaryContainer = bg2, onSecondaryContainer = orange,
        tertiary = aqua, onTertiary = ink, tertiaryContainer = bg2, onTertiaryContainer = aqua,
        background = bg, onBackground = fg, surface = bg, onSurface = fg,
        surfaceVariant = bg2, onSurfaceVariant = fg2, surfaceTint = Color.Transparent,
        inverseSurface = fg, inverseOnSurface = bg,
        error = red, onError = ink, errorContainer = bg2, onErrorContainer = red,
        outline = Color(0xFF928374), outlineVariant = bg3, scrim = Color.Black,
        surfaceBright = bg2, surfaceDim = bg,
        surfaceContainerLowest = bg, surfaceContainerLow = bg1, surfaceContainer = bg1,
        // one shade off bg2, so contentColorFor gives cards fg instead of the accent
        surfaceContainerHigh = if (dark) Color(0xFF3C3837) else Color(0xFFEBDBB3), surfaceContainerHighest = bg3,
    )
}

// Linux: night-violet glass over a Hyprland-style gradient wallpaper, pink→cyan accents.
private fun linuxColorScheme(base: ColorScheme, accent: Color?): ColorScheme {
    val bg = Color(0xFF0D0B14)
    val fg = Color(0xFFECEAF5)
    val pink = accent ?: Color(0xFFEE66FF)
    return base.copy(
        primary = pink, onPrimary = Color(0xFF16101F), primaryContainer = Color(0xFF2A1F3A), onPrimaryContainer = pink, inversePrimary = pink,
        secondary = Color(0xFF33CCFF), onSecondary = Color(0xFF07121A), secondaryContainer = Color(0xFF1B2A3A), onSecondaryContainer = Color(0xFF33CCFF),
        tertiary = Color(0xFF9ECE6A), onTertiary = Color(0xFF0E1408), tertiaryContainer = Color(0xFF1E2A18), onTertiaryContainer = Color(0xFF9ECE6A),
        background = bg, onBackground = fg, surface = Color(0xFF14111F), onSurface = fg,
        surfaceVariant = Color(0xFF221D31), onSurfaceVariant = Color(0xFF8F8BA8), surfaceTint = Color.Transparent,
        inverseSurface = fg, inverseOnSurface = bg,
        error = Color(0xFFFF6B8A), onError = Color.Black, errorContainer = Color(0xFF3A1A24), onErrorContainer = Color(0xFFFF6B8A),
        outline = Color(0xFF3A3450), outlineVariant = Color(0xFF26213A), scrim = Color.Black,
        surfaceBright = Color(0xFF2A243B), surfaceDim = bg,
        surfaceContainerLowest = bg, surfaceContainerLow = Color(0xFF14111F), surfaceContainer = Color(0xFF1A1626),
        surfaceContainerHigh = Color(0xFF221D32), surfaceContainerHighest = Color(0xFF2A243B),
    )
}

// Terminal: Catppuccin Mocha, like a themed Ghostty window.
private fun terminalColorScheme(base: ColorScheme, accent: Color?): ColorScheme {
    val bg = Color(0xFF1E1E2E)
    val fg = Color(0xFFCDD6F4)
    val mauve = accent ?: Color(0xFFCBA6F7)
    return base.copy(
        primary = mauve, onPrimary = Color(0xFF11111B), primaryContainer = Color(0xFF313244), onPrimaryContainer = mauve, inversePrimary = mauve,
        secondary = Color(0xFFFAB387), onSecondary = Color(0xFF11111B), secondaryContainer = Color(0xFF313244), onSecondaryContainer = Color(0xFFFAB387),
        tertiary = Color(0xFF94E2D5), onTertiary = Color(0xFF11111B), tertiaryContainer = Color(0xFF313244), onTertiaryContainer = Color(0xFF94E2D5),
        background = bg, onBackground = fg, surface = bg, onSurface = fg,
        surfaceVariant = Color(0xFF313244), onSurfaceVariant = Color(0xFF7F849C), surfaceTint = Color.Transparent,
        inverseSurface = fg, inverseOnSurface = bg,
        error = Color(0xFFF38BA8), onError = Color(0xFF11111B), errorContainer = Color(0xFF3B2533), onErrorContainer = Color(0xFFF38BA8),
        outline = Color(0xFF45475A), outlineVariant = Color(0xFF313244), scrim = Color.Black,
        surfaceBright = Color(0xFF45475A), surfaceDim = Color(0xFF181825),
        surfaceContainerLowest = Color(0xFF11111B), surfaceContainerLow = Color(0xFF181825), surfaceContainer = Color(0xFF1E1E2E),
        surfaceContainerHigh = Color(0xFF313245), surfaceContainerHighest = Color(0xFF45475A),
    )
}

private fun fontFamilyOf(font: String) = platformFontFamily(font) ?: when (font) {
    "serif" -> androidx.compose.ui.text.font.FontFamily.Serif
    "mono" -> androidx.compose.ui.text.font.FontFamily.Monospace
    "cursive" -> androidx.compose.ui.text.font.FontFamily.Cursive
    "minecraft" -> FontPack.monocraft() ?: minecraftFont() ?: androidx.compose.ui.text.font.FontFamily.Monospace
    else -> FontPack.family(font)
}

/** Shrinks or grows every style for fonts that run large or small. */
private fun Typography.scaled(font: String): Typography {
    val k = FontPack.of(font).scale
    if (k == 1f) return this
    fun TextStyle.s() = copy(fontSize = fontSize * k, lineHeight = if (lineHeight.isSp) lineHeight * maxOf(k, 0.9f) else lineHeight)
    return Typography(
        displayLarge.s(), displayMedium.s(), displaySmall.s(), headlineLarge.s(), headlineMedium.s(), headlineSmall.s(),
        titleLarge.s(), titleMedium.s(), titleSmall.s(), bodyLarge.s(), bodyMedium.s(), bodySmall.s(),
        labelLarge.s(), labelMedium.s(), labelSmall.s(),
    )
}

private fun nocturneTypography(font: String): Typography {
    val family = fontFamilyOf(font)
    val plain = Typography()
    val base = if (family == null) plain else plain.copy(
        displayLarge = plain.displayLarge.copy(fontFamily = family), displayMedium = plain.displayMedium.copy(fontFamily = family),
        displaySmall = plain.displaySmall.copy(fontFamily = family), headlineLarge = plain.headlineLarge.copy(fontFamily = family),
        headlineMedium = plain.headlineMedium.copy(fontFamily = family), headlineSmall = plain.headlineSmall.copy(fontFamily = family),
        titleLarge = plain.titleLarge.copy(fontFamily = family), titleMedium = plain.titleMedium.copy(fontFamily = family),
        titleSmall = plain.titleSmall.copy(fontFamily = family), bodyLarge = plain.bodyLarge.copy(fontFamily = family),
        bodyMedium = plain.bodyMedium.copy(fontFamily = family), bodySmall = plain.bodySmall.copy(fontFamily = family),
        labelLarge = plain.labelLarge.copy(fontFamily = family), labelMedium = plain.labelMedium.copy(fontFamily = family),
        labelSmall = plain.labelSmall.copy(fontFamily = family),
    )
    return base.copy(
        displaySmall = base.displaySmall.copy(fontWeight = FontWeight.Bold),
        headlineMedium = base.headlineMedium.copy(fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp),
        headlineSmall = base.headlineSmall.copy(fontWeight = FontWeight.SemiBold),
        titleLarge = base.titleLarge.copy(fontWeight = FontWeight.SemiBold),
        titleMedium = base.titleMedium.copy(fontWeight = FontWeight.SemiBold),
        labelLarge = base.labelLarge.copy(fontWeight = FontWeight.SemiBold),
    )
}

// SF-like iOS text styles mapped onto Material slots.
private fun iosTypography(font: String): Typography {
    val family = fontFamilyOf(font) ?: androidx.compose.ui.text.font.FontFamily.Default
    val p = Typography()
    fun TextStyle.ios(size: Int, line: Int, weight: FontWeight, track: Double) =
        copy(fontFamily = family, fontSize = size.sp, lineHeight = line.sp, fontWeight = weight, letterSpacing = track.sp)
    return Typography(
        displayLarge = p.displayLarge.ios(34, 41, FontWeight.Bold, 0.37),
        displayMedium = p.displayMedium.ios(34, 41, FontWeight.Bold, 0.37),
        displaySmall = p.displaySmall.ios(34, 41, FontWeight.Bold, 0.37),
        headlineLarge = p.headlineLarge.ios(34, 41, FontWeight.Bold, 0.37),
        headlineMedium = p.headlineMedium.ios(34, 41, FontWeight.Bold, 0.37),
        headlineSmall = p.headlineSmall.ios(22, 28, FontWeight.Bold, -0.26),
        titleLarge = p.titleLarge.ios(20, 25, FontWeight.SemiBold, -0.45),
        titleMedium = p.titleMedium.ios(17, 22, FontWeight.SemiBold, -0.43),
        titleSmall = p.titleSmall.ios(15, 20, FontWeight.SemiBold, -0.23),
        bodyLarge = p.bodyLarge.ios(17, 22, FontWeight.Normal, -0.43),
        bodyMedium = p.bodyMedium.ios(15, 20, FontWeight.Normal, -0.23),
        bodySmall = p.bodySmall.ios(13, 18, FontWeight.Normal, -0.08),
        labelLarge = p.labelLarge.ios(15, 20, FontWeight.SemiBold, -0.23),
        labelMedium = p.labelMedium.ios(12, 16, FontWeight.Medium, 0.0),
        labelSmall = p.labelSmall.ios(11, 13, FontWeight.Medium, 0.06),
    )
}

// Fluent 2 type ramp: Caption 12, Body 14, BodyStrong 14, Subtitle 20, Title 28, TitleLarge 40, Display 68.
private fun fluentTypography(font: String): Typography {
    val family = fontFamilyOf(font) ?: androidx.compose.ui.text.font.FontFamily.Default
    val p = Typography()
    fun TextStyle.fluent(size: Int, line: Int, weight: FontWeight) =
        copy(fontFamily = family, fontSize = size.sp, lineHeight = line.sp, fontWeight = weight, letterSpacing = 0.sp)
    return Typography(
        displayLarge = p.displayLarge.fluent(68, 92, FontWeight.SemiBold),
        displayMedium = p.displayMedium.fluent(40, 52, FontWeight.SemiBold),
        displaySmall = p.displaySmall.fluent(40, 52, FontWeight.SemiBold),
        headlineLarge = p.headlineLarge.fluent(28, 36, FontWeight.SemiBold),
        headlineMedium = p.headlineMedium.fluent(28, 36, FontWeight.SemiBold),
        headlineSmall = p.headlineSmall.fluent(20, 28, FontWeight.SemiBold),
        titleLarge = p.titleLarge.fluent(20, 28, FontWeight.SemiBold),
        titleMedium = p.titleMedium.fluent(14, 20, FontWeight.SemiBold),
        titleSmall = p.titleSmall.fluent(14, 20, FontWeight.SemiBold),
        bodyLarge = p.bodyLarge.fluent(14, 20, FontWeight.Normal),
        bodyMedium = p.bodyMedium.fluent(14, 20, FontWeight.Normal),
        bodySmall = p.bodySmall.fluent(12, 16, FontWeight.Normal),
        labelLarge = p.labelLarge.fluent(14, 20, FontWeight.Normal),
        labelMedium = p.labelMedium.fluent(12, 16, FontWeight.Normal),
        labelSmall = p.labelSmall.fluent(12, 16, FontWeight.Normal),
    )
}

// WinUI 3 neutrals (Mica fallbacks, layer fills, strokes) over the generated scheme.
private fun fluentColorScheme(base: ColorScheme, dark: Boolean, accent: Color, black: Boolean): ColorScheme {
    val bg = if (dark) (if (black) Color.Black else Color(0xFF202020)) else Color(0xFFF3F3F3)
    val layer = if (dark) (if (black) Color(0xFF141414) else Color(0xFF2B2B2B)) else Color(0xFFFBFBFB)
    val layer2 = if (dark) (if (black) Color(0xFF1C1C1C) else Color(0xFF2D2D2D)) else Color(0xFFF9F9F9)
    val layer3 = if (dark) (if (black) Color(0xFF242424) else Color(0xFF383838)) else Color(0xFFEDEDED)
    val text = if (dark) Color.White else Color(0xFF1B1B1B)
    val text2 = if (dark) Color(0xFFC8C8C8) else Color(0xFF5F5F5F)
    val stroke = if (dark) Color(0xFF3A3A3A) else Color(0xFFE0E0E0)
    val stroke2 = if (dark) Color(0xFF1D1D1D) else Color(0xFFE9E9E9)
    // Dark mode uses the lighter accent shade with dark text, like WinUI's AccentFillColorDefault.
    val fill = if (dark) lerp(accent, Color.White, 0.38f) else lerp(accent, Color.Black, 0.12f)
    val onFill = if (dark) Color.Black else Color.White
    val tint = lerp(layer, accent, if (dark) 0.24f else 0.14f)
    val error = if (dark) Color(0xFFFF99A4) else Color(0xFFC42B1C)
    return base.copy(
        primary = fill, onPrimary = onFill, primaryContainer = tint, onPrimaryContainer = text, inversePrimary = accent,
        secondary = fill, onSecondary = onFill, secondaryContainer = tint, onSecondaryContainer = text,
        tertiary = fill, onTertiary = onFill, tertiaryContainer = tint, onTertiaryContainer = text,
        background = bg, onBackground = text, surface = bg, onSurface = text,
        surfaceVariant = layer3, onSurfaceVariant = text2, surfaceTint = Color.Transparent,
        inverseSurface = if (dark) Color(0xFFF3F3F3) else Color(0xFF2B2B2B), inverseOnSurface = if (dark) Color(0xFF1B1B1B) else Color.White,
        error = error, onError = if (dark) Color.Black else Color.White, errorContainer = lerp(layer, error, 0.18f), onErrorContainer = error,
        outline = stroke, outlineVariant = stroke2, scrim = Color.Black,
        surfaceBright = layer2, surfaceDim = bg,
        surfaceContainerLowest = bg, surfaceContainerLow = layer, surfaceContainer = layer,
        surfaceContainerHigh = layer2, surfaceContainerHighest = layer3,
    )
}

// Apple system colors over the generated scheme.
private fun iosColorScheme(base: ColorScheme, dark: Boolean, accent0: Color): ColorScheme {
    // a dark picked color is lifted for dark mode, like Apple's tints, so accent text stays readable on glass
    val accent = liftFor(accent0, if (dark) Color(0xFF2C2C2E) else Color.White)
    val onAccent = if (contrast(Color.White, accent) >= 3f || contrast(Color.White, accent) >= contrast(Color.Black, accent)) Color.White else Color.Black
    val bg = if (dark) Color.Black else Color(0xFFF2F2F7)
    val card = if (dark) Color(0xFF1C1C1E) else Color.White
    val card2 = if (dark) Color(0xFF2C2C2E) else Color(0xFFE5E5EA)
    val label = if (dark) Color.White else Color.Black
    val sep = if (dark) Color(0xFF38383A) else Color(0xFFC6C6C8)
    val error = if (dark) Color(0xFFFF453A) else Color(0xFFFF3B30)
    val blue = if (dark) Color(0xFF0A84FF) else Color(0xFF007AFF)
    val tint = lerp(card, accent, if (dark) 0.22f else 0.14f)
    return base.copy(
        primary = accent, onPrimary = onAccent, primaryContainer = tint, onPrimaryContainer = accent, inversePrimary = accent,
        secondary = accent, onSecondary = onAccent, secondaryContainer = tint, onSecondaryContainer = accent,
        tertiary = blue, onTertiary = Color.White, tertiaryContainer = lerp(card, blue, 0.2f), onTertiaryContainer = blue,
        background = bg, onBackground = label, surface = bg, onSurface = label,
        surfaceVariant = card2, onSurfaceVariant = Color(0xFF8E8E93), surfaceTint = accent,
        inverseSurface = if (dark) Color(0xFFE5E5EA) else Color(0xFF1C1C1E), inverseOnSurface = if (dark) Color.Black else Color.White,
        error = error, onError = Color.White, errorContainer = lerp(card, error, 0.2f), onErrorContainer = error,
        outline = sep, outlineVariant = sep, scrim = Color.Black,
        surfaceBright = card2, surfaceDim = bg,
        surfaceContainerLowest = bg, surfaceContainerLow = card, surfaceContainer = card,
        surfaceContainerHigh = card, surfaceContainerHighest = card2,
    )
}

private fun contrast(a: Color, b: Color): Float {
    val x = a.luminance() + 0.05f
    val y = b.luminance() + 0.05f
    return if (x > y) x / y else y / x
}

// moves an accent toward white on dark backgrounds and toward black on light ones until text in it reads
private fun liftFor(c: Color, bg: Color, min: Float = 4.5f): Color {
    val to = if (bg.luminance() < 0.4f) Color.White else Color.Black
    var k = 0f
    var out = c
    while (contrast(out, bg) < min && k < 0.9f) { k += 0.05f; out = lerp(c, to, k) }
    return out
}

// Main violet of the app icon (sampled from docs/icon-1024.png).
private val IconViolet = Color(0xFF8B5CF6)
private val IconVioletDark = Color(0xFF9F7AFA)
private val DefaultAccent = Settings().accentColor

private val IosRipple = RippleConfiguration(rippleAlpha = RippleAlpha(draggedAlpha = 0.04f, focusedAlpha = 0.04f, hoveredAlpha = 0.03f, pressedAlpha = 0.07f))

@Composable
fun isDark(settings: Settings): Boolean = if (settings.christianUnlocked && settings.christian) settings.christianTheme.palette().dark
    // Linux and Terminal only come in dark colors: light mode left white chips and buttons on them
    else if (settings.designStyle == DesignStyle.LINUX || settings.designStyle == DesignStyle.TERMINAL) true
    else when (settings.themeMode) {
    ThemeMode.SYSTEM -> isSystemInDarkTheme()
    ThemeMode.LIGHT -> false
    ThemeMode.DARK -> true
}

@Composable
fun NocturneTheme(
    settings: Settings,
    seedOverride: Color? = null,
    songAccent: Color? = LocalSongAccent.current,
    forceDark: Boolean? = null,
    backdrop: Boolean = false,
    content: @Composable () -> Unit,
) {
    val christianOn = settings.christianUnlocked && settings.christian
    val dark = forceDark ?: isDark(settings)
    val userStyle = PaletteStyle.entries.firstOrNull { it.name == settings.colorStyle } ?: PaletteStyle.TonalSpot
    val platformScheme = if (settings.dynamicColor && seedOverride == null) platformDynamicColorScheme(dark) else null
    val systemAccent = if (settings.dynamicColor) platformAccentColor() else null
    val seed = seedOverride
        ?: systemAccent
        // wallpaper colours as a seed, so the picked style still applies on Android 12+
        ?: platformScheme?.primary?.takeIf { userStyle != PaletteStyle.TonalSpot }
        ?: Color(settings.accentColor)
    val generated = rememberDynamicColorScheme(
        seedColor = seed,
        isDark = dark,
        isAmoled = settings.pureBlack,
        style = when {
            seedOverride == null -> userStyle
            seedOverride.isGrayish() -> PaletteStyle.Monochrome
            else -> PaletteStyle.Vibrant
        },
    )
    var scheme = platformScheme?.takeIf { userStyle == PaletteStyle.TonalSpot } ?: generated
    if (dark && settings.pureBlack) {
        scheme = scheme.copy(
            background = Color.Black,
            surface = Color.Black,
            surfaceContainerLowest = Color.Black,
            surfaceContainerLow = Color(0xFF0B0B0D),
            surfaceContainer = Color(0xFF111114),
        )
    }
    val style = settings.designStyle
    if (style != DesignStyle.MATERIAL && seedOverride == null) {
        // Keep a user-picked accent, default to the icon violet.
        val picked = songAccent ?: systemAccent ?: if (settings.accentColor != DefaultAccent) Color(settings.accentColor) else if (dark) IconVioletDark else IconViolet
        val pickedScheme = rememberDynamicColorScheme(seedColor = picked, isDark = dark, isAmoled = settings.pureBlack, style = userStyle)
        val styled = pickedScheme.primary
        val accent = if (userStyle == PaletteStyle.TonalSpot) picked else styled
        val custom = accent.takeIf { songAccent != null || systemAccent != null || settings.accentColor != DefaultAccent || userStyle != PaletteStyle.TonalSpot }
        scheme = when (style) {
            DesignStyle.GLASS -> iosColorScheme(scheme, dark, accent)
            // a dark picked color would vanish on these dark panes: lift it like Glass does
            DesignStyle.ARCH -> archColorScheme(scheme, dark, custom?.let { liftFor(it, if (dark) Color(0xFF282828) else Color(0xFFFBF1C7)) })
            DesignStyle.TERMINAL -> terminalColorScheme(scheme, custom?.let { liftFor(it, Color(0xFF1E1E2E)) })
            DesignStyle.LINUX -> linuxColorScheme(scheme, custom?.let { liftFor(it, Color(0xFF1A1220)) })
            // own Sweetie palette until the user picks colors (wallpaper, accent, palette style), then M3 in pixels
            DesignStyle.PIXEL -> if (platformScheme != null) app.nocturne.ui.style.pixel.pixelFromScheme(scheme, dark)
                else if (custom != null) app.nocturne.ui.style.pixel.pixelFromScheme(pickedScheme, dark)
                else app.nocturne.ui.style.pixel.pixelColorScheme(scheme, app.nocturne.ui.style.pixel.pixelVariant(dark)).let {
                    if (dark && settings.pureBlack) it.copy(background = Color.Black, surface = Color.Black, surfaceContainerLowest = Color.Black, surfaceDim = Color.Black) else it
                }
            else -> fluentColorScheme(scheme, dark, liftFor(accent, if (dark) Color(0xFF2B2B2B) else Color(0xFFFBFBFB), 3f), dark && settings.pureBlack)
        }
    }
    if (backdrop) {
        // over a wallpaper or a see-through window: secondary text, icons and outlines need more punch
        scheme = scheme.copy(
            onSurfaceVariant = androidx.compose.ui.graphics.lerp(scheme.onSurfaceVariant, scheme.onSurface, 0.45f),
            outline = androidx.compose.ui.graphics.lerp(scheme.outline, scheme.onSurface, 0.3f),
            outlineVariant = androidx.compose.ui.graphics.lerp(scheme.outlineVariant, scheme.onSurface, 0.25f),
        )
    }
    if (settings.customColors.isNotEmpty() && !christianOn) scheme = ColorRole.paint(scheme, settings.customColors)
    androidx.compose.runtime.SideEffect { StyledColors.set(settings.customColors.takeUnless { christianOn }) }
    val christian = christianOn
    if (christian) scheme = app.nocturne.ui.christian.christianColorScheme(settings.christianTheme)
    val baseTypography = when (style) {
        DesignStyle.GLASS -> iosTypography(settings.fontStyle)
        DesignStyle.WINDOWS -> fluentTypography(settings.fontStyle)
        DesignStyle.ARCH -> archTypography(settings.fontStyle)
        DesignStyle.LINUX -> fluentTypography(settings.fontStyle)
        DesignStyle.TERMINAL -> archTypography(settings.fontStyle)
        DesignStyle.PIXEL -> nocturneTypography("minecraft")
        DesignStyle.MATERIAL -> nocturneTypography(settings.fontStyle)
    }
    val typography = if (christian) baseTypography.christianSerif() else baseTypography.scaled(if (style == DesignStyle.PIXEL) "minecraft" else settings.fontStyle)
    val shapes = when (style) {
        DesignStyle.WINDOWS -> FluentShapes
        DesignStyle.ARCH -> ArchShapes
        DesignStyle.TERMINAL -> FluentShapes
        DesignStyle.PIXEL -> app.nocturne.ui.style.pixel.pixelShapes(app.nocturne.ui.style.pixel.pixelVariant(dark))
        else -> NocturneShapes
    }
    CompositionLocalProvider(
        LocalDarkTheme provides dark, LocalBackdrop provides backdrop, LocalDesignStyle provides style, LocalSongAccent provides songAccent,
        LocalPixelIcons provides (settings.fontStyle == "minecraft" || style == DesignStyle.PIXEL),
        app.nocturne.ui.kit.LocalFluentIcons provides settings.fluentIcons,
        app.nocturne.ui.style.pixel.LocalPixelArt provides (if (style == DesignStyle.PIXEL) app.nocturne.ui.style.pixel.pixelVariant(dark) else null),
    ) {
        MaterialTheme(colorScheme = scheme, typography = typography, shapes = shapes) {
            if (style != DesignStyle.MATERIAL) {
                CompositionLocalProvider(LocalContentColor provides scheme.onBackground, LocalRippleConfiguration provides IosRipple, content = content)
            } else {
                CompositionLocalProvider(LocalContentColor provides scheme.onBackground, content = content)
            }
        }
    }
}

val MarqueeStyle = TextStyle(fontWeight = FontWeight.Bold, fontSize = 24.sp)

private fun Color.isGrayish(): Boolean {
    val mx = maxOf(red, green, blue)
    val mn = minOf(red, green, blue)
    return mx - mn < 0.07f || (mx > 0f && (mx - mn) / mx < 0.12f)
}

expect fun minecraftFont(): androidx.compose.ui.text.font.FontFamily?

// Platform-specific family for a font setting, or null to use the generic one.
expect fun platformFontFamily(font: String): androidx.compose.ui.text.font.FontFamily?

/** Parts of the interface the user can paint (Settings → Appearance → Custom colors). */
enum class ColorRole(val key: String, val label: String, val hint: String, val current: (ColorScheme) -> Color) {
    BACKGROUND("background", "Background", "Behind everything", { it.background }),
    CARD("card", "Blocks and cards", "Lists, panels, player bar", { it.surfaceContainer }),
    RAISED("raised", "Menus and dialogs", "Popups, chips, raised blocks", { it.surfaceContainerHigh }),
    ACCENT("accent", "Accent", "Buttons, sliders, highlights", { it.primary }),
    SELECTED("selected", "Selected items", "Active tab, chosen item, tonal buttons", { it.secondaryContainer }),
    BORDER("border", "Borders and dividers", "Frames, outlines, separators", { it.outlineVariant }),
    TEXT("text", "Text", "Titles and main text", { it.onSurface }),
    MUTED("muted", "Secondary text", "Captions, hints, icons", { it.onSurfaceVariant }),
    ERROR("error", "Warnings", "Errors and delete actions", { it.error });

    companion object {
        private fun on(c: Color) = if (c.luminance() > 0.5f) Color(0xFF111111) else Color.White

        fun paint(base: ColorScheme, map: Map<String, Long>): ColorScheme {
            var s = base
            fun get(r: ColorRole) = map[r.key]?.let { Color(it) }
            get(BACKGROUND)?.let { c -> s = s.copy(background = c, surface = c, surfaceDim = c, surfaceContainerLowest = c) }
            get(CARD)?.let { c -> s = s.copy(surfaceContainer = c, surfaceContainerLow = c, surfaceVariant = c) }
            get(RAISED)?.let { c -> s = s.copy(surfaceContainerHigh = c, surfaceContainerHighest = c, surfaceBright = c) }
            get(ACCENT)?.let { c -> s = s.copy(primary = c, onPrimary = on(c), surfaceTint = c, inversePrimary = c, secondary = c, onSecondary = on(c)) }
            get(SELECTED)?.let { c -> s = s.copy(secondaryContainer = c, onSecondaryContainer = on(c), primaryContainer = c, onPrimaryContainer = on(c)) }
            get(BORDER)?.let { c -> s = s.copy(outline = c, outlineVariant = c) }
            get(TEXT)?.let { c -> s = s.copy(onSurface = c, onBackground = c) }
            get(MUTED)?.let { c -> s = s.copy(onSurfaceVariant = c) }
            get(ERROR)?.let { c -> s = s.copy(error = c, onError = on(c)) }
            return s
        }
    }
}

/** The same colors for the hand-drawn Linux, Arch and Terminal pieces, which don't read the color scheme. */
object StyledColors {
    var accent by androidx.compose.runtime.mutableStateOf<Color?>(null)
    var background by androidx.compose.runtime.mutableStateOf<Color?>(null)
    var card by androidx.compose.runtime.mutableStateOf<Color?>(null)
    var border by androidx.compose.runtime.mutableStateOf<Color?>(null)

    fun set(map: Map<String, Long>?) {
        fun c(r: ColorRole) = map?.get(r.key)?.let { Color(it) }
        if (accent != c(ColorRole.ACCENT)) accent = c(ColorRole.ACCENT)
        if (background != c(ColorRole.BACKGROUND)) background = c(ColorRole.BACKGROUND)
        if (card != c(ColorRole.CARD)) card = c(ColorRole.CARD)
        if (border != c(ColorRole.BORDER)) border = c(ColorRole.BORDER)
    }
}
