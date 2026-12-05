package app.nocturne.ui.style.pixel

import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.ui.geometry.Rect
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Shapes
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import kotlin.math.floor
import kotlin.math.sqrt

/** One look of the Pixel design: palette, how chunky covers get, corner steps and frames. */
class PixelVariant(
    val name: String,
    val dark: Boolean,
    val bg: Color, val card: Color, val raised: Color, val highest: Color,
    val text: Color, val muted: Color, val accent: Color, val onAccent: Color,
    val second: Color, val third: Color, val line: Color,
    /** Cover resolution in pixels per side. */
    val coverPx: Int,
    /** Corner staircase: steps of [step] each. */
    val step: Dp, val steps: Int,
    /** Covers forced into the palette (Game Boy greens, amber screen), or null for true colors. */
    val tint: ((Color, Color) -> ColorFilter)? = null,
)

private fun duotone(dark: Color, light: Color): ColorFilter {
    // luminance → mix of the two palette ends
    val r = 0.299f; val g = 0.587f; val b = 0.114f
    val dr = light.red - dark.red; val dg = light.green - dark.green; val db = light.blue - dark.blue
    return ColorFilter.colorMatrix(
        ColorMatrix(
            floatArrayOf(
                r * dr, g * dr, b * dr, 0f, dark.red * 255f,
                r * dg, g * dg, b * dg, 0f, dark.green * 255f,
                r * db, g * db, b * db, 0f, dark.blue * 255f,
                0f, 0f, 0f, 1f, 0f,
            ),
        ),
    )
}

val PixelVariants = listOf(
    PixelVariant(
        "Arcade", dark = true,
        bg = Color(0xFF14101F), card = Color(0xFF221B33), raised = Color(0xFF2E2545), highest = Color(0xFF3B3058),
        text = Color(0xFFF4EEFF), muted = Color(0xFFA89BC7), accent = Color(0xFFB07CFF), onAccent = Color(0xFF14101F),
        second = Color(0xFFFF6FB5), third = Color(0xFF5CE1E6), line = Color(0xFF4B3F70),
        coverPx = 32, step = 2.dp, steps = 2,
    ),
    PixelVariant(
        "Game Boy", dark = true,
        bg = Color(0xFF0F380F), card = Color(0xFF1E4A1E), raised = Color(0xFF306230), highest = Color(0xFF3E7A3E),
        text = Color(0xFF9BBC0F), muted = Color(0xFF8BAC0F), accent = Color(0xFF9BBC0F), onAccent = Color(0xFF0F380F),
        second = Color(0xFF8BAC0F), third = Color(0xFF9BBC0F), line = Color(0xFF306230),
        coverPx = 24, step = 3.dp, steps = 1,
        tint = ::duotone,
    ),
    PixelVariant(
        "NES", dark = true,
        bg = Color(0xFF000000), card = Color(0xFF0D1A40), raised = Color(0xFF1A2B6B), highest = Color(0xFF2840A0),
        text = Color(0xFFFCFCFC), muted = Color(0xFFBCBCBC), accent = Color(0xFFE40058), onAccent = Color(0xFFFCFCFC),
        second = Color(0xFFF8B800), third = Color(0xFF3CBCFC), line = Color(0xFFFCFCFC),
        coverPx = 40, step = 4.dp, steps = 1,
    ),
    PixelVariant(
        "Amber CRT", dark = true,
        bg = Color(0xFF0A0600), card = Color(0xFF1A1000), raised = Color(0xFF2A1A00), highest = Color(0xFF3A2400),
        text = Color(0xFFFFB000), muted = Color(0xFFB37A00), accent = Color(0xFFFFB000), onAccent = Color(0xFF0A0600),
        second = Color(0xFFFFCC4D), third = Color(0xFFFF8C00), line = Color(0xFF5C3B00),
        coverPx = 48, step = 0.dp, steps = 0,
        tint = ::duotone,
    ),
    PixelVariant(
        "Cozy", dark = false,
        bg = Color(0xFFF6EED9), card = Color(0xFFFFF8E7), raised = Color(0xFFEADBB8), highest = Color(0xFFDDC99C),
        text = Color(0xFF3B2A1A), muted = Color(0xFF7A6247), accent = Color(0xFF5B8C3A), onAccent = Color(0xFFFFF8E7),
        second = Color(0xFFD9774B), third = Color(0xFF4A7FB5), line = Color(0xFF3B2A1A),
        coverPx = 32, step = 2.dp, steps = 2,
    ),
)

fun pixelVariant(i: Int) = PixelVariants[i.coerceIn(0, PixelVariants.lastIndex)]

fun pixelColorScheme(base: ColorScheme, v: PixelVariant): ColorScheme = base.copy(
    primary = v.accent, onPrimary = v.onAccent, primaryContainer = v.raised, onPrimaryContainer = v.accent, inversePrimary = v.accent,
    secondary = v.second, onSecondary = v.onAccent, secondaryContainer = v.raised, onSecondaryContainer = v.text,
    tertiary = v.third, onTertiary = v.onAccent, tertiaryContainer = v.raised, onTertiaryContainer = v.third,
    background = v.bg, onBackground = v.text, surface = v.bg, onSurface = v.text,
    surfaceVariant = v.raised, onSurfaceVariant = v.muted, surfaceTint = Color.Transparent,
    inverseSurface = v.text, inverseOnSurface = v.bg,
    error = Color(0xFFFF4D4D), onError = v.bg, errorContainer = v.raised, onErrorContainer = Color(0xFFFF4D4D),
    outline = v.line, outlineVariant = v.line.copy(alpha = 0.6f), scrim = Color.Black,
    surfaceBright = v.highest, surfaceDim = v.bg,
    surfaceContainerLowest = v.bg, surfaceContainerLow = v.card, surfaceContainer = v.card,
    surfaceContainerHigh = v.raised, surfaceContainerHighest = v.highest,
)

/** Rectangle whose corners are a staircase of [steps] steps, like a sprite's. */
class PixelCornerShape(step: Dp, private val steps: Int) : CornerBasedShape(
    CornerSize(step * steps), CornerSize(step * steps), CornerSize(step * steps), CornerSize(step * steps),
) {
    override fun copy(topStart: CornerSize, topEnd: CornerSize, bottomEnd: CornerSize, bottomStart: CornerSize): CornerBasedShape = this

    override fun createOutline(size: Size, topStart: Float, topEnd: Float, bottomEnd: Float, bottomStart: Float, layoutDirection: LayoutDirection): Outline {
        if (steps <= 0 || topStart <= 0f) return Outline.Rectangle(Rect(0f, 0f, size.width, size.height))
        var s = floor(topStart / steps).coerceAtLeast(1f)
        val n = steps.coerceAtMost((minOf(size.width, size.height) / 2 / s).toInt())
        if (n <= 0) return Outline.Rectangle(Rect(0f, 0f, size.width, size.height))
        val w = size.width; val h = size.height
        val tl = ArrayList<Pair<Float, Float>>()
        tl += 0f to n * s
        for (k in 0 until n) { tl += k * s to (n - k - 1) * s; tl += (k + 1) * s to (n - k - 1) * s }
        val pts = tl + tl.map { (x, y) -> w - x to y }.reversed() + tl.map { (x, y) -> w - x to h - y } + tl.map { (x, y) -> x to h - y }.reversed()
        val p = Path()
        pts.forEachIndexed { i, (x, y) -> if (i == 0) p.moveTo(x, y) else p.lineTo(x, y) }
        p.close()
        return Outline.Generic(p)
    }
}

/** A circle drawn on a coarse grid (artists' avatars). */
object PixelCircleShape : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val n = 14
        val cw = size.width / n; val ch = size.height / n
        val p = Path()
        val r = n / 2f
        for (row in 0 until n) {
            val y = row + 0.5f - r
            val half = sqrt((r * r - y * y).coerceAtLeast(0f))
            val from = kotlin.math.round(r - half).toInt(); val to = kotlin.math.round(r + half).toInt()
            if (to <= from) continue
            p.addRect(Rect(from * cw, row * ch, to * cw, (row + 1) * ch))
        }
        return Outline.Generic(p)
    }
}

fun pixelShapes(v: PixelVariant): Shapes {
    val sh = PixelCornerShape(v.step, v.steps)
    return Shapes(extraSmall = sh, small = sh, medium = sh, large = PixelCornerShape(v.step, v.steps + if (v.steps > 0) 1 else 0), extraLarge = PixelCornerShape(v.step, v.steps + if (v.steps > 0) 1 else 0))
}

/** Set while the Pixel design is on: covers get drawn chunky (and in the palette when it has one). */
val LocalPixelArt = androidx.compose.runtime.staticCompositionLocalOf<PixelVariant?> { null }

fun PixelVariant.coverFilter(): ColorFilter? = tint?.invoke(bg, text)

private fun PixelVariant.corner(): PixelCornerShape = PixelCornerShape(if (step == 0.dp) 0.dp else step, steps)

/** RoundedCornerShape, but a staircase while Pixel is on. */
@Composable @ReadOnlyComposable
fun pxRound(size: Dp): Shape = LocalPixelArt.current?.corner() ?: RoundedCornerShape(size)

@Composable @ReadOnlyComposable
fun pxRound(percent: Int): Shape = LocalPixelArt.current?.corner() ?: RoundedCornerShape(percent)

@Composable @ReadOnlyComposable
fun pxRound(topStart: Dp = 0.dp, topEnd: Dp = 0.dp, bottomEnd: Dp = 0.dp, bottomStart: Dp = 0.dp): Shape =
    LocalPixelArt.current?.corner() ?: RoundedCornerShape(topStart, topEnd, bottomEnd, bottomStart)

/** CircleShape, or a grid circle while Pixel is on. */
val pxCircle: Shape @Composable @ReadOnlyComposable get() = if (LocalPixelArt.current != null) PixelCircleShape else CircleShape

/** [shape] outside Pixel, the staircase inside it. */
@Composable @ReadOnlyComposable
fun pxOr(shape: Shape): Shape = LocalPixelArt.current?.corner() ?: shape
