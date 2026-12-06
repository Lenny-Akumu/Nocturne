package app.nocturne.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.nocturne.data.DesignStyle
import app.nocturne.i18n.t
import app.nocturne.ui.kit.Icon

private fun DrawScope.box(x: Float, y: Float, w: Float, h: Float, c: Color, r: Float = 0f, u: Float) =
    drawRoundRect(c, Offset(x * u, y * u), Size(w * u, h * u), CornerRadius(r * u))

private fun DrawScope.frame(x: Float, y: Float, w: Float, h: Float, c: Color, r: Float = 0f, u: Float, s: Float = 1f) =
    drawRoundRect(c, Offset(x * u, y * u), Size(w * u, h * u), CornerRadius(r * u), style = Stroke(s * u))

private fun DrawScope.grad(x: Float, y: Float, w: Float, h: Float, a: Color, b: Color, r: Float, u: Float) =
    drawRoundRect(Brush.linearGradient(listOf(a, b), Offset(x * u, y * u), Offset((x + w) * u, (y + h) * u)), Offset(x * u, y * u), Size(w * u, h * u), CornerRadius(r * u))

private fun DrawScope.blob(x: Float, y: Float, r: Float, c: Color, u: Float) =
    drawCircle(Brush.radialGradient(listOf(c, Color.Transparent), Offset(x * u, y * u), r * u), r * u, Offset(x * u, y * u))

// text placeholders: short bars
private fun DrawScope.line(x: Float, y: Float, w: Float, c: Color, u: Float, h: Float = 3f) = box(x, y, w, h, c, h / 2, u)

/** A small drawing of what the design looks like, in its own colors (160 × 104 units). */
@Composable
fun DesignThumb(style: DesignStyle?, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val u = size.width / 160f
        when (style) {
            DesignStyle.MATERIAL -> {
                box(0f, 0f, 160f, 104f, Color(0xFF15131A), u = u)
                box(5f, 5f, 22f, 94f, Color(0xFF26232E), 11f, u)
                box(9f, 12f, 14f, 14f, Color(0xFFD0BCFF), 5f, u)
                for (i in 0..3) drawCircle(Color(0xFF948F99), 2.4f * u, Offset(16f * u, (38f + i * 12) * u))
                box(33f, 6f, 121f, 12f, Color(0xFF2B2833), 6f, u)
                line(39f, 10.5f, 40f, Color(0xFF948F99), u)
                grad(33f, 23f, 121f, 30f, Color(0xFF6750A4), Color(0xFFEFB8C8), 10f, u)
                line(39f, 31f, 44f, Color.White, u, 4f)
                for (i in 0..2) box(33f + i * 42f, 58f, 37f, 22f, Color(0xFF2B2833), 9f, u)
                box(33f, 85f, 121f, 14f, Color(0xFF3B3546), 7f, u)
                box(48f, 85f, 30f, 14f, Color(0xFF4A4060), 7f, u)
                drawCircle(Color(0xFFD0BCFF), 4f * u, Offset(94f * u, 92f * u))
            }
            DesignStyle.GLASS -> {
                box(0f, 0f, 160f, 104f, Color(0xFF050507), u = u)
                blob(110f, 30f, 60f, Color(0xFFFF2D78).copy(alpha = 0.55f), u)
                blob(60f, 80f, 55f, Color(0xFF3D7BFF).copy(alpha = 0.55f), u)
                blob(150f, 95f, 40f, Color(0xFFFFB02E).copy(alpha = 0.4f), u)
                box(5f, 5f, 18f, 94f, Color.White.copy(alpha = 0.12f), 9f, u)
                frame(5f, 5f, 18f, 94f, Color.White.copy(alpha = 0.3f), 9f, u, 0.6f)
                drawCircle(Color.White.copy(alpha = 0.28f), 6f * u, Offset(14f * u, 22f * u))
                for (i in 0..3) drawCircle(Color.White.copy(alpha = 0.7f), 2f * u, Offset(14f * u, (40f + i * 11) * u))
                line(30f, 8f, 46f, Color.White, u, 6f)
                box(62f, 18f, 52f, 52f, Color.White.copy(alpha = 0.16f), 9f, u)
                frame(62f, 18f, 52f, 52f, Color.White.copy(alpha = 0.35f), 9f, u, 0.6f)
                box(120f, 24f, 34f, 40f, Color.White.copy(alpha = 0.09f), 7f, u)
                box(30f, 85f, 124f, 14f, Color.White.copy(alpha = 0.18f), 7f, u)
                frame(30f, 85f, 124f, 14f, Color.White.copy(alpha = 0.35f), 7f, u, 0.6f)
                drawCircle(Color.White, 3.6f * u, Offset(92f * u, 92f * u))
            }
            DesignStyle.WINDOWS -> {
                drawRect(Brush.linearGradient(listOf(Color(0xFF2A2340), Color(0xFF1A1C2A), Color(0xFF3A2A48)), Offset.Zero, Offset(size.width, size.height)))
                blob(120f, 20f, 70f, Color(0xFF7A5CFF).copy(alpha = 0.25f), u)
                box(5f, 5f, 24f, 94f, Color.White.copy(alpha = 0.07f), 5f, u)
                frame(5f, 5f, 24f, 94f, Color.White.copy(alpha = 0.12f), 5f, u, 0.5f)
                box(8f, 10f, 18f, 13f, Color.White.copy(alpha = 0.15f), 3f, u)
                drawCircle(Color(0xFFB4A0FF), 2.5f * u, Offset(17f * u, 15f * u))
                for (i in 0..3) { drawCircle(Color(0xFFBDB8CC), 2.2f * u, Offset(17f * u, (31f + i * 12) * u)); line(13f, 35f + i * 12, 8f, Color(0xFF8E89A0), u, 1.4f) }
                line(36f, 8f, 30f, Color.White, u, 4f)
                line(36f, 18f, 50f, Color.White.copy(alpha = 0.85f), u, 6f)
                for (i in 0..2) box(36f + i * 40f, 30f, 35f, 35f, Color.White.copy(alpha = 0.08f), 6f, u)
                box(48f, 80f, 100f, 18f, Color(0xFF14121C).copy(alpha = 0.92f), 9f, u)
                drawCircle(Color.White, 4.2f * u, Offset(98f * u, 89f * u))
                line(60f, 93f, 76f, Color(0xFF9C86FF), u, 1.4f)
            }
            DesignStyle.LINUX -> {
                drawRect(Color(0xFF0D0B14))
                blob(20f, 20f, 70f, Color(0xFF5B2A86), u)
                blob(140f, 90f, 70f, Color(0xFF1F6F8B), u)
                blob(110f, 0f, 50f, Color(0xFFC2417B).copy(alpha = 0.6f), u)
                val pane = Color(0x9412101E)
                box(5f, 5f, 30f, 72f, pane, 6f, u); frame(5f, 5f, 30f, 72f, Color.White.copy(alpha = 0.14f), 6f, u, 0.6f)
                for (i in 0..4) line(9f, 12f + i * 9, if (i == 0) 22f else 16f, if (i == 0) Color.White else Color(0xFF8F8BA8), u, 2.4f)
                box(39f, 5f, 72f, 72f, pane, 6f, u)
                drawRoundRect(Brush.linearGradient(listOf(Color(0xFF33CCFF), Color(0xFFEE66FF), Color(0xFFFFB38A))), Offset(39f * u, 5f * u), Size(72f * u, 72f * u), CornerRadius(6f * u), style = Stroke(1.2f * u))
                line(45f, 12f, 30f, Color.White, u, 4f)
                for (i in 0..2) { box(45f, 24f + i * 15, 10f, 10f, Color.White.copy(alpha = 0.1f), 2f, u); line(59f, 27f + i * 15, 34f, Color(0xFFCFCBE0), u, 2f) }
                box(115f, 5f, 40f, 94f, pane, 6f, u); frame(115f, 5f, 40f, 94f, Color.White.copy(alpha = 0.14f), 6f, u, 0.6f)
                box(119f, 9f, 32f, 32f, Color.White.copy(alpha = 0.1f), 4f, u)
                line(119f, 46f, 26f, Color(0xFFEE66FF), u, 3f)
                for (i in 0..12) box(119f + i * 2.5f, 56f - (i % 4) * 2f, 1.4f, 4f + (i % 4) * 2f, Color(0xFF33CCFF), 0f, u)
                drawCircle(Brush.linearGradient(listOf(Color(0xFF33CCFF), Color(0xFFEE66FF))), 5f * u, Offset(135f * u, 78f * u))
                box(5f, 81f, 106f, 18f, pane, 6f, u)
                for (i in 0..3) box(9f + i * 25.5f, 85f, 22f, 10f, Color.White.copy(alpha = 0.08f), 2f, u)
            }
            DesignStyle.PIXEL -> {
                drawRect(Color(0xFF1A1C2C))
                box(0f, 0f, 30f, 104f, Color(0xFF29366F), u = u)
                box(30f, 0f, 1.5f, 104f, Color(0xFF566C86), u = u)
                box(5f, 8f, 20f, 4f, Color(0xFFFFCD75), u = u)
                box(6f, 18f, 20f, 9f, Color(0xFF000000).copy(alpha = 0.45f), u = u)
                box(4f, 16f, 20f, 9f, Color(0xFFFFCD75), u = u)
                for (i in 0..3) box(8f, 32f + i * 9, 14f, 3f, Color(0xFFF4F4F4).copy(alpha = 0.7f), u = u)
                box(37f, 6f, 117f, 10f, Color(0xFF333C57), u = u)
                drawRect(Brush.horizontalGradient(listOf(Color(0xFF5D275D), Color(0xFFB13E53), Color(0xFFEF7D57))), Offset(37f * u, 22f * u), Size(117f * u, 28f * u))
                box(42f, 28f, 46f, 5f, Color(0xFFFFCD75), u = u)
                for (i in 0..2) { box(37f + i * 40f, 56f, 36f, 26f, Color(0xFF333C57), u = u); box(51f + i * 40f, 63f, 6f, 10f, Color(0xFF566C86), u = u) }
                box(37f, 88f, 117f, 11f, Color(0xFF41A6F6).copy(alpha = 0.25f), u = u)
                box(37f, 88f, 40f, 11f, Color(0xFFFFCD75).copy(alpha = 0.5f), u = u)
                box(92f, 91f, 5f, 5f, Color(0xFFF4F4F4), u = u)
            }
            DesignStyle.TERMINAL -> {
                drawRect(Color(0xFF1E1E2E))
                box(5f, 5f, 26f, 26f, Color(0xFF45475A), 3f, u)
                line(36f, 7f, 30f, Color(0xFFA6E3A1), u, 2f)
                line(36f, 13f, 92f, Color(0xFFCBA6F7), u, 6f)
                for (i in 0..36) box(36f + i * 3.2f, 26f - (i * 7 % 5), 2f, 3f + (i * 7 % 5), Color(0xFF94E2D5), 0f, u)
                frame(5f, 38f, 82f, 58f, Color(0xFF6C7086), 4f, u, 0.8f)
                box(9f, 35f, 18f, 5f, Color(0xFF1E1E2E), u = u); line(10f, 36f, 16f, Color(0xFFFAB387), u, 2.4f)
                for (i in 0..4) line(10f, 46f + i * 9, 50f - i * 5, Color(0xFFCDD6F4).copy(alpha = 0.75f), u, 2.4f)
                frame(92f, 38f, 63f, 58f, Color(0xFF6C7086), 4f, u, 0.8f)
                box(96f, 35f, 14f, 5f, Color(0xFF1E1E2E), u = u); line(97f, 36f, 12f, Color(0xFFCBA6F7), u, 2.4f)
                for (i in 0..5) { line(96f, 45f + i * 8, 6f, Color(0xFF6C7086), u, 2.4f); line(105f, 45f + i * 8, 34f, if (i == 2) Color(0xFFFAB387) else Color(0xFFCDD6F4), u, 2.4f) }
                line(5f, 99f, 120f, Color(0xFF6C7086), u, 2f)
            }
            DesignStyle.ARCH -> {
                drawRect(Color(0xFF282828))
                line(5f, 4f, 30f, Color(0xFFFABD2F), u, 4f)
                line(40f, 4.5f, 14f, Color(0xFFB8BB26), u, 2.5f); line(58f, 4.5f, 14f, Color(0xFF8EC07C), u, 2.5f)
                val br = Color(0xFF7C6F64)
                frame(5f, 13f, 30f, 70f, br, u = u, s = 0.8f)
                box(8f, 18f, 22f, 4f, Color(0xFFFABD2F), u = u)
                for (i in 0..5) line(8f, 26f + i * 6, if (i % 3 == 2) 14f else 20f, Color(0xFFEBDBB2).copy(alpha = 0.7f), u, 2.2f)
                frame(39f, 13f, 76f, 70f, Color(0xFFFE8019), u = u, s = 0.8f)
                box(43f, 18f, 24f, 24f, Color(0xFF504945), u = u)
                line(71f, 22f, 34f, Color(0xFFFABD2F), u, 4f)
                box(71f, 32f, 16f, 6f, Color(0xFFFE8019), u = u)
                for (i in 0..3) line(43f, 50f + i * 7, 64f - i * 8, Color(0xFFEBDBB2).copy(alpha = 0.75f), u, 2.2f)
                frame(119f, 13f, 36f, 40f, br, u = u, s = 0.8f)
                box(122f, 17f, 30f, 30f, Color(0xFF504945), u = u)
                frame(119f, 57f, 36f, 26f, br, u = u, s = 0.8f)
                for (i in 0..2) line(122f, 62f + i * 6, 26f, if (i == 1) Color(0xFFFABD2F) else Color(0xFFA89984), u, 2f)
                frame(5f, 87f, 150f, 13f, br, u = u, s = 0.8f)
                line(9f, 92.5f, 140f, Color(0xFF504945), u, 2f); line(9f, 92.5f, 50f, Color(0xFFFABD2F), u, 2f)
            }
            null -> {
                drawRect(Brush.verticalGradient(listOf(Color(0xFF2B1A12), Color(0xFF5A3A1E))))
                blob(80f, 30f, 70f, Color(0xFFFFD27A).copy(alpha = 0.45f), u)
                val gold = Color(0xFFE9C46A)
                box(76f, 14f, 8f, 52f, gold, 1f, u)
                box(62f, 26f, 36f, 8f, gold, 1f, u)
                box(20f, 76f, 120f, 18f, Color.Black.copy(alpha = 0.3f), 9f, u)
                line(30f, 83f, 50f, gold, u, 3f)
            }
        }
    }
}

/** Settings: every design as a card with its drawing; tap to switch the whole app. */
@Composable
fun DesignGallery(selected: DesignStyle?, styles: List<DesignStyle?>, label: (DesignStyle?) -> String, hint: (DesignStyle?) -> String, onPick: (DesignStyle?) -> Unit) {
    val cs = MaterialTheme.colorScheme
    val state = rememberLazyListState()
    LaunchedEffect(Unit) { styles.indexOf(selected).takeIf { it > 0 }?.let { state.scrollToItem((it - 1).coerceAtLeast(0)) } }
    Box {
        LazyRow(state = state, contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(styles, key = { it?.name ?: "christian" }) { st ->
                val on = st == selected
                val k by animateFloatAsState(if (on) 1f else 0f, label = "pick")
                val shape = RoundedCornerShape(18.dp)
                Column(
                    Modifier.width(176.dp).clip(shape).background(cs.surfaceContainerHigh)
                        .border((1 + k * 1.5f).dp, if (on) cs.primary else cs.outlineVariant.copy(alpha = 0.6f), shape)
                        .clickable { onPick(st) }.padding(8.dp),
                ) {
                    Box {
                        DesignThumb(st, Modifier.fillMaxWidth().height(104.dp).clip(RoundedCornerShape(12.dp)))
                        if (on) Box(
                            Modifier.align(Alignment.TopEnd).padding(6.dp).size(22.dp).clip(CircleShape).background(cs.primary),
                            contentAlignment = Alignment.Center,
                        ) { Icon(Icons.Rounded.Check, null, Modifier.size(15.dp), tint = cs.onPrimary) }
                    }
                    Text(label(st), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1, modifier = Modifier.padding(start = 4.dp, top = 8.dp))
                    Text(hint(st), style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, maxLines = 3, minLines = 3, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.padding(start = 4.dp, bottom = 2.dp))
                }
            }
        }
        EdgeArrows(state)
    }
}

/** One line on what each design feels like, for the gallery. */
fun designHint(style: DesignStyle?): String = when (style) {
    DesignStyle.MATERIAL -> t("Soft tonal colors, the Android look")
    DesignStyle.GLASS -> t("See-through glass over color, the iPhone look")
    DesignStyle.WINDOWS -> t("Fluent dock and a floating player island")
    DesignStyle.LINUX -> t("Glass panes on a wallpaper, Hyprland vibe")
    DesignStyle.PIXEL -> t("8-bit blocks and a retro palette")
    DesignStyle.TERMINAL -> t("Tabs, boxes and a visualizer, like a modern terminal")
    DesignStyle.ARCH -> t("Keyboard-first TUI panes, gruvbox colors")
    null -> t("Warm, calm, for worship")
}
