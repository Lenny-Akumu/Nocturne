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
    // Sweetie 16: night navy, soft yellow and coral
    PixelVariant(
        "Sweetie", dark = true,
        bg = Color(0xFF1A1C2C), card = Color(0xFF242842), raised = Color(0xFF333C57), highest = Color(0xFF41506B),
        text = Color(0xFFF4F4F4), muted = Color(0xFF94B0C2), accent = Color(0xFFFFCD75), onAccent = Color(0xFF1A1C2C),
        second = Color(0xFFEF7D57), third = Color(0xFF73B7C9), line = Color(0xFF566C86),
        coverPx = 32, step = 2.dp, steps = 2,
    ),
    // handheld: olive greys instead of the raw lime screen
    PixelVariant(
        "Pocket", dark = true,
        bg = Color(0xFF1D2117), card = Color(0xFF262B1F), raised = Color(0xFF343C2A), highest = Color(0xFF465136),
        text = Color(0xFFD6E2B8), muted = Color(0xFF93A37A), accent = Color(0xFFB5C98A), onAccent = Color(0xFF1D2117),
        second = Color(0xFFC9B77E), third = Color(0xFF8FB3A0), line = Color(0xFF4A5639),
        coverPx = 24, step = 3.dp, steps = 1,
        tint = ::duotone,
    ),
    // slate and muted gold, quiet like an old console menu
    PixelVariant(
        "Slate", dark = true,
        bg = Color(0xFF1E2124), card = Color(0xFF282C30), raised = Color(0xFF33383E), highest = Color(0xFF41474E),
        text = Color(0xFFE6E1D6), muted = Color(0xFF9A968C), accent = Color(0xFFD8B56A), onAccent = Color(0xFF1E2124),
        second = Color(0xFFC47A5A), third = Color(0xFF7AA5A0), line = Color(0xFF4A5057),
        coverPx = 40, step = 4.dp, steps = 1,
    ),
    // amber monitor, dimmed down
    PixelVariant(
        "Amber", dark = true,
        bg = Color(0xFF120D07), card = Color(0xFF1B140B), raised = Color(0xFF281E10), highest = Color(0xFF362916),
        text = Color(0xFFE8B65A), muted = Color(0xFF9E7C42), accent = Color(0xFFF0C060), onAccent = Color(0xFF120D07),
        second = Color(0xFFD9944A), third = Color(0xFFC9A66B), line = Color(0xFF4A3518),
        coverPx = 48, step = 0.dp, steps = 0,
        tint = ::duotone,
    ),
    // paper and sage, a farming-game menu
    PixelVariant(
        "Cozy", dark = false,
        bg = Color(0xFFEFE6D2), card = Color(0xFFF7F0E1), raised = Color(0xFFE2D5BA), highest = Color(0xFFD4C4A3),
        text = Color(0xFF3D3328), muted = Color(0xFF7D6E5C), accent = Color(0xFF6F8F4E), onAccent = Color(0xFFF7F0E1),
        second = Color(0xFFC0714F), third = Color(0xFF5C7F99), line = Color(0xFFB9A888),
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
        // wide things (fields, pills) get stepped ends instead of a stretched grid circle
        if (size.width > size.height * 1.15f || size.height > size.width * 1.15f) {
            val s = with(density) { 2.dp.toPx() }
            return PixelCornerShape(2.dp, 3).createOutline(size, 3 * s, 3 * s, 3 * s, 3 * s, layoutDirection)
        }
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
