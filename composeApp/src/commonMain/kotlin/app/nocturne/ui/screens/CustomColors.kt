package app.nocturne.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FormatColorFill
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import app.nocturne.AppGraph
import app.nocturne.i18n.t
import app.nocturne.ui.components.scrollWithBar
import app.nocturne.ui.kit.AlertDialog
import app.nocturne.ui.kit.Icon
import app.nocturne.ui.kit.OutlinedTextField
import app.nocturne.ui.kit.Slider
import app.nocturne.ui.kit.TextButton
import app.nocturne.ui.theme.ColorRole

@Composable
fun CustomColorsDialog(onDismiss: () -> Unit) {
    val graph = AppGraph.instance
    val s by graph.settings.state.collectAsState()
    var editing by remember { mutableStateOf<ColorRole?>(null) }
    val cs = MaterialTheme.colorScheme
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Rounded.FormatColorFill, null) },
        title = { Text(t("Custom colors")) },
        text = {
            Column(Modifier.heightIn(max = 460.dp).scrollWithBar(rememberScrollState()).padding(end = 10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(t("Tap a part to paint it. Works with every design and the light and dark theme."), style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                Spacer(Modifier.height(8.dp))
                MiniWindow(null, Modifier.fillMaxWidth().height(150.dp))
                Spacer(Modifier.height(8.dp))
                ColorRole.entries.forEach { r ->
                    val custom = s.customColors[r.key]
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { editing = r }.padding(horizontal = 8.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        MiniWindow(r, Modifier.size(78.dp, 54.dp))
                        Column(Modifier.weight(1f).padding(start = 14.dp)) {
                            Text(t(r.label), style = MaterialTheme.typography.bodyLarge)
                            Text(if (custom != null) hex(Color(custom)) else t(r.hint), style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                        }
                        if (custom != null) TextButton(onClick = { graph.settings.update { it.copy(customColors = it.customColors - r.key) } }) { Text(t("Reset")) }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(t("Done")) } },
        dismissButton = {
            if (s.customColors.isNotEmpty()) TextButton(onClick = { graph.settings.update { it.copy(customColors = emptyMap()) } }) { Text(t("Reset all")) }
        },
    )
    editing?.let { r ->
        ColorPickerDialog(t(r.label), Color(s.customColors[r.key] ?: r.current(cs).toArgb().toLong()), onDismiss = { editing = null }) { c ->
            graph.settings.update { it.copy(customColors = it.customColors + (r.key to (c.toArgb().toLong() and 0xFFFFFFFFL))) }
            editing = null
        }
    }
}

private val Swatches = listOf(
    0xFF000000, 0xFF0E0B16, 0xFF141218, 0xFF1C1B22, 0xFF2A2633, 0xFF3A3445, 0xFFFFFFFF, 0xFFF4F1F8,
    0xFF8B5CF6, 0xFFB36BFF, 0xFFEC4899, 0xFFFF5C7A, 0xFFE5484D, 0xFFFE8019, 0xFFFABD2F, 0xFF22C55E,
    0xFF14B8A6, 0xFF0EA5E9, 0xFF3B82F6, 0xFF6366F1,
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ColorPickerDialog(title: String, initial: Color, onDismiss: () -> Unit, onPick: (Color) -> Unit) {
    val start = remember { hsv(initial) }
    var h by remember { mutableFloatStateOf(start[0]) }
    var sat by remember { mutableFloatStateOf(start[1]) }
    var v by remember { mutableFloatStateOf(start[2]) }
    var text by remember { mutableStateOf(hex(initial)) }
    val color = Color.hsv(h, sat, v)
    fun set(c: Color) { val x = hsv(c); h = x[0]; sat = x[1]; v = x[2]; text = hex(c) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.fillMaxWidth().height(56.dp).clip(RoundedCornerShape(14.dp)).background(color).border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(14.dp)))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Swatches.forEach { c ->
                        Box(Modifier.size(28.dp).clip(CircleShape).background(Color(c)).border(1.dp, MaterialTheme.colorScheme.outline, CircleShape).clickable { set(Color(c)) })
                    }
                }
                Track(Brush.horizontalGradient((0..6).map { Color.hsv(it * 60f % 360f, 1f, 1f) }))
                Slider(h, { h = it; text = hex(Color.hsv(h, sat, v)) }, valueRange = 0f..359.9f)
                Track(Brush.horizontalGradient(listOf(Color.hsv(h, 0f, v), Color.hsv(h, 1f, v))))
                Slider(sat, { sat = it; text = hex(Color.hsv(h, sat, v)) })
                Track(Brush.horizontalGradient(listOf(Color.Black, Color.hsv(h, sat, 1f))))
                Slider(v, { v = it; text = hex(Color.hsv(h, sat, v)) })
                OutlinedTextField(text, { new ->
                    text = new.take(9)
                    parse(new)?.let { c -> val x = hsv(c); h = x[0]; sat = x[1]; v = x[2] }
                }, singleLine = true, label = { Text("HEX") }, modifier = Modifier.width(180.dp))
            }
        },
        confirmButton = { TextButton(onClick = { onPick(color) }) { Text(t("Apply")) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(t("Cancel")) } },
    )
}

@Composable
private fun Track(brush: Brush) = Box(Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)).background(brush))

private fun hex(c: Color) = "#" + (c.toArgb() and 0xFFFFFF).toString(16).padStart(6, '0').uppercase()

private fun parse(s: String): Color? {
    val h = s.trim().removePrefix("#")
    if (h.length != 6) return null
    return h.toLongOrNull(16)?.let { Color(0xFF000000 or it) }
}

private fun hsv(c: Color): FloatArray {
    val r = c.red; val g = c.green; val b = c.blue
    val mx = maxOf(r, g, b); val mn = minOf(r, g, b); val d = mx - mn
    val hue = when {
        d == 0f -> 0f
        mx == r -> 60f * (((g - b) / d) % 6f)
        mx == g -> 60f * (((b - r) / d) + 2f)
        else -> 60f * (((r - g) / d) + 4f)
    }.let { if (it < 0) it + 360f else it }
    return floatArrayOf(hue.coerceIn(0f, 359.9f), if (mx == 0f) 0f else d / mx, mx)
}

/** A tiny mock of the app window; in the small one the part [focus] paints is purple, the rest stays grey. */
@Composable
private fun MiniWindow(focus: ColorRole?, modifier: Modifier) {
    val cs = MaterialTheme.colorScheme
    val big = focus == null
    val r = RoundedCornerShape(if (big) 12.dp else 8.dp)
    fun c(role: ColorRole, normal: Color): Color = when {
        big -> normal
        focus == role -> Hi
        else -> Color(0xFF808080).copy(alpha = if (normal.luminance() > 0.5f) 0.55f else 0.25f).compositeOver(cs.surfaceContainerHigh)
    }
    val accent = if (big) cs.primary else c(ColorRole.ACCENT, cs.primary)
    val pad = if (big) 10.dp else 4.dp
    val gap = if (big) 6.dp else 3.dp
    val line = if (big) 6.dp else 3.dp
    val bg = if (big) cs.background else if (focus == ColorRole.BACKGROUND) Hi else cs.surfaceContainerLowest
    val edge = if (big) cs.outlineVariant else if (focus == ColorRole.BORDER) Hi else cs.outlineVariant.copy(alpha = 0.5f)
    val edgeW = if (focus == ColorRole.BORDER) 2.dp else 1.dp
    Box(modifier.clip(r).background(bg).border(edgeW, edge, r).padding(pad)) {
        Column(verticalArrangement = Arrangement.spacedBy(gap)) {
            Row(horizontalArrangement = Arrangement.spacedBy(gap), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.width(if (big) 70.dp else 22.dp).height(line + 2.dp).clip(RoundedCornerShape(3.dp)).background(c(ColorRole.TEXT, cs.onSurface)))
                Box(Modifier.width(if (big) 34.dp else 12.dp).height(line + 2.dp).clip(CircleShape).background(c(ColorRole.SELECTED, cs.secondaryContainer)))
                Spacer(Modifier.weight(1f))
                Box(Modifier.width(if (big) 30.dp else 10.dp).height(line).clip(RoundedCornerShape(3.dp)).background(c(ColorRole.ERROR, cs.error)))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                Column(
                    Modifier.weight(1f).clip(RoundedCornerShape(6.dp)).background(c(ColorRole.CARD, cs.surfaceContainer))
                        .border(if (focus == ColorRole.BORDER) 2.dp else 1.dp, edge, RoundedCornerShape(6.dp)).padding(gap),
                    verticalArrangement = Arrangement.spacedBy(gap),
                ) {
                    repeat(if (big) 3 else 2) { i ->
                        Row(horizontalArrangement = Arrangement.spacedBy(gap), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(if (big) 16.dp else 6.dp).clip(RoundedCornerShape(3.dp)).background(accent.copy(alpha = 0.35f + i * 0.2f)))
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Box(Modifier.width(if (big) 60.dp else 18.dp).height(line).clip(RoundedCornerShape(2.dp)).background(c(ColorRole.TEXT, cs.onSurface)))
                                Box(Modifier.width(if (big) 40.dp else 12.dp).height(line - 1.dp).clip(RoundedCornerShape(2.dp)).background(c(ColorRole.MUTED, cs.onSurfaceVariant)))
                            }
                        }
                    }
                }
                Column(
                    Modifier.width(if (big) 84.dp else 26.dp).clip(RoundedCornerShape(6.dp)).background(c(ColorRole.RAISED, cs.surfaceContainerHigh)).padding(gap),
                    verticalArrangement = Arrangement.spacedBy(gap),
                ) {
                    repeat(2) { Box(Modifier.fillMaxWidth().height(line).clip(RoundedCornerShape(2.dp)).background(c(ColorRole.TEXT, cs.onSurface.copy(alpha = 0.7f)))) }
                    Box(Modifier.fillMaxWidth().height(if (big) 18.dp else 7.dp).clip(CircleShape).background(accent))
                }
            }
            if (big) Box(Modifier.fillMaxWidth().height(4.dp).clip(CircleShape).background(cs.surfaceContainerHigh)) {
                Box(Modifier.fillMaxWidth(0.45f).height(4.dp).clip(CircleShape).background(cs.primary))
            }
        }
    }
}

private val Hi = Color(0xFF7C5CFF)
