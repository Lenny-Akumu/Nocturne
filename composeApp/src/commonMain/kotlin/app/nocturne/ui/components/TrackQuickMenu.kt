package app.nocturne.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.nocturne.data.DesignStyle
import app.nocturne.i18n.t
import app.nocturne.model.Track
import app.nocturne.ui.kit.GroupedColumn
import app.nocturne.ui.kit.Icon
import app.nocturne.ui.kit.LocalDesignStyle
import app.nocturne.ui.kit.OptionRow
import app.nocturne.ui.player.StyledMenuHeader
import app.nocturne.ui.player.StyledMenuLike
import app.nocturne.ui.player.StyledMenuRow
import app.nocturne.ui.player.StyledQuickTile
import app.nocturne.ui.player.hasOwnPlayer
import app.nocturne.ui.style.glass.GlassMenuGap
import app.nocturne.ui.style.glass.GlassMenuRow
import app.nocturne.ui.style.pixel.pxCircle
import app.nocturne.ui.style.pixel.pxRound
import app.nocturne.ui.theme.LocalDarkTheme

/** One track menu entry. [raw] labels (already translated, like "Go to <artist>") are shown as given, the rest go through t(). */
internal class MenuAction(val icon: ImageVector, val label: String, val destructive: Boolean = false, val raw: Boolean = false, val onClick: () -> Unit) {
    val text: String get() = if (raw) label else t(label)
}

/** Quick actions menu: track header with a like button, big buttons for the main actions, the rest as a list. */
@Composable
internal fun QuickTrackMenu(track: Track, liked: Boolean, onLike: () -> Unit, quick: List<MenuAction>, rows: List<MenuAction>, notInterested: MenuAction) {
    val style = LocalDesignStyle.current
    val likeLabel = t(if (liked) "Remove from liked" else "Like")
    when {
        style == DesignStyle.GLASS -> Column {
            Row(Modifier.padding(start = 14.dp, end = 10.dp, top = 8.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Artwork(track.artworkUrl, Modifier.size(44.dp), RoundedCornerShape(8.dp))
                Spacer(Modifier.width(12.dp))
                Titles(track, Modifier.weight(1f))
                Spacer(Modifier.width(8.dp))
                LikeButton(liked, likeLabel, 36.dp, onLike)
            }
            QuickRow(quick, Modifier.padding(horizontal = 10.dp))
            Spacer(Modifier.height(10.dp))
            GlassMenuGap()
            rows.forEach { GlassMenuRow(it.icon, it.text, it.destructive, onClick = it.onClick) }
            GlassMenuGap()
            GlassMenuRow(notInterested.icon, notInterested.text, onClick = notInterested.onClick)
        }
        style.hasOwnPlayer() -> Column {
            StyledMenuHeader(style, track) { StyledMenuLike(style, liked, likeLabel, onLike) }
            val labels = quick.map { if (style == DesignStyle.LINUX) it.text else it.text.lowercase() }
            BoxWithConstraints(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                // tile padding 4 dp a side plus the 1 dp border
                val fit = fitTiles(labels, MaterialTheme.typography.labelMedium, maxWidth, 10.dp)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    quick.chunked(fit.columns).forEach { row ->
                        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            row.forEach { StyledQuickTile(style, it.icon, it.text, fit.style, Modifier.weight(1f).fillMaxHeight(), it.onClick) }
                        }
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
            rows.forEach { StyledMenuRow(style, it.icon, it.text, it.destructive, it.onClick) }
            StyledMenuRow(style, notInterested.icon, notInterested.text, false, notInterested.onClick)
        }
        else -> Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Artwork(track.artworkUrl, Modifier.size(56.dp), pxRound(12.dp))
                Spacer(Modifier.width(14.dp))
                Titles(track, Modifier.weight(1f))
                Spacer(Modifier.width(8.dp))
                LikeButton(liked, likeLabel, 44.dp, onLike)
            }
            QuickRow(quick)
            GroupedColumn(side = 0.dp) {
                rows.forEach { a -> SheetRow(a) }
            }
            NotInterestedButton(notInterested, Modifier.align(Alignment.CenterHorizontally))
        }
    }
}

// Tile look per design for the sheet and Glass menus.
private class TileLook(val bg: Color, val border: Color?, val shape: Shape, val icon: Color)

@Composable
private fun tileLook(): TileLook {
    val cs = MaterialTheme.colorScheme
    return when (LocalDesignStyle.current) {
        DesignStyle.GLASS -> TileLook(cs.onSurface.copy(alpha = 0.08f), null, RoundedCornerShape(14.dp), cs.onSurface)
        DesignStyle.WINDOWS -> TileLook(if (LocalDarkTheme.current) Color.White.copy(alpha = 0.05f) else Color.White.copy(alpha = 0.7f), cs.outlineVariant, RoundedCornerShape(8.dp), cs.primary)
        else -> TileLook(cs.surfaceContainerHigh, null, pxRound(18.dp), cs.primary)
    }
}

@Composable
private fun Titles(track: Track, modifier: Modifier) {
    Column(modifier) {
        Text(track.title, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), maxLines = 1, overflow = TextOverflow.Ellipsis)
        Row(Modifier.padding(top = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            SourceBadge(track.source, size = 14.dp)
            Spacer(Modifier.width(6.dp))
            Text(track.artistNames, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun LikeButton(liked: Boolean, label: String, size: Dp, onClick: () -> Unit) {
    val k = tileLook()
    val shape = if (LocalDesignStyle.current == DesignStyle.WINDOWS) k.shape else pxCircle
    Box(
        Modifier.size(size).clip(shape).background(k.bg).then(if (k.border != null) Modifier.border(1.dp, k.border, shape) else Modifier)
            .clickable(onClickLabel = label, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(if (liked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, label, Modifier.size(size * 0.5f), tint = if (liked) MaterialTheme.colorScheme.primary else k.icon)
    }
}

@Composable
private fun QuickRow(quick: List<MenuAction>, modifier: Modifier = Modifier) {
    val glass = LocalDesignStyle.current == DesignStyle.GLASS
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val base = if (glass) MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.sp) else MaterialTheme.typography.labelMedium
        val pad = if (glass) 4.dp else 8.dp
        val fit = fitTiles(quick.map { it.text }, base, maxWidth, pad + 2.dp)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            quick.chunked(fit.columns).forEach { row ->
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { QuickTile(it, fit.style, Modifier.weight(1f).fillMaxHeight()) }
                }
            }
        }
    }
}

/** How the quick tiles go: [columns] per row, captions in [style]. */
internal class TileFit(val columns: Int, val style: TextStyle)

/**
 * One text size for all tile captions: the largest (down to 9 sp) at which every label fits
 * two lines without breaking inside a word ("Грати наступним" on a 320 dp phone).
 * When one row is too tight even then, the tiles go two per row.
 * [inset] is a tile's own horizontal padding and border.
 */
@Composable
internal fun fitTiles(labels: List<String>, base: TextStyle, rowWidth: Dp, inset: Dp): TileFit {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    return remember(labels, base, rowWidth, inset, density) {
        fun at(size: Float) = base.copy(
            fontSize = size.sp,
            lineHeight = if (base.lineHeight.isSp && base.fontSize.isSp) (base.lineHeight.value * size / base.fontSize.value).sp else base.lineHeight,
        )
        val top = base.fontSize.takeIf { it.isSp }?.value ?: 12f
        val tries = listOf(labels.size, 2).distinct().filter { it > 0 }
        for (cols in tries) {
            val px = with(density) { ((rowWidth - 8.dp * (cols - 1)) / cols - inset).roundToPx() }.coerceAtLeast(1)
            var size = top
            while (size >= 9f) {
                if (labels.all { fits(measurer, it, at(size), px) }) return@remember TileFit(cols, at(size))
                size -= 0.5f
            }
        }
        TileFit(tries.last(), at(9f))
    }
}

private fun fits(m: TextMeasurer, text: String, style: TextStyle, width: Int): Boolean {
    if (text.split(' ').any { it.isNotEmpty() && m.measure(it, style, softWrap = false, maxLines = 1).size.width > width }) return false
    return !m.measure(text, style, maxLines = 2, constraints = Constraints(maxWidth = width)).hasVisualOverflow
}

@Composable
private fun QuickTile(a: MenuAction, text: TextStyle, modifier: Modifier) {
    val k = tileLook()
    val glass = LocalDesignStyle.current == DesignStyle.GLASS
    Column(
        modifier.clip(k.shape).background(k.bg).then(if (k.border != null) Modifier.border(1.dp, k.border, k.shape) else Modifier)
            .clickable(onClick = a.onClick).padding(start = if (glass) 2.dp else 4.dp, end = if (glass) 2.dp else 4.dp, top = if (glass) 10.dp else 14.dp, bottom = if (glass) 8.dp else 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(if (glass) 6.dp else 8.dp),
    ) {
        Icon(a.icon, null, Modifier.size(if (glass) 22.dp else 24.dp), tint = k.icon)
        Text(a.text, style = text, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun SheetRow(a: MenuAction) {
    val cs = MaterialTheme.colorScheme
    OptionRow(Modifier.heightIn(min = 50.dp).clickable(onClick = a.onClick), inset = 52.dp, padding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)) {
        Icon(a.icon, null, Modifier.size(20.dp), tint = if (a.destructive) cs.error else cs.onSurfaceVariant)
        Spacer(Modifier.width(16.dp))
        Text(a.text, style = MaterialTheme.typography.bodyLarge, color = if (a.destructive) cs.error else cs.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun NotInterestedButton(a: MenuAction, modifier: Modifier) {
    val cs = MaterialTheme.colorScheme
    Row(
        modifier.heightIn(min = 44.dp).clip(pxRound(22.dp)).clickable(onClick = a.onClick).padding(horizontal = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(a.icon, null, Modifier.size(18.dp), tint = cs.onSurfaceVariant)
        Spacer(Modifier.width(8.dp))
        Text(a.text, style = MaterialTheme.typography.labelLarge, color = cs.onSurfaceVariant)
    }
}
