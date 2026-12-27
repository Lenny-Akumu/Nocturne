package app.nocturne.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.nocturne.ui.theme.LocalDarkTheme
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect
import dev.chrisbanes.haze.hazeSource
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberCombinedBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.shadow.InnerShadow

// Root haze state; non-null only in the Liquid Glass style.
val LocalGlass = staticCompositionLocalOf<HazeState?> { null }

// The haze state to actually blur with: none in lite mode, so glass falls back to its frosted fill
// instead of re-blurring the page under every panel on each frame.
@Composable
fun glassBlurState(): HazeState? = LocalGlass.current?.takeUnless { lightEffects() }

// Kyant's backdrop layer of the screens: real lens refraction for glass over them
val LocalGlassLayer = staticCompositionLocalOf<LayerBackdrop?> { null }

// The user's wallpaper, drawn under the screens
val LocalGlassWall = staticCompositionLocalOf<LayerBackdrop?> { null }

@Composable
fun glassLayer(): LayerBackdrop? =
    LocalGlassLayer.current?.takeIf { glassBlurState() != null && com.kyant.backdrop.isRenderEffectSupported() }

// Liquid glass over the screens layer. The blur stays small: a strong one leaves the lens nothing to bend.
@Composable
fun Modifier.lensGlass(layer: LayerBackdrop, shape: Shape, fill: Color, elevation: Dp, blur: Dp = 6.dp, press: (GraphicsLayerScope.() -> Unit)? = null): Modifier {
    val lite = lightEffects()
    // the page background sits outside the layer: lay it under the sample
    val under = MaterialTheme.colorScheme.background
    val wall = LocalGlassWall.current
    val flat = shape == RectangleShape
    return drawBackdrop(
        if (wall != null) rememberCombinedBackdrop(wall, layer) else layer,
        shape = { shape },
        effects = {
            vibrancy()
            blur(blur.toPx())
            if (!flat) {
                val h = minOf(size.minDimension * 0.42f, 24.dp.toPx())
                lens(h, h * 1.7f, depthEffect = true)
            }
        },
        highlight = if (flat) null else ({ Highlight.Default }),
        shadow = if (elevation > 0.dp) ({ com.kyant.backdrop.shadow.Shadow(radius = if (lite) minOf(elevation, 4.dp) else elevation * 1.6f, color = Color.Black.copy(alpha = 0.16f)) }) else null,
        innerShadow = if (flat || lite) null else ({ InnerShadow(radius = 10.dp, color = Color.Black.copy(alpha = 0.14f)) }),
        layerBlock = press,
        onDrawBehind = { drawOutline(shape.createOutline(size, layoutDirection, this), under) },
        onDrawSurface = { drawRect(fill) },
    ).clip(shape)
}

// True inside a glass source: effects there can't sample their own source, so they fake the blur.
val LocalInGlassSource = staticCompositionLocalOf { false }

// Content that glass overlays blur; higher [zIndex] layers draw on top.
@Composable
fun GlassSource(modifier: Modifier = Modifier, zIndex: Float = 0f, content: @Composable () -> Unit) {
    val state = glassBlurState()
    val layer = glassLayer()?.takeIf { zIndex == 0f }
    Box(if (state != null) modifier.then(if (layer != null) Modifier.layerBackdrop(layer) else Modifier).hazeSource(state, zIndex) else modifier) {
        CompositionLocalProvider(LocalInGlassSource provides (state != null), content = content)
    }
}

// iOS 26 Liquid Glass: background blur + tint + noise, inner refraction sheen, specular rim, soft shadow.
// [overlay] = drawn in another window (dialog / sheet), so it can always sample the source.
@Composable
fun Modifier.liquidGlass(shape: Shape, elevation: Dp = 16.dp, overlay: Boolean = false): Modifier {
    val state = glassBlurState()
    val dark = LocalDarkTheme.current
    val surface = MaterialTheme.colorScheme.surface
    val layer = glassLayer()
    if (layer != null && !overlay && !LocalInGlassSource.current) {
        return lensGlass(layer, shape, surface.copy(alpha = if (dark) 0.4f else 0.48f), elevation).glassSheen(shape, dark, rim = false)
    }
    val base = this
        // big soft shadows are a blur too: keep them small in lite mode
        .shadow(if (lightEffects()) minOf(elevation, 4.dp) else elevation, shape, ambientColor = Color.Black.copy(alpha = 0.18f), spotColor = Color.Black.copy(alpha = 0.3f))
        .clip(shape)
    val fill = if (state != null && (overlay || !LocalInGlassSource.current)) {
        base.hazeEffect(
            state,
            HazeStyle(
                backgroundColor = surface,
                // Overlays hold body text: a denser tint keeps it readable over bright artwork.
                tints = listOf(HazeTint(surface.copy(alpha = if (overlay) (if (dark) 0.62f else 0.6f) else if (dark) 0.36f else 0.42f))),
                blurRadius = 24.dp,
                noiseFactor = 0.05f,
            ),
        )
    } else {
        // Frosted fill without a sample (iOS secondary system fill tones).
        base.background(if (dark) Color(0xFF2C2C2E).copy(alpha = 0.8f) else Color.White.copy(alpha = 0.82f))
    }
    return fill.glassSheen(shape, dark)
}

// Refraction gradient behind content and a thin white rim (35% → 0%) lit from the top.
fun Modifier.glassSheen(shape: Shape, dark: Boolean, rim: Boolean = true): Modifier = drawWithCache {
    val outline = shape.createOutline(size, layoutDirection, this)
    val sheen = Brush.verticalGradient(
        0f to Color.White.copy(alpha = if (dark) 0.09f else 0.24f),
        0.45f to Color.Transparent,
        1f to Color.White.copy(alpha = if (dark) 0.03f else 0.08f),
    )
    val edge = Brush.linearGradient(
        0f to Color.White.copy(alpha = 0.35f),
        0.5f to Color.White.copy(alpha = 0f),
        1f to Color.White.copy(alpha = if (dark) 0.1f else 0.18f),
        start = Offset.Zero,
        end = Offset(size.width * 0.35f, size.height),
    )
    val w = 1.dp.toPx() * 2 // half of it is clipped by the shape
    onDrawWithContent {
        drawOutline(outline, sheen)
        drawContent()
        if (rim) drawOutline(outline, edge, style = Stroke(w))
    }
}
