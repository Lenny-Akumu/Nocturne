package app.nocturne.ui.player

import app.nocturne.ui.components.scrollWithBar
import kotlinx.coroutines.launch
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.ChevronLeft
import app.nocturne.ui.demo
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.rounded.Add
import androidx.compose.ui.input.pointer.PointerEventPass
import app.nocturne.ui.kit.AlertDialog
import app.nocturne.ui.kit.OutlinedTextField
import app.nocturne.ui.kit.TextButton
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import androidx.compose.ui.draw.clip
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ExpandMore
import app.nocturne.ui.kit.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.draw.rotate
import app.nocturne.player.AudioFx
import androidx.compose.foundation.clickable
import app.nocturne.i18n.t
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import app.nocturne.ui.kit.FilterChip
import androidx.compose.material3.MaterialTheme
import app.nocturne.ui.kit.ModalBottomSheet
import app.nocturne.ui.kit.OutlinedButton
import app.nocturne.ui.kit.Slider
import app.nocturne.ui.kit.Switch
import app.nocturne.ui.kit.windowHeightCap
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.nocturne.AppGraph
import app.nocturne.player.Eq
import app.nocturne.player.TrackVersion
import androidx.compose.foundation.border
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.foundation.background
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import kotlin.math.abs
import kotlin.math.roundToInt

private fun bandLabel(hz: Float) = if (hz >= 1000) "${(hz / 100).roundToInt() / 10.0}".removeSuffix(".0") + " kHz" else "${hz.roundToInt()} Hz"

@Composable
fun AudioSheet(onDismiss: () -> Unit) {
    val graph = AppGraph.instance
    val settings by graph.settings.state.collectAsState()
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val fx = graph.player.audioFx

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheet) {
        Column(Modifier.demo("sheet_close", onDismiss).windowHeightCap(0.88f).navigationBarsPadding().scrollWithBar(rememberScrollState()).padding(horizontal = 24.dp).padding(bottom = 24.dp)) {
            Text(t("Versions"), style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.height(12.dp))
            VersionPicker(settings.playbackSpeed, settings.reverb) { sp, rv, preset ->
                // a preset's speed plays as that version; one set by hand is plain speed
                graph.settings.update { it.copy(playbackSpeed = sp, reverb = rv ?: it.reverb, versionSpeed = when (preset) { true -> sp; false -> 0f; null -> it.versionSpeed }) }
            }
            Spacer(Modifier.height(20.dp))
            var fxOpen by rememberSaveable { mutableStateOf(app.nocturne.ui.PromoShot.open == "eqfx") }
            val chevron by animateFloatAsState(if (fxOpen) 180f else 0f)
            Row(
                Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).clickable { fxOpen = !fxOpen }.padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(t("Effects"), style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
                Icon(Icons.Rounded.ExpandMore, null, Modifier.rotate(chevron), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            AnimatedVisibility(fxOpen, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
                Column {
                    Spacer(Modifier.height(4.dp))
                    if (AudioFx.NORMALIZE in fx) FxSwitch("Normalize volume", "Even out loud and quiet tracks", settings.normalizeVolume) { v -> graph.settings.update { it.copy(normalizeVolume = v) } }
                    if (AudioFx.SPATIAL in fx) FxSwitch("Spatial sound", "Wider, more open stereo", settings.spatialAudio) { v -> graph.settings.update { it.copy(spatialAudio = v) } }
                    if (AudioFx.EIGHT_D in fx) FxSwitch("8D audio", "Sound slowly circles around your head — best with headphones", settings.eightD) { v -> graph.settings.update { it.copy(eightD = v) } }
                    // instrumental lookup works everywhere; the DSP fallback only where the engine has it
                    FxSwitch(
                        "Vocal remover",
                        if (AudioFx.VOCAL_REMOVER in fx) "Karaoke: plays the instrumental version, or cuts the centered vocals" else "Karaoke: plays the instrumental version when there is one",
                        settings.vocalRemover,
                    ) { v -> graph.settings.update { it.copy(vocalRemover = v) } }
                    if (AudioFx.EQUALIZER in fx && AudioFx.SPATIAL in fx) {
                        var rev by remember(settings.reverb) { mutableFloatStateOf(settings.reverb) }
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
                            Text(t("Reverb"), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                            Text(if (rev < 0.01f) t("Off") else "${(rev * 100).roundToInt()}%", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                        }
                        Slider(value = rev, onValueChange = { rev = it }, onValueChangeFinished = { graph.settings.update { it.copy(reverb = rev) } }, valueRange = 0f..1f)
                    }
                    var fade by remember(settings.crossfadeSec) { mutableFloatStateOf(settings.crossfadeSec.toFloat()) }
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
                        Column(Modifier.weight(1f)) {
                            Text(t("DJ transitions"), style = MaterialTheme.typography.bodyLarge)
                            Text(t("Songs mix on the beat, the bass swaps over"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text(if (fade < 1f) t("Off") else t("%s s", fade.roundToInt()), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    }
                    Slider(
                        value = fade,
                        onValueChange = { fade = it.roundToInt().toFloat() },
                        onValueChangeFinished = { graph.settings.update { it.copy(crossfadeSec = fade.roundToInt()) } },
                        valueRange = 0f..12f,
                        steps = 11,
                    )
                }
            }

            if (AudioFx.EQUALIZER in fx) {
                Spacer(Modifier.height(20.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(t("Equalizer"), style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
                    Switch(checked = settings.eqEnabled, onCheckedChange = { v -> graph.settings.update { it.copy(eqEnabled = v) } })
                }
                Spacer(Modifier.height(12.dp))
                var editing by remember { mutableStateOf<String?>(null) }
                var extraToast by remember { mutableStateOf(false) }
                LaunchedEffect(extraToast) { if (extraToast) { delay(2200); extraToast = false } }
                val custom = settings.customEqPresets
                val presetRow = androidx.compose.foundation.lazy.rememberLazyListState()
                val arrows = app.nocturne.platformKind == app.nocturne.PlatformKind.DESKTOP
                val rowScope = androidx.compose.runtime.rememberCoroutineScope()
                androidx.compose.foundation.layout.Row(verticalAlignment = Alignment.CenterVertically) {
                if (arrows) IconButton(onClick = { rowScope.launch { presetRow.animateScrollBy(-360f) } }, enabled = presetRow.canScrollBackward) {
                    Icon(Icons.Rounded.ChevronLeft, t("Back"))
                }
                LazyRow(Modifier.weight(1f), state = presetRow, horizontalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(end = 8.dp)) {
                    val names = listOf("Custom") + Eq.presets.keys + custom.keys
                    items(names) { name ->
                        val bass = name == "Bass Boost"
                        val extra = bass && settings.eqPreset == Eq.EXTRA_BASS
                        val user = name in custom && name !in Eq.presets
                        FilterChip(
                            selected = settings.eqPreset == name || extra,
                            onClick = {
                                val gains = if (user) custom[name] else Eq.presets[name]
                                graph.settings.update {
                                    if (gains == null) it.copy(eqPreset = name, eqEnabled = true)
                                    else it.copy(eqPreset = name, eqGains = gains, eqEnabled = true)
                                }
                            },
                            label = { Text(if (extra) t("Extra Bass Boost") else t(name)) },
                            modifier = Modifier
                                .then(if (bass) Modifier.longPress(name) {
                                    val on = graph.settings.value.eqPreset != Eq.EXTRA_BASS
                                    graph.settings.update {
                                        if (on) it.copy(eqPreset = Eq.EXTRA_BASS, eqGains = Eq.extraBass, eqEnabled = true)
                                        else it.copy(eqPreset = name, eqGains = Eq.presets.getValue(name), eqEnabled = true)
                                    }
                                    extraToast = on
                                } else if (user) Modifier.longPress(name) { editing = name } else Modifier)
                                .demo("preset_$name") {
                                    Eq.presets[name]?.let { gains -> graph.settings.update { it.copy(eqPreset = name, eqGains = gains, eqEnabled = true) } }
                                },
                        )
                    }
                    item {
                        FilterChip(
                            selected = false,
                            onClick = { editing = "" },
                            label = { Text(t("Save preset")) },
                            leadingIcon = { Icon(Icons.Rounded.Add, null, Modifier.size(18.dp)) },
                        )
                    }
                }
                if (arrows) IconButton(onClick = { rowScope.launch { presetRow.animateScrollBy(360f) } }, enabled = presetRow.canScrollForward) {
                    Icon(Icons.Rounded.ChevronRight, t("Next"))
                }
                }
                AnimatedVisibility(extraToast, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
                    Text(t("Extra Bass Boost unlocked"), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(top = 8.dp))
                }
                if (custom.isNotEmpty()) {
                    Text(t("Hold a preset to rename it"), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 6.dp))
                }
                editing?.let { old ->
                    PresetDialog(
                        initial = old.ifEmpty { t("Preset %s", custom.size + 1) },
                        isNew = old.isEmpty(),
                        taken = { n -> n != old && (n in custom || n in Eq.presets || n == "Custom" || n == Eq.EXTRA_BASS) },
                        onDismiss = { editing = null },
                        onDelete = {
                            graph.settings.update { it.copy(customEqPresets = it.customEqPresets - old, eqPreset = if (it.eqPreset == old) "Custom" else it.eqPreset) }
                            editing = null
                        },
                    ) { n ->
                        graph.settings.update {
                            if (old.isEmpty()) it.copy(customEqPresets = it.customEqPresets + (n to it.eqGains), eqPreset = n, eqEnabled = true)
                            else it.copy(
                                customEqPresets = it.customEqPresets.entries.associate { (k, v) -> (if (k == old) n else k) to v },
                                eqPreset = if (it.eqPreset == old) n else it.eqPreset,
                            )
                        }
                        editing = null
                    }
                }
                Spacer(Modifier.height(16.dp))
                EqGraph(
                    gains = settings.eqGains.takeIf { it.size == Eq.bands.size } ?: List(Eq.bands.size) { 0f },
                    modifier = Modifier.fillMaxWidth().height(200.dp),
                    dim = !settings.eqEnabled,
                    onPreview = { gains -> graph.player.previewEqualizer(gains) },
                ) { gains -> graph.settings.update { it.copy(eqGains = gains, eqPreset = "Custom", eqEnabled = true) } }
                Row(Modifier.fillMaxWidth().padding(top = 8.dp)) {
                    Eq.bands.forEach { hz ->
                        Text(bandLabel(hz), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun EqGraph(gains: List<Float>, modifier: Modifier, dim: Boolean = false, onPreview: (List<Float>) -> Unit, onChange: (List<Float>) -> Unit) {
    // dim via colors, not a layer: an alpha layer + thin lines glitched into white blocks on some GPUs
    val k = if (dim) 0.45f else 1f
    val color = MaterialTheme.colorScheme.primary.let { it.copy(alpha = it.alpha * k) }
    val grid = MaterialTheme.colorScheme.outlineVariant.let { it.copy(alpha = it.alpha * k) }
    // Local values are only read while drawing, so a drag redraws the canvas without recomposing the sheet.
    val local = remember { mutableStateListOf<Float>().apply { addAll(gains) } }
    var dragIndex by remember { mutableIntStateOf(-1) }
    val preview by rememberUpdatedState(onPreview)
    val commit by rememberUpdatedState(onChange)
    LaunchedEffect(gains) {
        if (dragIndex < 0 && local.toList() != gains) { local.clear(); local.addAll(gains) }
    }

    fun columnX(i: Int, width: Float) = width * (i + 0.5f) / local.size
    fun gainFromY(y: Float, height: Float) = ((0.5f - y / height) * 2 * Eq.MAX_DB).coerceIn(-Eq.MAX_DB, Eq.MAX_DB).let { (it * 10).roundToInt() / 10f }

    Canvas(
        modifier.clipToBounds().pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown()
                if (local.isEmpty()) return@awaitEachGesture
                val i = ((down.position.x / size.width) * local.size).toInt().coerceIn(0, local.lastIndex)
                var sent = 0L
                fun set(y: Float) {
                    local[i] = gainFromY(y, size.height.toFloat())
                    val now = app.nocturne.nowMillis()
                    if (now - sent >= 30) { sent = now; preview(local.toList()) } // engine at most every ~30 ms
                }
                dragIndex = i
                down.consume()
                set(down.position.y)
                drag(down.id) { change -> change.consume(); set(change.position.y) }
                dragIndex = -1
                commit(local.toList()) // persist once, on release
            }
        },
    ) {
        if (local.isEmpty()) return@Canvas
        val h = size.height
        val points = local.mapIndexed { i, g -> Offset(columnX(i, size.width), h * (0.5f - g / (2 * Eq.MAX_DB))) }
        for (p in points) drawRect(grid, Offset(p.x - 1f, 0f), Size(2f, h))
        drawRect(grid.copy(alpha = grid.alpha * 0.5f), Offset(0f, h / 2 - 0.75f), Size(size.width, 1.5f))
        val line = Path().apply {
            moveTo(0f, points.first().y)
            lineTo(points.first().x, points.first().y)
            for (i in 1 until points.size) {
                val a = points[i - 1]
                val b = points[i]
                val mx = (a.x + b.x) / 2
                cubicTo(mx, a.y, mx, b.y, b.x, b.y)
            }
            lineTo(size.width, points.last().y)
        }
        val fill = Path().apply {
            addPath(line)
            lineTo(size.width, h)
            lineTo(0f, h)
            close()
        }
        drawPath(fill, Brush.verticalGradient(listOf(color.copy(alpha = 0.35f), color.copy(alpha = 0.02f))))
        drawPath(line, color, style = Stroke(width = 5f, cap = StrokeCap.Round))
        points.forEachIndexed { i, p -> drawCircle(color, if (i == dragIndex) 14f else 11f, p) }
    }
}

@Composable
private fun FxSwitch(title: String, summary: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).clickable { onChange(!checked) }.padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(t(title), style = MaterialTheme.typography.bodyLarge)
            Text(t(summary), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

private fun Modifier.longPress(key: Any, onLongPress: () -> Unit): Modifier = pointerInput(key) {
    awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        val up = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
            waitForUpOrCancellation(PointerEventPass.Initial)
        }
        if (up == null) {
            onLongPress()
            do {
                val e = awaitPointerEvent(PointerEventPass.Initial)
                e.changes.forEach { it.consume() }
            } while (e.changes.any { it.pressed })
        }
    }
}

@Composable
private fun PresetDialog(
    initial: String,
    isNew: Boolean,
    taken: (String) -> Boolean,
    onDismiss: () -> Unit,
    onDelete: () -> Unit,
    onSave: (String) -> Unit,
) {
    var name by remember { mutableStateOf(initial) }
    val n = name.trim()
    val ok = n.isNotEmpty() && !taken(n)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(t(if (isNew) "Save preset" else "Rename preset")) },
        text = {
            OutlinedTextField(name, { name = it.take(32) }, label = { Text(t("Name")) }, singleLine = true, isError = n.isNotEmpty() && !ok,
                modifier = Modifier.fillMaxWidth())
        },
        confirmButton = { TextButton(onClick = { onSave(n) }, enabled = ok) { Text(t("Save")) } },
        dismissButton = {
            Row {
                if (!isNew) TextButton(onClick = onDelete) { Text(t("Delete"), color = MaterialTheme.colorScheme.error) }
                TextButton(onClick = onDismiss) { Text(t("Cancel")) }
            }
        },
    )
}

private fun speedText(f: Float): String { val c = (f * 100).roundToInt(); return "${c / 100}.${(c % 100).toString().padStart(2, '0')}×" }

private enum class Side { SLOWER, ORIGINAL, FASTER }

/** Slower / Original / Faster, then the versions of that side and a fine-tune slider within it. */
@Composable
private fun VersionPicker(speed: Float, reverb: Float, onPick: (speed: Float, reverb: Float?, preset: Boolean?) -> Unit) {
    val cs = MaterialTheme.colorScheme
    val side = when { speed < 0.995f -> Side.SLOWER; speed > 1.005f -> Side.FASTER; else -> Side.ORIGINAL }
    // the preset's echo goes with it, a reverb set by hand stays
    fun go(v: TrackVersion) = onPick(v.speed, if (TrackVersion.SLOWED_REVERB.matches(speed, reverb) || v == TrackVersion.SLOWED_REVERB) v.reverb else null, true)
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth()) {
        val tight = maxWidth < 340.dp
        Row(
            Modifier.fillMaxWidth().clip(androidx.compose.foundation.shape.CircleShape).background(cs.surfaceContainerHigh)
                .border(1.dp, cs.outlineVariant.copy(alpha = 0.5f), androidx.compose.foundation.shape.CircleShape).padding(4.dp)
                .selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            listOf(Side.SLOWER to "Slower", Side.ORIGINAL to TrackVersion.ORIGINAL.label, Side.FASTER to "Faster").forEach { (s, label) ->
                val on = s == side
                val v = when (s) { Side.SLOWER -> TrackVersion.SLOWED; Side.ORIGINAL -> TrackVersion.ORIGINAL; Side.FASTER -> TrackVersion.SPEED_UP }
                Row(
                    Modifier.weight(if (tight) 1f else if (s == Side.ORIGINAL) 0.8f else 1.1f).height(44.dp).clip(androidx.compose.foundation.shape.CircleShape)
                        .background(if (on) cs.primary else androidx.compose.ui.graphics.Color.Transparent)
                        .selectable(selected = on, role = androidx.compose.ui.semantics.Role.Tab) { if (!on) go(v) }
                        .demo("side_" + s.name) { if (!on) go(v) }
                        .padding(horizontal = 2.dp),
                    horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
                ) {
                    val tint = if (on) cs.onPrimary else cs.primary
                    if (s == Side.SLOWER && !tight) Icon(Icons.Rounded.FastRewind, null, Modifier.size(14.dp), tint = tint)
                    Text(
                        label, color = tint, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.labelLarge, fontWeight = if (on) androidx.compose.ui.text.font.FontWeight.Bold else null,
                        modifier = Modifier.padding(horizontal = 3.dp),
                    )
                    if (s == Side.FASTER && !tight) Icon(Icons.Rounded.FastForward, null, Modifier.size(14.dp), tint = tint)
                }
            }
        }
    }
    // the tallest side is laid out invisibly underneath, so the sheet doesn't jump when you switch
    Box(Modifier.fillMaxWidth()) {
        Box(Modifier.alpha(0f).clearAndSetSemantics {}) { SideBody(Side.SLOWER, 0.8f, 0f, false) { _, _, _ -> } }
        SideBody(side, speed, reverb, true, onPick)
    }
}

@Composable
private fun SideBody(side: Side, speed: Float, reverb: Float, live: Boolean, onPick: (Float, Float?, Boolean?) -> Unit) {
    val cs = MaterialTheme.colorScheme
    val options = when (side) { Side.SLOWER -> TrackVersion.slower; Side.FASTER -> TrackVersion.faster; Side.ORIGINAL -> listOf(TrackVersion.ORIGINAL) }
    Column {
        Column(
            Modifier.padding(top = 12.dp).fillMaxWidth().clip(MaterialTheme.shapes.large).background(cs.surfaceContainerHigh)
                .border(1.dp, cs.outlineVariant.copy(alpha = 0.5f), MaterialTheme.shapes.large).selectableGroup(),
        ) {
            options.forEachIndexed { i, v ->
                val on = side == Side.ORIGINAL || v.matches(speed, reverb)
                if (i > 0) androidx.compose.material3.HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.5f))
                Row(
                    Modifier.fillMaxWidth().background(if (on) cs.primary.copy(alpha = 0.08f) else androidx.compose.ui.graphics.Color.Transparent)
                        .selectable(selected = on, enabled = live, role = androidx.compose.ui.semantics.Role.RadioButton) { onPick(v.speed, v.reverb, true) }
                        .then(if (live) Modifier.demo("ver_" + v.name) { onPick(v.speed, v.reverb, true) } else Modifier)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    androidx.compose.material3.RadioButton(selected = on, onClick = null)
                    Column(Modifier.weight(1f).padding(start = 14.dp)) {
                        Text(v.label, style = MaterialTheme.typography.bodyLarge, fontWeight = androidx.compose.ui.text.font.FontWeight.Medium)
                        Text(t(v.hint), style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                    }
                    Text(speedText(v.speed), style = MaterialTheme.typography.labelLarge, color = if (on) cs.primary else cs.onSurfaceVariant)
                }
            }
        }
        // fine-tune stays on its side of 1x, so the toggle above never lies
        val range = when (side) { Side.SLOWER -> 0.5f..0.95f; Side.FASTER -> 1.05f..2f; Side.ORIGINAL -> 0.5f..2f }
        var fine by remember(speed) { mutableFloatStateOf(speed.coerceIn(range)) }
        val loose = reverb > 0.01f && options.none { it.matches(speed, reverb) }
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 14.dp, start = 4.dp, end = 4.dp)) {
            Text(if (side == Side.ORIGINAL) t("Speed") else t("Fine-tune"), style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
            if (loose) Text(
                " · " + t("Reverb") + " ${(reverb * 100).roundToInt()}%", style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant,
                modifier = Modifier.clip(MaterialTheme.shapes.small).clickable(enabled = live) { onPick(speed, 0f, null) },
            )
            Spacer(Modifier.weight(1f))
            Text(speedText(fine), style = MaterialTheme.typography.labelLarge, color = cs.primary)
        }
        Slider(
            value = fine,
            onValueChange = { fine = ((it * 20).roundToInt() / 20f).coerceIn(range) },
            onValueChangeFinished = { onPick(fine, null, false) },
            valueRange = range,
            enabled = live,
            steps = (((range.endInclusive - range.start) * 20).roundToInt() - 1).coerceAtLeast(0),
        )
    }
}
