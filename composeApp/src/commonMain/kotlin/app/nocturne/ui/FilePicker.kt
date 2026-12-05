package app.nocturne.ui

import androidx.compose.runtime.Composable

/** System file picker: hands back (name, bytes) for each chosen file, nothing if cancelled. */
@Composable
expect fun rememberFilePicker(extensions: Set<String>, multiple: Boolean = false, onPicked: (List<Pair<String, ByteArray>>) -> Unit): () -> Unit

/** Entries of a zip archive, or null where the platform can't read zips. */
expect fun unzip(bytes: ByteArray, maxTotal: Long = 400_000_000): Map<String, ByteArray>?
