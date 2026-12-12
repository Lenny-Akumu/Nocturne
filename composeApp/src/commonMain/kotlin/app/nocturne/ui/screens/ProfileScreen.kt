package app.nocturne.ui.screens

import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.IntrinsicSize
import app.nocturne.ui.style.pixel.pxRound
import app.nocturne.ui.style.pixel.pxCircle

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.draw.rotate
import app.nocturne.ui.kit.TextButton
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.nocturne.AppGraph
import app.nocturne.data.Achievement
import app.nocturne.data.Achievements
import app.nocturne.i18n.t
import app.nocturne.ui.Screen
import app.nocturne.ui.components.ProfileAvatar
import app.nocturne.ui.kit.FilledTonalButton
import app.nocturne.ui.kit.Icon

/** Opened from the profile picture: who you are, what you've unlocked, how you listen. */
@Composable
fun ProfileScreen(padding: PaddingValues) {
    val graph = AppGraph.instance
    val settings by graph.settings.state.collectAsState()
    val library by graph.library.state.collectAsState()
    val nav = graph.navigator
    val name = settings.nickname.trim().ifBlank { settings.deviceName.ifBlank { app.nocturne.deviceName() } }
    val got = settings.achievements
    val all = Achievements.all
    val minutes = library.plays.sumOf { it.d } / 60_000
    var achievementsOpen by rememberSaveable { mutableStateOf(false) }
    StatsView(padding) {
        item {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (nav.canGoBack) IconButton(onClick = { nav.back() }) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, t("Back")) }
                Text(t("Profile"), style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f).padding(start = 8.dp))
                IconButton(onClick = { nav.push(Screen.Settings) }) { Icon(Icons.Rounded.Settings, t("Settings")) }
            }
        }
        item {
            val cs = MaterialTheme.colorScheme
            Column(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    Modifier.size(116.dp).clip(pxCircle)
                        .background(Brush.sweepGradient(listOf(cs.primary, cs.tertiary, cs.secondary, cs.primary)))
                        .padding(4.dp),
                    contentAlignment = Alignment.Center,
                ) { ProfileAvatar(108.dp) }
                Spacer(Modifier.height(10.dp))
                Text(name, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    listOfNotNull(
                        t("%s min listened", minutes),
                        t("%s liked", library.liked.size),
                        settings.lastfmUser.takeIf { it.isNotBlank() && app.nocturne.data.LastFm.connected }?.let { "Last.fm: $it" },
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(10.dp))
                FilledTonalButton(onClick = { nav.push(Screen.SettingsPage(SettingsCategory.ACCOUNTS)) }) {
                    Icon(Icons.Rounded.Edit, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text(t("Edit profile"))
                }
            }
        }
        item { SocialEntry() }
        item { RecapEntry() }
        item {
            val sorted = all.sortedByDescending { got[it.id] ?: -1L }
            val cs = MaterialTheme.colorScheme
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                // the badge grid sits inside 12 dp side padding
                val cols = ((maxWidth - 24.dp) / 160.dp).toInt().coerceIn(2, 6)
                // phone: two rows of two; wider: one row
                val folded = if (cols == 2) 4 else cols
                val canFold = sorted.size > folded
                Column(Modifier.fillMaxWidth().animateContentSize()) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 8.dp).clip(pxRound(14.dp))
                            .then(if (canFold) Modifier.clickable(role = Role.Button) { achievementsOpen = !achievementsOpen }
                                .semantics { stateDescription = t(if (achievementsOpen) "Expanded" else "Collapsed") } else Modifier)
                            .padding(start = 10.dp, end = 10.dp, top = 8.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(t("Achievements"), style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                        Text("${got.keys.count { k -> all.any { it.id == k } }}/${all.size}", style = MaterialTheme.typography.titleMedium, color = cs.primary)
                        if (canFold) {
                            val turn by animateFloatAsState(if (achievementsOpen) 180f else 0f)
                            // the button below already says "Show all"; don't read it twice
                            Icon(Icons.Rounded.ExpandMore, null, Modifier.padding(start = 4.dp).rotate(turn), tint = cs.primary)
                        }
                    }
                    val shown = if (achievementsOpen || !canFold) sorted else sorted.take(folded)
                    Column(Modifier.padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        shown.chunked(cols).forEach { row ->
                            // a row is as tall as its tallest badge
                            Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                row.forEach { a -> Badge(a, a.id in got, Modifier.weight(1f).fillMaxHeight()) }
                                repeat(cols - row.size) { Spacer(Modifier.weight(1f)) }
                            }
                        }
                    }
                    if (canFold) {
                        TextButton(onClick = { achievementsOpen = !achievementsOpen }, modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 2.dp)) {
                            Text(if (achievementsOpen) t("Show less") else t("Show all") + " · ${sorted.size}")
                        }
                    }
                }
            }
        }
        item {
            Text(t("Stats"), style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(start = 18.dp, top = 24.dp, bottom = 8.dp))
        }
    }
}

@Composable
private fun Badge(a: Achievement, on: Boolean, modifier: Modifier) {
    val cs = MaterialTheme.colorScheme
    val shape = pxRound(18.dp)
    Column(
        modifier.heightIn(min = 138.dp).clip(shape)
            .background(if (on) Brush.linearGradient(listOf(cs.primaryContainer, cs.tertiaryContainer)) else Brush.linearGradient(listOf(cs.surfaceContainerHigh, cs.surfaceContainerHigh)))
            .border(1.dp, if (on) cs.primary.copy(alpha = 0.35f) else cs.outlineVariant.copy(alpha = 0.4f), shape)
            .padding(12.dp),
    ) {
        Text(if (on || !a.secret) a.emoji else "❔", fontSize = 28.sp, modifier = Modifier.alpha(if (on) 1f else 0.35f))
        Spacer(Modifier.height(6.dp))
        Text(if (on || !a.secret) t(a.title) else t("Secret"), style = MaterialTheme.typography.titleSmall,
            color = if (on) cs.onPrimaryContainer else cs.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(if (a.secret && !on) t("Find it yourself") else t(a.hint), style = MaterialTheme.typography.bodySmall,
            color = (if (on) cs.onPrimaryContainer else cs.onSurfaceVariant).copy(alpha = 0.8f))
    }
}
