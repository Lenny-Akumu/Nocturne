package app.nocturne.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import app.nocturne.i18n.t
import app.nocturne.ui.kit.AlertDialog
import app.nocturne.ui.kit.Button
import app.nocturne.ui.kit.TextButton
import kotlinx.coroutines.flow.MutableStateFlow

/** "Are you sure?" for actions that can't be undone, callable from anywhere. */
object Confirm {
    class Ask(val title: String, val body: String?, val action: String, val run: () -> Unit)
    val pending = MutableStateFlow<Ask?>(null)

    fun ask(title: String, body: String? = null, action: String = "Delete", run: () -> Unit) {
        pending.value = Ask(title, body, action, run)
    }
}

@Composable
fun ConfirmHost() {
    val a by Confirm.pending.collectAsState()
    val ask = a ?: return
    AlertDialog(
        onDismissRequest = { Confirm.pending.value = null },
        title = { Text(t(ask.title)) },
        text = ask.body?.let { { Text(t(it), style = MaterialTheme.typography.bodyMedium) } },
        confirmButton = { Button(onClick = { Confirm.pending.value = null; ask.run() }) { Text(t(ask.action)) } },
        dismissButton = { TextButton(onClick = { Confirm.pending.value = null }) { Text(t("Cancel")) } },
    )
}
