package app.nocturne.ui

import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.nocturne.AppGraph
import app.nocturne.ui.components.displayTitle
import app.nocturne.data.DesignStyle
import app.nocturne.data.RecentList
import app.nocturne.data.RecentLists
import app.nocturne.i18n.t
import app.nocturne.model.CollectionType
import app.nocturne.ui.components.Artwork
import app.nocturne.ui.kit.Icon
import app.nocturne.ui.style.glass.glassPane
import app.nocturne.ui.theme.LocalDarkTheme

/** Narrow ⇄ wide with the width easing over and the contents cross-fading; instant in lite mode. */
@Composable
fun SideSwitch(wide: Boolean, content: @Composable (Boolean) -> Unit) {
    if (lightEffects()) return content(wide)
    androidx.compose.animation.AnimatedContent(
        targetState = wide,
        transitionSpec = {
            val ease = androidx.compose.animation.core.CubicBezierEasing(0.2f, 0f, 0f, 1f)
            (androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(220, delayMillis = 110)) +
                androidx.compose.animation.slideInHorizontally(androidx.compose.animation.core.tween(340, easing = ease)) { -it / 12 }) togetherWith
                androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(100)) using
                androidx.compose.animation.SizeTransform(clip = false) { _, _ -> androidx.compose.animation.core.tween(340, easing = ease) }
        },
        contentAlignment = Alignment.TopStart,
        label = "side",
    ) { content(it) }
}

object SideMenu {
    /** False while the window is too narrow for the wide menu: the expand button would do nothing. */
    var canWide by androidx.compose.runtime.mutableStateOf(true)

    fun toggle() = AppGraph.instance.settings.update { it.copy(sideMenuWide = !it.sideMenuWide) }

    /** Room the menu takes on the left, so the mini player and island start after it. */
    fun width(style: DesignStyle, wide: Boolean): Dp = when (style) {
        DesignStyle.WINDOWS -> if (wide) 324.dp else 106.dp
        DesignStyle.GLASS -> if (wide) 276.dp else 100.dp
        DesignStyle.PIXEL -> if (wide) 236.dp else 84.dp
        else -> if (wide) 272.dp else 104.dp
    }
}

/** Last played playlists from every service; topped up with the user's own ones until there's enough. */
@Composable
internal fun recentPlaylists(): List<RecentList> {
    val recent by RecentLists.state.collectAsState()
    val library by AppGraph.instance.library.state.collectAsState()
    return remember(recent, library.playlists) {
        val fresh = recent.mapNotNull { r ->
            if (r.ref.type != CollectionType.LOCAL || r.ref.id == app.nocturne.ui.screens.LikedRef.id) r
            else library.playlists.firstOrNull { it.id == r.ref.id }?.let { RecentList(it.ref, it.tracks.size) }
        }
        val own = library.playlists.sortedByDescending { it.version }.map { RecentList(it.ref, it.tracks.size) }
        (fresh + own).distinctBy { it.ref.key }
    }
}

/** As many rows as fit the space left (at most [max]), so the menu never scrolls or clips. */
@Composable
internal fun ColumnScope.FitRows(rowHeight: Dp, max: Int = 4, header: (@Composable () -> Unit)? = null, row: @Composable (RecentList) -> Unit) {
    val items = recentPlaylists()
    BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
        val head = if (header != null) 48.dp else 0.dp
        val n = ((maxHeight - head) / rowHeight).toInt().coerceIn(0, max).coerceAtMost(items.size)
        if (n > 0) Column {
            header?.invoke()
            items.take(n).forEach { row(it) }
        }
    }
}

internal fun openList(r: RecentList) = AppGraph.instance.navigator.push(Screen.Collection(r.ref))

/** The "sidebar" glyph: a frame with the panel line inside; filled panel while open. */
@Composable
internal fun SidebarGlyph(open: Boolean, color: Color, modifier: Modifier = Modifier.size(20.dp), square: Boolean = false) {
    Canvas(modifier) {
        val s = 1.6.dp.toPx()
        val r = if (square) 0f else 4.dp.toPx()
        val inset = s / 2
        drawRoundRect(color, Offset(inset, inset + size.height * 0.1f), Size(size.width - s, size.height * 0.8f - s), CornerRadius(r), style = Stroke(s))
        val x = size.width * 0.38f
        if (open) drawRoundRect(color.copy(alpha = 0.35f), Offset(inset + s, inset + size.height * 0.1f + s), Size(x - inset - s, size.height * 0.8f - s * 3), CornerRadius(if (square) 0f else r / 2))
        drawLine(color, Offset(x, size.height * 0.1f + s), Offset(x, size.height * 0.9f - s), s)
    }
}

@Composable
private fun hoverFill(src: MutableInteractionSource, color: Color): Color {
    val hovered by src.collectIsHoveredAsState()
    return if (hovered) color else Color.Transparent
}

@Composable
private fun ToggleButton(wide: Boolean, size: Dp, shape: Shape, tint: Color, square: Boolean = false, modifier: Modifier = Modifier) {
    if (!wide && !SideMenu.canWide) return
    val src = remember { MutableInteractionSource() }
    Box(
        modifier.size(size).clip(shape).background(hoverFill(src, tint.copy(alpha = 0.1f)))
            .hoverable(src).clickable(interactionSource = src, indication = null) { SideMenu.toggle() },
        contentAlignment = Alignment.Center,
    ) { SidebarGlyph(wide, tint, Modifier.size(20.dp), square) }
}

// ---------- Material You: floating tonal capsule ⇄ drawer ----------

@Composable
internal fun MaterialSide(nav: Navigator, wide: Boolean, top: Dp, transparent: Boolean) {
    val cs = MaterialTheme.colorScheme
    if (!wide) {
        Column(
            Modifier.padding(start = 12.dp, end = 12.dp, top = top + 12.dp, bottom = 12.dp).width(80.dp).fillMaxHeight()
                .clip(RoundedCornerShape(40.dp)).background(if (transparent) cs.surfaceContainer.copy(alpha = 0.6f) else cs.surfaceContainer)
                .padding(vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            NocturneLogo(Modifier.padding(bottom = 14.dp).size(44.dp).clip(RoundedCornerShape(50)).clickable { LogoTaps.tap() })
            sideTabs.forEach { CapsuleItem(it, nav) }
            Spacer(Modifier.weight(1f))
            CapsuleItem(settingsTab, nav)
            ToggleButton(false, 48.dp, RoundedCornerShape(16.dp), cs.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
        }
        return
    }
    Column(
        Modifier.width(272.dp).fillMaxHeight().background(if (transparent) Color.Transparent else cs.surfaceContainer)
            .padding(start = 12.dp, end = 12.dp, top = top + 14.dp, bottom = 14.dp),
    ) {
        Row(Modifier.padding(start = 10.dp, bottom = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            NocturneLogo(Modifier.size(40.dp).clip(RoundedCornerShape(50)).clickable { LogoTaps.tap() })
            Spacer(Modifier.width(12.dp))
            Text("Nocturne", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
        }
        sideTabs.forEach { DrawerItem(it, nav) }
        HorizontalDivider(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), color = cs.outlineVariant)
        FitRows(60.dp, header = {
            Text(t("Playlists"), style = MaterialTheme.typography.titleSmall, color = cs.onSurfaceVariant, modifier = Modifier.padding(start = 16.dp, top = 6.dp, bottom = 10.dp))
        }) { r ->
            val src = remember { MutableInteractionSource() }
            Row(
                Modifier.fillMaxWidth().height(60.dp).clip(RoundedCornerShape(16.dp)).background(hoverFill(src, cs.onSurface.copy(alpha = 0.06f)))
                    .hoverable(src).clickable(interactionSource = src, indication = null) { openList(r) }.padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Artwork(r.ref.artworkUrl, Modifier.size(44.dp), RoundedCornerShape(12.dp))
                Spacer(Modifier.width(14.dp))
                Text(r.ref.displayTitle(), style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        DrawerItem(settingsTab, nav)
        ToggleButton(true, 48.dp, RoundedCornerShape(16.dp), cs.onSurfaceVariant, modifier = Modifier.padding(start = 4.dp, top = 2.dp))
    }
}

@Composable
private fun CapsuleItem(tab: Tab, nav: Navigator) {
    val cs = MaterialTheme.colorScheme
    val on = nav.currentTab == tab.screen
    val src = remember { MutableInteractionSource() }
    val k by animateFloatAsState(if (on) 1f else 0f, tween(220), label = "cap")
    Box(
        Modifier.padding(vertical = 4.dp).size(56.dp).clip(RoundedCornerShape((28 - 10 * k).dp))
            .background(if (on) cs.primaryContainer else hoverFill(src, cs.onSurface.copy(alpha = 0.08f)))
            .hoverable(src).clickable(interactionSource = src, indication = null) { nav.selectTab(tab.screen) },
        contentAlignment = Alignment.Center,
    ) { Icon(if (on) tab.selectedIcon else tab.icon, t(tab.label), Modifier.size(24.dp), tint = if (on) cs.onPrimaryContainer else cs.onSurfaceVariant) }
}

@Composable
private fun DrawerItem(tab: Tab, nav: Navigator) {
    val cs = MaterialTheme.colorScheme
    val on = nav.currentTab == tab.screen
    val src = remember { MutableInteractionSource() }
    Row(
        Modifier.fillMaxWidth().height(54.dp).clip(RoundedCornerShape(50))
            .background(if (on) cs.secondaryContainer else hoverFill(src, cs.onSurface.copy(alpha = 0.06f)))
            .hoverable(src).clickable(interactionSource = src, indication = null) { nav.selectTab(tab.screen) }
            .padding(horizontal = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(if (on) tab.selectedIcon else tab.icon, null, Modifier.size(24.dp), tint = if (on) cs.onSecondaryContainer else cs.onSurfaceVariant)
        Spacer(Modifier.width(14.dp))
        Text(t(tab.label), style = MaterialTheme.typography.titleMedium, fontWeight = if (on) FontWeight.Bold else FontWeight.Normal, color = if (on) cs.onSecondaryContainer else cs.onSurface)
    }
}

// ---------- Liquid Glass: floating capsule ⇄ glass sidebar ----------

@Composable
internal fun GlassSide(nav: Navigator, wide: Boolean, top: Dp) {
    val cs = MaterialTheme.colorScheme
    val ink = cs.onSurface
    if (!wide) {
        Column(
            Modifier.padding(start = 14.dp, end = 14.dp, top = top + 14.dp, bottom = 14.dp).width(72.dp).fillMaxHeight()
                .glassPane(RoundedCornerShape(36.dp)).padding(vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            NocturneLogo(Modifier.padding(bottom = 12.dp).size(44.dp).clip(RoundedCornerShape(50)).clickable { LogoTaps.tap() })
            sideTabs.forEach { GlassDot(it, nav) }
            Spacer(Modifier.weight(1f))
            GlassDot(settingsTab, nav)
            ToggleButton(false, 52.dp, RoundedCornerShape(50), ink.copy(alpha = 0.8f), modifier = Modifier.padding(top = 2.dp))
        }
        return
    }
    Column(
        Modifier.padding(start = 14.dp, end = 12.dp, top = top + 14.dp, bottom = 14.dp).width(250.dp).fillMaxHeight()
            .glassPane(RoundedCornerShape(28.dp)).padding(10.dp),
    ) {
        sideTabs.forEach { GlassRow(it, nav) }
        FitRows(48.dp, header = {
            Text(t("Playlists"), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = cs.onSurfaceVariant, modifier = Modifier.padding(start = 14.dp, top = 14.dp, bottom = 8.dp))
        }) { r ->
            val src = remember { MutableInteractionSource() }
            Row(
                Modifier.fillMaxWidth().height(48.dp).clip(RoundedCornerShape(12.dp)).background(hoverFill(src, ink.copy(alpha = 0.07f)))
                    .hoverable(src).clickable(interactionSource = src, indication = null) { openList(r) }.padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Artwork(r.ref.artworkUrl, Modifier.size(32.dp), RoundedCornerShape(8.dp))
                Spacer(Modifier.width(12.dp))
                Text(r.ref.displayTitle(), style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        GlassRow(settingsTab, nav)
        ToggleButton(true, 44.dp, RoundedCornerShape(12.dp), ink.copy(alpha = 0.8f), modifier = Modifier.padding(start = 2.dp, top = 2.dp))
    }
}

@Composable
private fun GlassDot(tab: Tab, nav: Navigator) {
    val ink = MaterialTheme.colorScheme.onSurface
    val on = nav.currentTab == tab.screen
    val src = remember { MutableInteractionSource() }
    Box(
        Modifier.padding(vertical = 4.dp).size(52.dp).clip(RoundedCornerShape(50))
            .background(if (on) ink.copy(alpha = 0.14f) else hoverFill(src, ink.copy(alpha = 0.07f)))
            .then(if (on) Modifier.border(1.dp, ink.copy(alpha = 0.16f), RoundedCornerShape(50)) else Modifier)
            .hoverable(src).clickable(interactionSource = src, indication = null) { nav.selectTab(tab.screen) },
        contentAlignment = Alignment.Center,
    ) { Icon(if (on) tab.selectedIcon else tab.icon, t(tab.label), Modifier.size(22.dp), tint = if (on) ink else ink.copy(alpha = 0.75f)) }
}

@Composable
private fun GlassRow(tab: Tab, nav: Navigator) {
    val cs = MaterialTheme.colorScheme
    val on = nav.currentTab == tab.screen
    val src = remember { MutableInteractionSource() }
    Row(
        Modifier.fillMaxWidth().height(46.dp).clip(RoundedCornerShape(12.dp))
            .background(if (on) cs.onSurface.copy(alpha = 0.12f) else hoverFill(src, cs.onSurface.copy(alpha = 0.06f)))
            .hoverable(src).clickable(interactionSource = src, indication = null) { nav.selectTab(tab.screen) }
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(if (on) tab.selectedIcon else tab.icon, null, Modifier.size(21.dp), tint = cs.primary)
        Spacer(Modifier.width(14.dp))
        Text(t(tab.label), style = MaterialTheme.typography.bodyLarge, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal)
    }
}

// ---------- Pixel: inventory slots ⇄ cursor menu ----------

@Composable
internal fun PixelSide(nav: Navigator, wide: Boolean, top: Dp, transparent: Boolean) {
    val cs = MaterialTheme.colorScheme
    val panel = Modifier.fillMaxHeight().background(if (transparent) cs.surfaceContainer.copy(alpha = 0.75f) else cs.surfaceContainer)
        .drawBehind { drawRect(cs.outline, Offset(size.width - 2.dp.toPx(), 0f), Size(2.dp.toPx(), size.height)) }
    if (!wide) {
        Column(panel.width(84.dp).padding(top = top + 14.dp, bottom = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            NocturneLogo(Modifier.padding(bottom = 14.dp).size(40.dp).clickable { LogoTaps.tap() })
            sideTabs.forEachIndexed { i, tab -> Slot(tab, nav, "${i + 1}") }
            Spacer(Modifier.weight(1f))
            Slot(settingsTab, nav, "")
            ToggleButton(false, 44.dp, RectangleShape, cs.onSurfaceVariant, square = true, modifier = Modifier.padding(top = 4.dp))
        }
        return
    }
    Column(panel.width(236.dp).padding(start = 12.dp, end = 14.dp, top = top + 16.dp, bottom = 12.dp)) {
        Text("NOCTURNE", style = MaterialTheme.typography.titleMedium, color = cs.primary, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 8.dp, bottom = 16.dp).clickable { LogoTaps.tap() })
        sideTabs.forEach { CursorItem(it, nav) }
        FitRows(48.dp, header = {
            Text(t("Playlists").uppercase(), style = MaterialTheme.typography.labelMedium, color = cs.primary, modifier = Modifier.padding(start = 8.dp, top = 16.dp, bottom = 8.dp))
        }) { r ->
            val src = remember { MutableInteractionSource() }
            Row(
                Modifier.fillMaxWidth().height(48.dp).background(hoverFill(src, cs.onSurface.copy(alpha = 0.08f)))
                    .hoverable(src).clickable(interactionSource = src, indication = null) { openList(r) }.padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Artwork(r.ref.artworkUrl, Modifier.size(32.dp), RectangleShape)
                Spacer(Modifier.width(10.dp))
                Text(r.ref.displayTitle(), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        CursorItem(settingsTab, nav)
        ToggleButton(true, 40.dp, RectangleShape, cs.onSurfaceVariant, square = true, modifier = Modifier.padding(start = 4.dp, top = 4.dp))
    }
}

@Composable
private fun CursorItem(tab: Tab, nav: Navigator) {
    val cs = MaterialTheme.colorScheme
    val on = nav.currentTab == tab.screen
    val src = remember { MutableInteractionSource() }
    val hovered by src.collectIsHoveredAsState()
    val shadow = Color.Black.copy(alpha = 0.45f)
    Row(
        Modifier.padding(vertical = 3.dp, horizontal = 0.dp).fillMaxWidth().height(42.dp)
            .drawBehind { if (on) drawRect(shadow, Offset(4.dp.toPx(), 4.dp.toPx()), size) }
            .background(if (on) cs.primary else Color.Transparent)
            .hoverable(src).clickable(interactionSource = src, indication = null) { nav.selectTab(tab.screen) }
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(if (on || hovered) "▶" else " ", fontSize = 10.sp, color = if (on) cs.onPrimary else cs.primary, modifier = Modifier.width(16.dp))
        Icon(if (on) tab.selectedIcon else tab.icon, null, Modifier.size(18.dp), tint = if (on) cs.onPrimary else cs.onSurfaceVariant)
        Spacer(Modifier.width(10.dp))
        Text(t(tab.label), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, color = if (on) cs.onPrimary else cs.onSurface, maxLines = 1)
    }
}

@Composable
private fun Slot(tab: Tab, nav: Navigator, n: String) {
    val cs = MaterialTheme.colorScheme
    val on = nav.currentTab == tab.screen
    val src = remember { MutableInteractionSource() }
    Box(Modifier.padding(vertical = 4.dp), contentAlignment = Alignment.CenterStart) {
        Box(
            Modifier.size(52.dp).background(if (on) cs.primary.copy(alpha = 0.18f) else hoverFill(src, cs.onSurface.copy(alpha = 0.08f)))
                .border(2.dp, if (on) cs.primary else cs.outline, RectangleShape)
                .hoverable(src).clickable(interactionSource = src, indication = null) { nav.selectTab(tab.screen) },
            contentAlignment = Alignment.Center,
        ) {
            Icon(if (on) tab.selectedIcon else tab.icon, t(tab.label), Modifier.size(22.dp), tint = if (on) cs.primary else cs.onSurface)
            if (n.isNotEmpty()) Text(n, fontSize = 8.sp, color = cs.onSurfaceVariant, modifier = Modifier.align(Alignment.BottomEnd).padding(end = 4.dp, bottom = 1.dp))
        }
        if (on) Canvas(Modifier.offset(x = (-12).dp).size(8.dp, 12.dp)) {
            drawPath(Path().apply { moveTo(0f, 0f); lineTo(size.width, size.height / 2); lineTo(0f, size.height); close() }, cs.primary)
        }
    }
}

// ---------- Windows: Fluent dock ⇄ Mica panel with covers ----------

@Composable
internal fun WindowsSide(nav: Navigator, wide: Boolean, top: Dp, fill: Color, rim: Color, shape: Shape, dockItem: @Composable (Tab) -> Unit) {
    val cs = MaterialTheme.colorScheme
    val dark = LocalDarkTheme.current
    val base = if (dark) Color.White else Color.Black
    if (!wide) {
        Column(
            Modifier.padding(start = 12.dp, top = top, bottom = 12.dp).width(82.dp).fillMaxHeight()
                .clip(shape).background(fill).border(1.dp, rim, shape).padding(vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            NocturneLogo(Modifier.padding(bottom = 14.dp).size(42.dp).clip(RoundedCornerShape(12.dp)).clickable { LogoTaps.tap() })
            sideTabs.forEach { dockItem(it) }
            HorizontalDivider(Modifier.width(40.dp).padding(vertical = 10.dp), color = base.copy(alpha = 0.1f))
            // the narrow dock still reaches recent playlists: their covers, one tap away
            val covers = recentPlaylists()
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                val n = (maxHeight / 54.dp).toInt().coerceIn(0, 3).coerceAtMost(covers.size)
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    covers.take(n).forEach { r ->
                        val src = remember { MutableInteractionSource() }
                        val hovered by src.collectIsHoveredAsState()
                        Artwork(
                            r.ref.artworkUrl,
                            Modifier.padding(vertical = 5.dp).size(44.dp).then(if (hovered) Modifier.border(2.dp, cs.primary, RoundedCornerShape(10.dp)) else Modifier)
                                .hoverable(src).clickable(interactionSource = src, indication = null) { openList(r) },
                            RoundedCornerShape(10.dp),
                        )
                    }
                }
            }
            dockItem(settingsTab)
            ToggleButton(false, 40.dp, RoundedCornerShape(10.dp), cs.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
        }
        return
    }
    val tabs = sideTabs
    val big = tabs.take(3)
    val rest = tabs.drop(3)
    Column(
        Modifier.padding(start = 12.dp, top = top, bottom = 12.dp).width(300.dp).fillMaxHeight()
            .clip(shape).background(fill).border(1.dp, rim, shape).padding(12.dp),
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            big.forEach { tab -> BigTile(tab, nav, base, Modifier.weight(1f)) }
        }
        FitRows(68.dp, header = {
            Text(t("Recent"), style = MaterialTheme.typography.labelLarge, color = cs.onSurfaceVariant, modifier = Modifier.padding(start = 10.dp, top = 16.dp, bottom = 8.dp))
        }) { r ->
            val src = remember { MutableInteractionSource() }
            Row(
                Modifier.fillMaxWidth().height(68.dp).clip(RoundedCornerShape(8.dp)).background(hoverFill(src, base.copy(alpha = 0.06f)))
                    .hoverable(src).clickable(interactionSource = src, indication = null) { openList(r) }.padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Artwork(r.ref.artworkUrl, Modifier.size(50.dp), RoundedCornerShape(6.dp))
                Spacer(Modifier.width(12.dp))
                Column {
                    Text(r.ref.displayTitle(), style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    val sub = if (r.count > 0) t("Playlist · %s songs", r.count) else r.ref.source.label
                    Text(sub, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, maxLines = 1)
                }
            }
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            rest.forEach { tab -> SmallTab(tab, nav, base) }
            Spacer(Modifier.weight(1f))
            SmallTab(settingsTab, nav, base, label = rest.isEmpty())
        }
        ToggleButton(true, 40.dp, RoundedCornerShape(8.dp), cs.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
    }
}

@Composable
private fun BigTile(tab: Tab, nav: Navigator, base: Color, modifier: Modifier) {
    val cs = MaterialTheme.colorScheme
    val on = nav.currentTab == tab.screen
    val src = remember { MutableInteractionSource() }
    val hovered by src.collectIsHoveredAsState()
    val glow = cs.primary
    Column(
        modifier.height(70.dp)
            .drawBehind { if (on) drawRoundRect(glow.copy(alpha = 0.2f), cornerRadius = CornerRadius(10.dp.toPx())) }
            .clip(RoundedCornerShape(10.dp))
            .background(Brush.verticalGradient(listOf(base.copy(alpha = if (on) 0.13f else if (hovered) 0.08f else 0.05f), base.copy(alpha = if (on) 0.06f else 0.03f))))
            .hoverable(src).clickable(interactionSource = src, indication = null) { nav.selectTab(tab.screen) },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(if (on) tab.selectedIcon else tab.icon, null, Modifier.size(22.dp), tint = if (on) cs.primary else cs.onSurfaceVariant)
        Spacer(Modifier.height(4.dp))
        Text(t(tab.label), style = MaterialTheme.typography.labelMedium, color = if (on) cs.onSurface else cs.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun SmallTab(tab: Tab, nav: Navigator, base: Color, label: Boolean = true) {
    val cs = MaterialTheme.colorScheme
    val on = nav.currentTab == tab.screen
    val src = remember { MutableInteractionSource() }
    Row(
        Modifier.height(40.dp).clip(RoundedCornerShape(8.dp))
            .background(if (on) base.copy(alpha = 0.1f) else hoverFill(src, base.copy(alpha = 0.06f)))
            .hoverable(src).clickable(interactionSource = src, indication = null) { nav.selectTab(tab.screen) }
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(if (on) tab.selectedIcon else tab.icon, t(tab.label), Modifier.size(18.dp), tint = if (on) cs.primary else cs.onSurfaceVariant)
        if (label) {
            Spacer(Modifier.width(8.dp))
            Text(t(tab.label), style = MaterialTheme.typography.bodyMedium, color = if (on) cs.onSurface else cs.onSurfaceVariant, maxLines = 1)
        }
    }
}
