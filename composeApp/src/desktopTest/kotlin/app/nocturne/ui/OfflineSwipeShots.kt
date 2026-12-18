package app.nocturne.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import app.nocturne.AppDirs
import app.nocturne.AppGraph
import app.nocturne.FileStore
import app.nocturne.data.DownloadEntry
import app.nocturne.data.LocalPlaylist
import app.nocturne.data.OfflinePages
import app.nocturne.data.ThemeMode
import app.nocturne.model.ArtistRef
import app.nocturne.model.CollectionPage
import app.nocturne.model.CollectionRef
import app.nocturne.model.CollectionType
import app.nocturne.model.Source
import app.nocturne.model.Track
import app.nocturne.player.DemoAudioEngine
import app.nocturne.ui.components.CollectionCard
import app.nocturne.ui.components.OfflineCount
import app.nocturne.ui.components.OfflineButton
import app.nocturne.ui.components.SwipeAction
import app.nocturne.ui.components.Swiped
import app.nocturne.ui.components.TrackRow
import app.nocturne.ui.theme.NocturneTheme
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import org.jetbrains.skia.EncodedImageFormat
import java.io.File
import kotlin.test.Test

// Looks only, off unless QA_SHOTS is set: swipe strips, downloaded badges and the offline status, as PNGs in $QA_OUT.
class OfflineSwipeShots {
    private val tracks = (0 until 6).map { Track("s$it", Source.SOUNDCLOUD, "Song number $it", listOf(ArtistRef("Artist $it")), album = "Album", durationMs = 200_000L) }

    @Test
    fun shots() {
        if (System.getenv("QA_SHOTS") == null) return
        val root = File(System.getProperty("java.io.tmpdir"), "nocturne-shots-" + System.nanoTime()).apply { mkdirs() }
        AppDirs.root = root
        val file = File(root, "song.mp3").apply { writeBytes(ByteArray(8)) }
        val got = tracks.take(4).map { DownloadEntry(it, file.path, 8) }
        FileStore.write("downloads.json", Json.encodeToString(ListSerializer(DownloadEntry.serializer()), got))
        val g = AppGraph.init(DemoAudioEngine())
        g.library.applySync { it.copy(playlists = listOf(LocalPlaylist("all", "All here", tracks.take(4)), LocalPlaylist("half", "Half here", tracks))) }
        val remoteAll = CollectionRef("ra", Source.SOUNDCLOUD, CollectionType.PLAYLIST, "Remote all", "SoundCloud")
        val remoteHalf = CollectionRef("rh", Source.SOUNDCLOUD, CollectionType.PLAYLIST, "Remote half", "SoundCloud")
        runBlocking {
            OfflinePages.save(CollectionPage(remoteAll, tracks.take(4)), remoteAll)
            OfflinePages.save(CollectionPage(remoteHalf, tracks), remoteHalf)
        }
        val out = File(System.getenv("QA_OUT") ?: "build/qa-shots").apply { mkdirs() }
        for (theme in listOf("dark", "light")) {
            g.settings.update { it.copy(themeMode = if (theme == "dark") ThemeMode.DARK else ThemeMode.LIGHT, showSourceBadges = true) }
            shot(File(out, "swipe_$theme.png"), 600, 1250) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Swiped(0f, null, false) { TrackRow(tracks[0], {}) }
                    Swiped(14f, SwipeAction.QUEUE, false) { TrackRow(tracks[1], {}) }
                    Swiped(60f, SwipeAction.QUEUE, false) { TrackRow(tracks[4], {}) }
                    Swiped(150f, SwipeAction.LIKE, true) { TrackRow(tracks[2], {}) }
                    Swiped(-90f, SwipeAction.REMOVE, false) { TrackRow(tracks[3], {}) }
                    Swiped(-160f, SwipeAction.REMOVE, true) { TrackRow(tracks[5], {}) }
                    Text("RTL", Modifier.padding(start = 12.dp))
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                        Swiped(60f, SwipeAction.QUEUE, false) { TrackRow(tracks[1], {}) }
                        Swiped(-90f, SwipeAction.REMOVE, false) { TrackRow(tracks[3], {}) }
                    }
                }
            }
            shot(File(out, "offline_$theme.png"), 600, 1250) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row {
                        CollectionCard(g.library.playlist("all")!!.ref, {}, width = 190.dp)
                        CollectionCard(g.library.playlist("half")!!.ref, {}, width = 190.dp)
                    }
                    Row {
                        CollectionCard(remoteAll, {}, width = 190.dp)
                        CollectionCard(remoteHalf, {}, width = 190.dp)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        OfflineButton(OfflineCount(4, 4), 0, true, null)
                        OfflineButton(OfflineCount(4, 6), 0, true) {}
                        OfflineButton(OfflineCount(1, 6), 2, true) {}
                        OfflineButton(null, 0, true) {}
                    }
                }
            }
        }
    }

    private fun shot(f: File, w: Int, h: Int, content: @Composable () -> Unit) {
        val scene = ImageComposeScene(w, h, Density(1.5f)) {
            val settings by AppGraph.instance.settings.state.collectAsState()
            NocturneTheme(settings) { Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface).padding(8.dp)) { content() } }
        }
        try {
            var img = scene.render(System.nanoTime())
            val end = System.currentTimeMillis() + 1200
            while (System.currentTimeMillis() < end) { Thread.sleep(40); img = scene.render(System.nanoTime()) }
            f.writeBytes(img.encodeToData(EncodedImageFormat.PNG)!!.bytes)
            println("shot ${f.path}")
        } finally { scene.close() }
    }
}
