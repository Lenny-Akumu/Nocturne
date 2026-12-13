package app.nocturne.ui.screens

import app.nocturne.ui.style.pixel.pxRound
import app.nocturne.ui.style.pixel.pxCircle

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import app.nocturne.AppGraph
import app.nocturne.data.AppLog
import app.nocturne.data.ErrorReport
import app.nocturne.data.Errors
import app.nocturne.i18n.t
import app.nocturne.ui.kit.AlertDialog
import app.nocturne.ui.kit.Button
import androidx.compose.material3.Checkbox
import app.nocturne.ui.kit.CircularProgressIndicator
import app.nocturne.ui.kit.Icon
import app.nocturne.ui.kit.OutlinedTextField
import app.nocturne.ui.kit.TextButton
import kotlinx.coroutines.launch

/** Pops up when something breaks and offers to send it, with the recent log attached. */
@Composable
fun ErrorReportHost() {
    val pending by Errors.pending.collectAsState()
    pending?.let { ReportDialog(it, onDismiss = { Errors.dismiss() }) }
}

@Composable
fun ReportDialog(report: ErrorReport?, onDismiss: () -> Unit) {
    val graph = AppGraph.instance
    val scope = rememberCoroutineScope()
    var note by remember { mutableStateOf("") }
    var sending by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf<String?>(null) }
    var showLog by remember { mutableStateOf(false) }
    var dontAsk by remember { mutableStateOf(false) }
    val manual = report == null
    val log = remember { AppLog.recent(150) }

    fun close() {
        if (dontAsk) graph.settings.update { it.copy(offerErrorReports = false) }
        onDismiss()
    }

    AlertDialog(
        onDismissRequest = ::close,
        icon = { Icon(Icons.Rounded.BugReport, null) },
        title = { Text(t(when { manual -> "Report a bug"; report!!.crash -> "Nocturne closed unexpectedly"; else -> "Something went wrong" })) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (!manual) {
                    Text(t("Send a report so it gets fixed? The technical details and the recent app log are attached. No personal data, passwords or logins."), style = MaterialTheme.typography.bodyMedium)
                    Text(report!!.title, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.error, modifier = Modifier.fillMaxWidth().clip(pxRound(10.dp)).background(MaterialTheme.colorScheme.surfaceContainerHighest).padding(10.dp))
                } else {
                    Text(t("What happened, and what did you expect? Steps to repeat it help a lot."), style = MaterialTheme.typography.bodyMedium)
                }
                OutlinedTextField(note, { note = it }, minLines = if (manual) 4 else 2, modifier = Modifier.fillMaxWidth(),
                    label = { Text(t(if (manual) "Describe the problem" else "What were you doing? (optional)")) })
                Row(Modifier.clickable { showLog = !showLog }, verticalAlignment = Alignment.CenterVertically) {
                    Icon(if (showLog) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null, Modifier.size(18.dp))
                    Text(t("What gets sent"), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                }
                if (showLog) Text(
                    Errors.info() + "\n\n" + (report?.details?.take(1500)?.plus("\n\n") ?: "") + log,
                    style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace,
                    modifier = Modifier.fillMaxWidth().heightIn(max = 220.dp).clip(pxRound(10.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest).verticalScroll(rememberScrollState()).padding(8.dp),
                )
                if (!manual && !report!!.crash) Row(Modifier.clickable { dontAsk = !dontAsk }, verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(dontAsk, { dontAsk = it })
                    Text(t("Don't offer this again"), style = MaterialTheme.typography.bodySmall)
                }
                if (sending) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                failed?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            }
        },
        confirmButton = {
            Button(enabled = !sending && (!manual || note.isNotBlank()), onClick = {
                sending = true; failed = null
                scope.launch {
                    val title = report?.title ?: note.trim().lineSequence().first().take(120)
                    val res = Errors.send(graph, if (manual) "bug" else if (report!!.crash) "crash" else "error", title, note.trim(),
                        report?.details.orEmpty(), sig = report?.sig?.takeIf { !manual })
                    sending = false
                    when (res) {
                        Errors.Sent.OK -> { graph.toast(t("Thanks! The report was sent")); close() }
                        // the server is taking no more for now: say so once, no point retrying right away
                        Errors.Sent.TOO_OFTEN -> failed = t("You're doing that too often. Wait a bit and try again.")
                        Errors.Sent.FAILED -> failed = t("Couldn't send. Check the connection and try again.")
                    }
                }
            }) { Text(t("Send report")) }
        },
        dismissButton = { TextButton(onClick = ::close) { Text(t(if (manual) "Cancel" else "Not now")) } },
    )
}
