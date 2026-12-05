package app.nocturne.data

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import app.nocturne.AppGraph
import app.nocturne.model.Section
import app.nocturne.model.Source

/** Parts of the Home page that can be hidden (Settings → Content → On Home). */
object HomeBlocks {
    val all = listOf(
        "recommended" to "Recommended for you",
        "mixes" to "Your mixes",
        "moods" to "Moods",
        "top" to "Your top tracks",
        "library" to "From your library",
        "radio" to "Radio",
        "podcasts" to "Podcasts",
        "again" to "Listen again",
        "recap" to "Recap and time capsule",
        "week" to "Your week",
    )

    fun sourceKey(s: Source) = "src:" + s.name

    @Composable
    fun on(key: String): Boolean = key !in AppGraph.instance.settings.state.collectAsState().value.homeHidden

    /** Service shelves the user switched off are dropped. */
    fun filter(sections: List<Section>?, hidden: Set<String>): List<Section>? =
        if (hidden.none { it.startsWith("src:") }) sections
        else sections?.filterNot { s -> s.source?.let { sourceKey(it) in hidden } == true }
}
