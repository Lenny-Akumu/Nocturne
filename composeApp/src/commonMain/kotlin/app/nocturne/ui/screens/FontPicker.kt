package app.nocturne.ui.screens

import app.nocturne.ui.style.pixel.pxRound
import app.nocturne.ui.style.pixel.pxCircle

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.nocturne.i18n.t
import app.nocturne.ui.components.scrollWithBar
import app.nocturne.ui.kit.AlertDialog
import app.nocturne.ui.kit.Icon
import app.nocturne.ui.kit.TextButton
import app.nocturne.ui.theme.FontPack
import app.nocturne.ui.theme.minecraftFont

/** Every font written in itself, so you see it before picking. */
@Composable
fun FontPickerDialog(current: String, onDismiss: () -> Unit, onPick: (String) -> Unit) {
    val cs = MaterialTheme.colorScheme
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(t("Font")) },
        text = {
            Column(Modifier.heightIn(max = 480.dp).scrollWithBar(rememberScrollState()).padding(end = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(t("Works in every design, the Terminal and Arch included."), style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                FontPack.all.forEach { f ->
                    val family = when (f.key) {
                        "serif" -> FontFamily.Serif
                        "mono" -> FontFamily.Monospace
                        "cursive" -> FontFamily.Cursive
                        "minecraft" -> FontPack.monocraft() ?: minecraftFont() ?: FontFamily.Monospace
                        "default" -> FontFamily.Default
                        else -> FontPack.family(f.key) ?: FontFamily.Default
                    }
                    val on = f.key == current
                    Row(
                        Modifier.fillMaxWidth().clip(pxRound(14.dp))
                            .background(if (on) cs.secondaryContainer else cs.surfaceContainerHigh)
                            .border(1.dp, if (on) cs.primary else cs.outlineVariant, pxRound(14.dp))
                            .clickable { onPick(f.key) }
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(t(f.label), fontFamily = family, fontSize = (17 * f.scale).sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(t("Night music, нічна музика 123"), fontFamily = family, fontSize = (13 * f.scale).sp, color = cs.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        if (on) Icon(Icons.Rounded.Check, null, tint = cs.primary)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(t("Done")) } },
    )
}
