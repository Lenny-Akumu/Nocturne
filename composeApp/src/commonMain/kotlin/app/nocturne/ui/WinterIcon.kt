package app.nocturne.ui

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.PathParser
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

// Keep in sync with tools/icons/gen_icons.py (WINTER).
val WINTER_ICONS = listOf("Snowcap", "Santa hat", "Garland", "Candy cane", "Aurora night", "Bauble")

private fun p(d: String): Path = PathParser().parsePathString(d).toPath()
private val UP by lazy { p("M100 32 A68 68 0 0 1 168 100") }
private val LO by lazy { p("M100 168 A68 68 0 0 1 32 100") }
private val WV by lazy { p("M56 100 Q70 72 84 100 T112 100 T144 100") }
private val tile by lazy { Path().apply { addRoundRect(androidx.compose.ui.geometry.RoundRect(0f, 0f, 200f, 200f, CornerRadius(44f))) } }
private val SNOW = listOf(
    floatArrayOf(30f, 40f, 2f, .8f), floatArrayOf(48f, 24f, 1.5f, .6f), floatArrayOf(160f, 30f, 2f, .7f), floatArrayOf(178f, 58f, 1.4f, .6f),
    floatArrayOf(24f, 140f, 1.6f, .6f), floatArrayOf(176f, 150f, 2f, .7f), floatArrayOf(140f, 20f, 1.2f, .5f), floatArrayOf(70f, 176f, 1.5f, .5f),
)

private fun c(v: Long) = Color(v)
private fun DrawScope.dots(pts: List<FloatArray>, col: Color = Color.White) = pts.forEach { drawCircle(col.copy(alpha = it[3]), it[2], Offset(it[0], it[1])) }
private fun DrawScope.flake(x: Float, y: Float, r: Float, a: Float = 0.9f, w: Float = 1.4f) {
    for (i in 0 until 6) {
        val t = i * PI.toFloat() / 3
        drawLine(Color.White.copy(alpha = a), Offset(x, y), Offset(x + r * cos(t), y + r * sin(t)), w, StrokeCap.Round)
    }
}
private fun DrawScope.ring(up: Color, lo: Color, w: Float = 12f) {
    drawPath(UP, up, style = Stroke(w, cap = StrokeCap.Round))
    drawPath(LO, lo, style = Stroke(w, cap = StrokeCap.Round))
}
private fun wave(vararg stops: Pair<Float, Color>, end: Offset = Offset(140f, 110f)) =
    Brush.linearGradient(*stops, start = Offset(56f, 86f), end = end)
private fun DrawScope.back(b: Brush) = drawRoundRect(b, size = Size(200f, 200f), cornerRadius = CornerRadius(44f))
private fun DrawScope.back(col: Color) = drawRoundRect(col, size = Size(200f, 200f), cornerRadius = CornerRadius(44f))

/** One of the six winter icons (1-based), in 200-unit geometry scaled to this scope. */
fun DrawScope.drawWinterIcon(n: Int) {
    val k = size.minDimension / 200f
    scale(k, k, pivot = Offset.Zero) {
        when (n) {
            1 -> snowcap()
            2 -> santa()
            3 -> garland()
            4 -> candy()
            5 -> aurora()
            else -> bauble()
        }
    }
}

private fun DrawScope.snowcap() {
    clipPath(tile) {
        back(Brush.verticalGradient(0f to c(0xFF101A33), 1f to c(0xFF0A0E1C), startY = 0f, endY = 200f))
        drawPath(p("M0 170 Q50 150 100 166 T200 160 V200 H0Z"), c(0xFFE8F3FF).copy(alpha = .95f))
    }
    ring(c(0xFFDDEFFF), c(0xFF5E9BFF))
    drawPath(WV, wave(0f to Color.White, .5f to c(0xFF8FD0FF), 1f to c(0xFF3B6BE0)), style = Stroke(14f, cap = StrokeCap.Round))
    drawPath(p("M96 25 A75 75 0 0 1 152 46"), Color.White, style = Stroke(9f, cap = StrokeCap.Round))
    dots(listOf(floatArrayOf(112f, 30f, 5f, 1f), floatArrayOf(128f, 34f, 6f, 1f), floatArrayOf(142f, 40f, 4.5f, 1f), floatArrayOf(124f, 40f, 3f, 1f), floatArrayOf(136f, 46f, 2.6f, 1f)))
    dots(SNOW)
    flake(36f, 70f, 6f)
    flake(168f, 128f, 5f, .7f)
}

private fun DrawScope.santa() {
    back(c(0xFF0E0B16))
    ring(c(0xFFD9C8FF), c(0xFF7B4DF0))
    drawPath(WV, wave(0f to c(0xFFE2D4FF), .5f to c(0xFF9B6BFF), 1f to c(0xFF4B2A9E), end = Offset(72f, 137f)), style = Stroke(14f, cap = StrokeCap.Round))
    translate(4f, 18f) {
        rotate(-14f, Offset(100f, 40f)) {
            translate(10f * .9f, 4f * .9f) {
                scale(.9f, .9f, pivot = Offset.Zero) {
                    drawPath(p("M66 40 C70 8 108 0 146 18 C136 20 128 26 134 40 Z"), Brush.linearGradient(0f to c(0xFFFF4D5E), 1f to c(0xFFB3122A), start = Offset(66f, 4f), end = Offset(146f, 40f)))
                    drawRoundRect(Color.White, Offset(60f, 34f), Size(80f, 15f), CornerRadius(7.5f))
                    drawCircle(Color.White, 9f, Offset(147f, 19f))
                }
            }
        }
    }
    dots(SNOW.drop(3))
}

private fun DrawScope.garland() {
    back(c(0xFF0B0F0D))
    ring(c(0xFF2F5E46), c(0xFF2F5E46), 4f)
    drawPath(WV, wave(0f to c(0xFFFFF3C4), .5f to c(0xFFFFC24B), 1f to c(0xFFD9822B)), style = Stroke(14f, cap = StrokeCap.Round))
    val cols = listOf(0xFFFF5A6A, 0xFFFFD24B, 0xFF4BE38A, 0xFF5AB8FF, 0xFFC78BFF).map(::c)
    fun bulbs(from: Int, shift: Int) = (0..5).forEach { i ->
        val a = (from + i * 18) * PI / 180
        val o = Offset(100f + 68f * cos(a).toFloat(), 100f + 68f * sin(a).toFloat())
        val col = cols[(i + shift) % 5]
        drawCircle(Brush.radialGradient(0f to col.copy(alpha = .7f), 1f to Color.Transparent, center = o, radius = 14f), 14f, o)
        drawCircle(col, 5.5f, o)
    }
    bulbs(-90, 0)
    bulbs(90, 2)
}

private fun DrawScope.candy() {
    back(c(0xFF140B10))
    val dash = PathEffect.dashPathEffect(floatArrayOf(9f, 9f))
    for (arc in listOf(UP, LO)) {
        drawPath(arc, Color.White, style = Stroke(13f, cap = StrokeCap.Round))
        drawPath(arc, c(0xFFE8243C), style = Stroke(13f, pathEffect = dash))
    }
    drawPath(WV, wave(0f to c(0xFFE9FFF4), .5f to c(0xFF5BE3A6), 1f to c(0xFF139A6A)), style = Stroke(14f, cap = StrokeCap.Round))
    rotate(-30f, Offset(160f, 146f)) { drawOval(c(0xFF1E9B5A), Offset(147f, 140f), Size(26f, 12f)) }
    rotate(20f, Offset(146f, 158f)) { drawOval(c(0xFF18804A), Offset(133f, 152f), Size(26f, 12f)) }
    drawCircle(c(0xFFFF3B4E), 4.5f, Offset(152f, 148f))
    drawCircle(c(0xFFE0213A), 4f, Offset(158f, 155f))
    dots(SNOW.take(4))
}

private fun DrawScope.aurora() {
    clipPath(tile) {
        back(Brush.verticalGradient(0f to c(0xFF0A1230), .7f to c(0xFF1A1240), 1f to c(0xFF2A1650), startY = 0f, endY = 200f))
        dots(listOf(floatArrayOf(40f, 36f, 1.4f, .9f), floatArrayOf(60f, 52f, 1f, .7f), floatArrayOf(150f, 40f, 1.6f, .9f), floatArrayOf(170f, 70f, 1f, .6f),
            floatArrayOf(126f, 26f, 1.1f, .7f), floatArrayOf(30f, 96f, 1f, .5f), floatArrayOf(178f, 110f, 1.2f, .6f)))
        drawPath(p("M0 178 Q60 156 120 172 T200 166 V200 H0Z"), c(0xFFDCE8FF))
        drawPath(p("M0 188 Q70 172 200 186 V200 H0Z"), c(0xFFB7C9F2))
    }
    ring(c(0xFFEAF2FF), c(0xFF6E8CFF))
    val g = Brush.linearGradient(0f to c(0xFF7CFFC4), .5f to c(0xFF36D6E0), 1f to c(0xFFA67CFF), start = Offset(56f, 100f), end = Offset(144f, 100f))
    for ((w, a) in listOf(34f to .08f, 26f to .12f, 20f to .18f)) drawPath(WV, g, alpha = a, style = Stroke(w, cap = StrokeCap.Round))
    drawPath(WV, g, style = Stroke(14f, cap = StrokeCap.Round))
    flake(160f, 150f, 6f, .8f, 1.3f)
}

private fun DrawScope.bauble() {
    back(c(0xFF0E0B16))
    drawLine(c(0xFFFFE08A), Offset(100f, 0f), Offset(100f, 40f), 2f)
    drawCircle(Brush.radialGradient(0f to c(0xFFC9A8FF), .5f to c(0xFF7B4DF0), 1f to c(0xFF2E1470), center = Offset(80f, 90f), radius = 106f), 66f, Offset(100f, 116f))
    drawRoundRect(Brush.horizontalGradient(0f to c(0xFFB8862E), .5f to c(0xFFFFE08A), 1f to c(0xFFB8862E), startX = 86f, endX = 114f), Offset(86f, 38f), Size(28f, 16f), CornerRadius(3f))
    drawPath(p("M93 38 Q100 26 107 38"), c(0xFFFFE08A), style = Stroke(2.5f))
    rotate(-35f, Offset(74f, 84f)) { drawOval(Color.White.copy(alpha = .28f), Offset(58f, 75f), Size(32f, 18f)) }
    translate(100f, 116f) {
        scale(.62f, .62f, pivot = Offset.Zero) {
            translate(-100f, -100f) {
                drawPath(UP, Color.White, style = Stroke(12f, cap = StrokeCap.Round))
                drawPath(LO, c(0xFFE6DAFF).copy(alpha = .75f), style = Stroke(12f, cap = StrokeCap.Round))
                drawPath(WV, Color.White, style = Stroke(14f, cap = StrokeCap.Round))
            }
        }
    }
    flake(150f, 160f, 5f, .85f)
    dots(listOf(floatArrayOf(40f, 150f, 1.6f, .7f), floatArrayOf(164f, 58f, 1.8f, .8f), floatArrayOf(32f, 60f, 1.3f, .6f)))
}

/** A winter icon is on (and Halloween isn't), so the launch gets snow and Santa. */
fun winterNow(): Boolean = app.nocturne.AppGraph.instance.settings.value.let { it.winterIcon > 0 && !it.halloweenIcon && !isHalloween() }
